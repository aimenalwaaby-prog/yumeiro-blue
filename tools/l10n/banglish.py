#!/usr/bin/env python3
"""R28-24: Banglish (Bangla written in Latin letters) from the reviewed Bangla text.

Not a translation service and no network: the reviewed Bangla in values-bn is written out the way people type
Bangla on a Latin keyboard ("dekha chaliye jan"), and English loanwords go back to their English spelling
("নেভিগেশন বার রিসেট হয়েছে" -> "Navigation bar reset hoyeche"), using the English text of the same string to
recognise them. Writes app/src/main/res/values-b+bn+Latn/{strings,plurals}.xml.

Usage: python3 tools/l10n/banglish.py            (write)
       python3 tools/l10n/banglish.py --check    (fail when the files are out of date)
"""
import difflib
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res"
OUT = RES / "values-b+bn+Latn"

CONS = {
    "ক": "k", "খ": "kh", "গ": "g", "ঘ": "gh", "ঙ": "ng", "চ": "ch", "ছ": "chh", "জ": "j", "ঝ": "jh", "ঞ": "n",
    "ট": "t", "ঠ": "th", "ড": "d", "ঢ": "dh", "ণ": "n", "ত": "t", "থ": "th", "দ": "d", "ধ": "dh", "ন": "n",
    "প": "p", "ফ": "f", "ব": "b", "ভ": "bh", "ম": "m", "য": "j", "র": "r", "ল": "l", "শ": "sh", "ষ": "sh",
    "স": "s", "হ": "h", "\u09DC": "r", "\u09DD": "rh", "\u09DF": "y",
}
VOW = {"অ": "o", "আ": "a", "ই": "i", "ঈ": "i", "উ": "u", "ঊ": "u", "ঋ": "ri", "এ": "e", "ঐ": "oi", "ও": "o", "ঔ": "ou"}
SIGN = {"া": "a", "ি": "i", "ী": "i", "ু": "u", "ূ": "u", "ৃ": "ri", "ে": "e", "ৈ": "oi", "ো": "o", "ৌ": "ou"}
OTHER = {"্": "", "ৎ": "t", "ং": "ng", "ঃ": "h", "ঁ": "", "।": ".", "‌": "", "‍": ""}
VIRAMA = "্"
DIGITS = str.maketrans("০১২৩৪৫৬৭৮৯", "0123456789")
SUFFIXES = ["gulor", "gulo", "guli", "der", "er", "ke", "te", "ti", "ta", "ra", "r", "e", "y"]


def norm(text: str) -> str:
    # The nukta letters, written either precomposed or as letter + nukta, become one code point each.
    return text.replace("\u09A1\u09BC", "\u09DC").replace("\u09A2\u09BC", "\u09DD").replace("\u09AF\u09BC", "\u09DF")


def translit_word(w: str) -> str:
    w = norm(w)
    out, i, n = [], 0, len(w)
    while i < n:
        c = w[i]
        if c in CONS:
            out.append(CONS[c])
            nxt = w[i + 1] if i + 1 < n else ""
            if nxt == VIRAMA:
                # consonant + ্য after a consonant: the "y" glide ("ক্যা" -> "kya"); otherwise a cluster.
                if i + 2 < n and w[i + 2] == "য":
                    out.append("y")
                    i += 3
                    if i < n and w[i] in SIGN:
                        out.append(SIGN[w[i]]); i += 1
                    elif i < n and w[i] in CONS:
                        out.append("o")
                    continue
                i += 2
                continue
            if nxt in SIGN:
                out.append(SIGN[nxt]); i += 2; continue
            # Inherent vowel: kept word-initially and before a bare consonant; dropped word-finally and
            # before a consonant that carries its own vowel (আপনার -> apnar, করুন -> korun, সময় -> somoy).
            j = i + 1
            if j < n and w[j] in "ংঃঁ":
                out.append("o"); i += 1; continue  # সং -> song, দুঃ -> duh
            if j >= n or w[j] not in CONS:
                i += 1; continue
            k = j + 1
            next_has_vowel = k < n and (w[k] in SIGN)
            initial = i == 0 or not (w[i - 1] in CONS or w[i - 1] in SIGN or w[i - 1] in VOW)
            if initial or not next_has_vowel:
                out.append("o")
            i += 1
            continue
        if c in VOW:
            # অ্যা / এ্যা at the start of a word: the English "a" of app, anime, account.
            if i + 2 < n and w[i + 1] == VIRAMA and w[i + 2] == "য":
                out.append("a"); i += 3
                if i < n and w[i] == "া": i += 1
                continue
            out.append(VOW[c]); i += 1; continue
        if c in SIGN:
            out.append(SIGN[c]); i += 1; continue
        if c in OTHER:
            out.append(OTHER[c]); i += 1; continue
        out.append(c); i += 1
    return "".join(out).translate(DIGITS)


