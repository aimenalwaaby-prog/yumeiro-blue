#!/usr/bin/env python3
# Yumeiro — Copyright (C) 2026 siamform
# Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
"""Foundation Milestone 1 guardrail (G0): prove a refactor did not change what ships in the APK.

  fingerprint <apk> <out-dir>     write classes.txt, manifest.txt, resources.txt, files.txt, summary.json
  compare <base-dir> <head-dir>   fail on any difference not listed in --allow, or an APK size change > --max-size-pct

classes.txt   every class defined in every classes*.dex (Java names, sorted)
manifest.txt  `aapt2 dump xmltree` of AndroidManifest.xml (needs aapt2; found via ANDROID_HOME)
resources.txt resource names from `aapt2 dump resources` (values left out: ids can shift)
files.txt     every zip entry except dex files and signing files (names only)
Standard library only, so it runs on any CI runner with Python 3.
"""
import argparse, glob, json, os, re, shutil, struct, subprocess, sys, zipfile


def _uleb(b, i):
    r = s = 0
    while True:
        x = b[i]; i += 1
        r |= (x & 0x7F) << s
        if x < 0x80:
            return r, i
        s += 7


def dex_classes(data):
    if data[:4] != b"dex\n":
        raise ValueError("not a dex file")
    str_off = struct.unpack_from("<I", data, 0x3C)[0]
    type_off = struct.unpack_from("<I", data, 0x44)[0]
    cls_n, cls_off = struct.unpack_from("<II", data, 0x60)

    def string(idx):
        p = struct.unpack_from("<I", data, str_off + 4 * idx)[0]
        _, p = _uleb(data, p)
        end = data.index(b"\0", p)
        return data[p:end].decode("utf-8", "replace")

    out = []
    for k in range(cls_n):
        tidx = struct.unpack_from("<I", data, cls_off + 32 * k)[0]
        desc = string(struct.unpack_from("<I", data, type_off + 4 * tidx)[0])
        out.append(desc[1:-1].replace("/", ".") if desc.startswith("L") else desc)
    return out


def aapt2():
    found = shutil.which("aapt2")
    if found:
        return found
    home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
    cands = sorted(glob.glob(os.path.join(home, "build-tools", "*", "aapt2")))
    return cands[-1] if cands else None


def fingerprint(apk, out):
    os.makedirs(out, exist_ok=True)
    classes, files, dex_bytes = [], [], 0
    with zipfile.ZipFile(apk) as z:
        for info in z.infolist():
            n = info.filename
            if re.fullmatch(r"classes\d*\.dex", n):
                data = z.read(n); dex_bytes += len(data); classes += dex_classes(data)
            elif not n.startswith("META-INF/") or not re.search(r"\.(SF|RSA|DSA|EC|MF)$", n):
                files.append(n)
    classes = sorted(set(classes))
    open(os.path.join(out, "classes.txt"), "w").write("\n".join(classes) + "\n")
    open(os.path.join(out, "files.txt"), "w").write("\n".join(sorted(files)) + "\n")
    tool = aapt2()
    manifest = resources = "(aapt2 not found)\n"
    if tool:
        manifest = subprocess.run([tool, "dump", "xmltree", "--file", "AndroidManifest.xml", apk],
                                  capture_output=True, text=True, check=True).stdout
        raw = subprocess.run([tool, "dump", "resources", apk], capture_output=True, text=True, check=True).stdout
        names = sorted({m.group(1) for m in re.finditer(r"resource 0x[0-9a-f]+ (\S+)", raw)})
        resources = "\n".join(names) + "\n"
    open(os.path.join(out, "manifest.txt"), "w").write(manifest)
    open(os.path.join(out, "resources.txt"), "w").write(resources)
    summary = {"apk": os.path.basename(apk), "apk_bytes": os.path.getsize(apk), "dex_bytes": dex_bytes,
               "classes": len(classes), "files": len(files)}
    json.dump(summary, open(os.path.join(out, "summary.json"), "w"), indent=2)
    print(json.dumps(summary))


def _lines(d, name):
    p = os.path.join(d, name)
    return open(p).read().splitlines() if os.path.exists(p) else []


def compare(base, head, allow_file, max_pct):
    allow = []
    if allow_file:
        allow = [re.compile(l.strip()) for l in open(allow_file) if l.strip() and not l.lstrip().startswith("#")]
    failed = False
    for name in ("classes.txt", "manifest.txt", "resources.txt", "files.txt"):
        b, h = _lines(base, name), _lines(head, name)
        if name == "manifest.txt":
            added = [l for l in h if l not in b] if b != h else []
            removed = [l for l in b if l not in h] if b != h else []
        else:
            sb, sh = set(b), set(h)
            added, removed = sorted(sh - sb), sorted(sb - sh)
        bad = [("+", l) for l in added if not any(a.search("+" + l) for a in allow)] + \
              [("-", l) for l in removed if not any(a.search("-" + l) for a in allow)]
        print(f"{name}: +{len(added)} -{len(removed)} (not allowed: {len(bad)})")
        for sign, l in bad[:50]:
            print(f"  {sign} {l}")
        failed |= bool(bad)
    sb, sh = json.load(open(os.path.join(base, "summary.json"))), json.load(open(os.path.join(head, "summary.json")))
    pct = 100.0 * (sh["apk_bytes"] - sb["apk_bytes"]) / sb["apk_bytes"]
    print(f"apk size: {sb['apk_bytes']} -> {sh['apk_bytes']} ({pct:+.3f} %, limit ±{max_pct} %)")
    if abs(pct) > max_pct:
        failed = True
    print("RESULT:", "FAIL" if failed else "PASS")
    return 1 if failed else 0


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    f = sub.add_parser("fingerprint"); f.add_argument("apk"); f.add_argument("out")
    c = sub.add_parser("compare"); c.add_argument("base"); c.add_argument("head")
    c.add_argument("--allow"); c.add_argument("--max-size-pct", type=float, default=1.0)
    a = ap.parse_args()
    if a.cmd == "fingerprint":
        fingerprint(a.apk, a.out)
    else:
        sys.exit(compare(a.base, a.head, a.allow, a.max_size_pct))


if __name__ == "__main__":
    main()