def skel(s: str) -> str:
    s = s.lower()
    for a, b in (("tion", "sn"), ("sion", "sn"), ("ph", "f"), ("bh", "b"), ("v", "b"), ("w", "o"), ("th", "t"), ("dh", "d"),
                 ("sh", "s"), ("chh", "C"), ("ch", "C"), ("ce", "s"), ("ci", "s"), ("cy", "s"), ("c", "k"), ("q", "k"),
                 ("x", "ks"), ("z", "j"), ("y", "i")):
        s = s.replace(a, b)
    return re.sub(r"(.)\1+", r"\1", re.sub(r"[aeiou\W\d_]", "", s))


def same_onset(en: str, bn_latin: str) -> bool:
    a, b = en[:1].lower(), bn_latin[:1].lower()
    kinds = ({"a", "u", "o"}, {"i", "e", "y"})
    ka = next((k for k in kinds if a in k), None)
    kb = next((k for k in kinds if b in k), None)
    return ka is None or kb is None or ka is kb


def loose(s: str) -> str:
    s = s.lower()
    for a, b in (("ya", "a"), ("bh", "b"), ("v", "b"), ("ph", "f"), ("th", "t"), ("dh", "d"), ("y", "i"), ("w", "o")):
        s = s.replace(a, b)
    return re.sub(r"[^a-z]", "", s)


VOCAB = set()  # every English word of values/strings.xml, lower case (filled in main)

BN_RUN = re.compile(r"[\u0980-\u09FF]+")


def banglish(bn: str, en: str) -> str:
    words = [w for w in re.findall(r"[A-Za-z][A-Za-z'’]{2,}", en)]
    used = set()

    def one(m):
        raw = m.group(0)
        t = translit_word(raw)
        best, score, rest = None, 0.0, ""
        cands = []
        for e in words:
            cands.append(e)
            low = e.lower()
            if low.endswith("ies") and len(e) > 4: cands.append(e[:-3] + "y")
            elif low.endswith("s") and not low.endswith("ss") and len(e) > 4: cands.append(e[:-1])
            # Bangla says "install kora hochchhe" for "Installing", "install kora hoyechhe" for "Installed".
            # Bangla says "install kora hochchhe" for "Installing", "update hoyechhe" for "Updated": the base word,
            # when the English strings use it on its own somewhere ("Paste", "Scale", "Install"; never "Everyth").
            stem = e[:-3] if low.endswith("ing") and len(e) > 6 else e[:-2] if low.endswith("ed") and len(e) > 5 else None
            if stem:
                base = next((x for x in (stem + "e", stem) if x.lower() in VOCAB), None)
                if base: cands.append(base)
        for e in cands:
            se = skel(e)
            if len(se) < 2:
                continue
            for cut in [len(t)] + [len(t) - len(x) for x in SUFFIXES if t.endswith(x) and len(t) - len(x) >= 3]:
                stem = t[:cut]
                st = skel(stem)
                if not st or st[0] != se[0]:
                    continue
                # A word that starts with a vowel keeps its kind: ইনস্টল is "install", আনইনস্টল is "uninstall".
                if not same_onset(loose(e), stem):
                    continue
                r = difflib.SequenceMatcher(None, se, st).ratio()
                # Short words need the whole spelling to agree too (দিন is not "Don", সেটি is not "Stop").
                if min(len(se), len(st)) <= 2:
                    le, ls = loose(e), loose(stem)
                    lr = difflib.SequenceMatcher(None, le, ls).ratio()
                    if lr < 0.9 and not (lr >= 0.8 and len(le) == len(ls)):  # ভিডিও = video, মান is not "mean"
                        continue
                if r > score:
                    best, score, rest = e, r, t[cut:]
        if best is not None and score >= 0.86 and len(t) >= 3:
            w = best
            # The Bangla word is singular; the English one may be plural ("categories" -> "category").
            if not t.endswith("s") and len(w) > 4:
                if w.lower().endswith("ies"): w = w[:-3] + "y"
                elif w.lower().endswith("s") and not w.lower().endswith("ss"): w = w[:-1]
            # "Tap" only had its capital because it opened the English sentence; names (Android, Telegram) keep theirs.
            if w[:1].isupper() and w[1:].islower() and re.search(r"(^|[.!?…:]\s+)" + re.escape(best), en):
                w = w.lower()
            return w + (("-" + rest) if rest else "")
        return t

    out = BN_RUN.sub(one, norm(bn)).replace("\u0964", ".").replace("\u0965", ".")
    # Sentences start with a capital letter, as typed ("Dekha chaliye jan. Abar try korun").
    out = re.sub(r"(^\"?|[.!?…]\s+)([a-z])", lambda m: m.group(1) + m.group(2).upper(), out)
    return out


def esc(v: str) -> str:
    return v  # values come from the parsed XML text and are written back through ElementTree (escaped there)


def build() -> dict:
    en_root = ET.parse(RES / "values/strings.xml").getroot()
    en = {e.get("name"): (e.text or "") for e in en_root.iter("string")}
    VOCAB.update(w.lower() for t in en.values() for w in re.findall(r"[A-Za-z]+", t))
    bn_root = ET.parse(RES / "values-bn/strings.xml").getroot()
    files = {}
    root = ET.Element("resources")
    root.text = "\n    "
    count = 0
    for e in bn_root.iter("string"):
        name = e.get("name")
        s = ET.SubElement(root, "string", {"name": name})
        s.text = banglish(e.text or "", en.get(name, ""))
        # Lint reads a bare "%" followed by a letter ("100% asol") as a broken format; plain text says so.
        if "%" in s.text and not re.search(r"%\d+\$", s.text):
            s.set("formatted", "false")
        s.tail = "\n    "
        count += 1
    files["strings.xml"] = root
    p = RES / "values-bn/plurals.xml"
    if p.exists():
        enp = {}
        pe = RES / "values/plurals.xml"
        if pe.exists():
            for pl in ET.parse(pe).getroot().iter("plurals"):
                enp[pl.get("name")] = " ".join((i.text or "") for i in pl.iter("item"))
        pr = ET.Element("resources"); pr.text = "\n    "
        for pl in ET.parse(p).getroot().iter("plurals"):
            x = ET.SubElement(pr, "plurals", {"name": pl.get("name")}); x.text = "\n        "; x.tail = "\n    "
            for it in pl.iter("item"):
                y = ET.SubElement(x, "item", {"quantity": it.get("quantity")})
                y.text = banglish(it.text or "", enp.get(pl.get("name"), "")); y.tail = "\n        "
        files["plurals.xml"] = pr
    return files


def render(root) -> str:
    body = ET.tostring(root, encoding="unicode")
    return ('<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated by tools/l10n/banglish.py from values-bn (R28-24). Do not edit by hand. -->\n'
            + body + "\n")


def main():
    check = "--check" in sys.argv
    OUT.mkdir(exist_ok=True)
    stale = []
    for name, root in build().items():
        text = render(root)
        f = OUT / name
        if check:
            if not f.exists() or f.read_text(encoding="utf-8") != text:
                stale.append(name)
        else:
            f.write_text(text, encoding="utf-8")
    if stale:
        print("out of date:", stale); sys.exit(1)


if __name__ == "__main__":
    main()
