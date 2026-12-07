#!/usr/bin/env python3
# Yumeiro — Copyright (C) 2026 siamform
# Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
# Do not remove or alter this notice.
"""Builds the in-app markets for Aniyomi, Mihon / Tachiyomi, Mangayomi (JavaScript) and Stremio.

Output: <out>/sources.json, published on the same `extensions` branch as the CloudStream market.
The app reads https://raw.githubusercontent.com/<repo>/extensions/sources.json. No server involved.

Only links are listed. Nothing is downloaded, mirrored or hosted, and nothing is added for the user:
they pick a repository / add-on and the app adds it the same way as a pasted link.

Discovery
  Aniyomi / Mihon / Mangayomi:
    1. GitHub repository search (topics and keywords, sorted by stars),
    2. "Add repo" links (aniyomi:// tachiyomi:// mihon:// mangayomi://, or raw index URLs) in each
       repository's README, which usually point at the published index,
    3. the usual publish locations (branch `repo` or the default branch, index.min.json / index.json),
    4. extra seeds and the `blocked` list from .github/extensions/sources.json.
    Each index is downloaded and parsed; repos are ranked by stars, last update and extension count,
    identical indexes (forks, mirrors) are merged, 18+ entries are counted so the app can hide them.
  Script sources (r37: SkyStream, Nuvio, Vega, Zangetsu, Hikari, Sora) and novels (LNReader, Legado):
    GitHub search per format, then README app links / raw JSON links and the repository's own file list
    (one git-tree call) for JSON files of a known shape. Each file is parsed with the same shape rules as
    the app (RepoFormats.kt, NovelSources); only files that parse are listed, at most three per repository.
    Forks of Mihon / Aniyomi (Tsundoku, Kotatsu-Redo, Dantotsu, AnymeX) use the Tachiyomi index search.
  Stremio:
    Stremio's own add-on collection (featured) + the stremio-addons.net community catalog. Every
    manifest is fetched; add-ons that don't answer, or need torrents only, are left out.

Usage: build_source_market.py <out-dir>
Env:   GITHUB_TOKEN (search + repo metadata), EXT_CONFIG (default .github/extensions/sources.json)
"""
import concurrent.futures as cf
import hashlib, json, math, os, re, subprocess, sys, threading, time, urllib.error, urllib.parse, urllib.request
from datetime import datetime, timezone

OUT = sys.argv[1] if len(sys.argv) > 1 else "out-src"
CONFIG = os.environ.get("EXT_CONFIG", ".github/extensions/sources.json")
REPO = os.environ.get("GITHUB_REPOSITORY", "siamform/yumeiro")
TOKEN = os.environ.get("GITHUB_TOKEN", "")
UA = "Yumeiro-source-market/1.0 (+https://github.com/%s)" % REPO
NOW = datetime.now(timezone.utc)
STALE_DAYS = 730          # repos not updated for 2 years are left out
PER_KIND = 80             # repositories kept per kind
CANDIDATES = 160          # GitHub repos inspected per kind
GH_LOCK = threading.Lock()

SEARCH = {
    "aniyomi": ["topic:aniyomi-extensions", "topic:aniyomi", "aniyomi extensions in:name,description",
                "aniyomi repo in:name,description", "anime extensions tachiyomi in:description"],
    "mihon": ["topic:mihon", "topic:tachiyomi-extensions", "topic:mihon-extensions", "topic:tachiyomi",
              "mihon extensions in:name,description", "tachiyomi extensions in:name,description"],
    "mangayomi": ["topic:mangayomi", "topic:mangayomi-extensions", "mangayomi extensions in:name,description",
                  "mangayomi sources in:name,description", "anymex extensions in:name,description"],
    # r37 items 2-3: every other format Yumeiro runs. Script sources (sandboxed JS) and novel sources.
    "scripts": ["topic:skystream", "skystream in:name,description", "topic:nuvio", "nuvio providers in:name,description",
                "nuvio plugins in:name,description", "topic:vega-providers", "vega providers in:name,description",
                "zangetsu in:name,description", "topic:sora-modules", "sora modules in:name,description",
                "sulfur modules in:name,description", "hikari plugins in:name,description"],
    "novels": ["topic:lnreader", "topic:lnreader-plugins", "lnreader plugins in:name,description", "topic:legado",
               "legado in:name,description", "legado book sources in:name,description", "yuedu in:name,description",
               "ireader extensions in:name,description"],
}
# Forks of Mihon / Aniyomi (Tsundoku, Kotatsu-Redo, Dantotsu, AnymeX) read the same index files.
SEARCH["mihon"] += ["tsundoku extensions in:name,description", "kotatsu in:name,description"]
SEARCH["aniyomi"] += ["dantotsu extensions in:name,description", "anymex in:name,description"]
# Kinds whose files have no fixed name: their JSON files are found from the repository's file list.
TREE_KINDS = {"scripts", "novels"}
TREE_NAMES = re.compile(r"(?:^|/)(?:repo|mega_repo|manifest|plugins(?:\.min)?|index|sources|modules|providers|booksource|bookSource|"
                        r"书源|legado|[A-Za-z0-9_\-]*(?:module|source)s?)\.json$", re.I)
TREE_SKIP = re.compile(r"(?:^|/)(?:src/main|node_modules|\.github|test|tests|package(?:-lock)?\.json|tsconfig|\.vscode)", re.I)
APP_LINK = re.compile(r"""(?:skystream|nuvio|lnreader|legado|yuedu|sora|sulfur|cloudstreamrepo)://[^\s"'<>)\]]+""", re.I)
ANY_JSON = re.compile(r"""https://(?:raw\.githubusercontent\.com|[A-Za-z0-9\-]+\.github\.io)/[^\s"'<>)\]]+?\.json""", re.I)
ADD_LINK = re.compile(r"""(?:aniyomi|tachiyomi|mihon|mangayomi)://add-repo\?[^\s"'<>)\]]+""", re.I)
RAW_INDEX = re.compile(r"""https://[^\s"'<>)\]]+?/(?:index\.min\.json|index\.json|anime_index\.json)""", re.I)


def log(*a):
    print(*a, flush=True)


def fetch(url, limit=8 << 20, gh=False, tries=2, timeout=25):
    headers = {"User-Agent": UA, "Accept": "application/vnd.github+json" if gh else "*/*"}
    if gh and TOKEN:
        headers["Authorization"] = "Bearer " + TOKEN
    last = None
    for attempt in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=timeout) as r:
                data = r.read(limit + 1)
                if len(data) > limit:
                    raise ValueError("larger than %d bytes" % limit)
                return data
        except urllib.error.HTTPError as e:
            last = e
            if e.code in (403, 429) and gh:
                reset = int(e.headers.get("x-ratelimit-reset", "0") or 0)
                wait = max(5, min(65, reset - int(time.time()) + 2)) if reset else 30
                log("  rate limited, waiting %ds" % wait)
                time.sleep(wait)
                continue
            if e.code in (400, 401, 403, 404, 410, 451):
                break
        except Exception as e:  # network hiccup
            last = e
        time.sleep(1 + attempt)
    raise RuntimeError("%s: %s" % (url, last))


def fetch_json(url, **kw):
    return json.loads(fetch(url, **kw).decode("utf-8", "replace"))


def gh_api(path):
    with GH_LOCK:  # search allows 30 requests a minute; keep GitHub calls sequential and spaced
        time.sleep(2.1 if path.startswith("search/") else 0.05)
        if os.environ.get("USE_GH_CLI"):  # local testing: let the gh CLI authenticate
            out = subprocess.run(["gh", "api", path], capture_output=True, timeout=60)
            if out.returncode:
                raise RuntimeError("gh api %s: %s" % (path, out.stderr.decode()[:200]))
            return json.loads(out.stdout)
        return fetch_json("https://api.github.com/" + path, gh=True, limit=4 << 20)


def days_since(iso):
    try:
        return max(0.0, (NOW - datetime.strptime(iso, "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)).days)
    except Exception:
        return 9999.0


def github_of(url):
    m = re.match(r"https://raw\.githubusercontent\.com/([^/]+)/([^/]+)/", url) or re.match(r"https://github\.com/([^/]+)/([^/]+)", url)
    return ("%s/%s" % (m.group(1), m.group(2).removesuffix(".git"))).lower() if m else None


def to_raw(url):
    """github.com blob/raw links -> raw.githubusercontent.com."""
    m = re.match(r"https://github\.com/([^/]+)/([^/]+)/(?:blob|raw)/(.+)$", url)
    return "https://raw.githubusercontent.com/%s/%s/%s" % m.groups() if m else url


# ---------- index parsing ----------

# Repos that moved to a newer format (e.g. Mihon's index.pb) leave placeholder entries in index.min.json.
STUB = re.compile(r"^(?:outdated app|update to |please update)", re.I)


def parse_tachiyomi(data):
    """index.min.json -> (kind, entries) or None. Kind from package names: '.animeextension.' = Aniyomi."""
    if not isinstance(data, list) or not data:
        return None
    rows = [e for e in data if isinstance(e, dict) and isinstance(e.get("pkg"), str) and isinstance(e.get("apk"), str)
            and not STUB.match(str(e.get("name", "")))]
    if not rows:
        return None
    anime = sum(".animeextension." in e["pkg"] for e in rows)
    kind = "aniyomi" if anime * 2 >= len(rows) else "mihon"
    out = [{"name": str(e.get("name", ""))[:80].removeprefix("Aniyomi: ").removeprefix("Tachiyomi: "),
            "lang": str(e.get("lang", ""))[:8], "nsfw": bool(e.get("nsfw"))} for e in rows]
    return kind, out


V2_WARN = {"CONTENT_WARNING_NSFW": True, 3: True, "3": True}


def parse_tachiyomi_v2(data):
    """TachiyomiX v2 index.json (Keiyoushi, extensions-lib 1.6) -> ("mihon", entries) or None."""
    if not isinstance(data, dict):
        return None
    lst = data.get("extensionList")
    rows = (lst or {}).get("extensions") if isinstance(lst, dict) else data.get("extensions")
    if not isinstance(rows, list):
        return None
    out = []
    for e in rows:
        if not isinstance(e, dict) or not isinstance(e.get("packageName"), str):
            continue
        if not isinstance((e.get("resources") or {}).get("apkUrl"), str) or STUB.match(str(e.get("name", ""))):
            continue
        langs = sorted({str(s.get("language", ""))[:8] for s in e.get("sources") or [] if isinstance(s, dict)} - {""})
        out.append({"name": str(e.get("name", ""))[:80], "lang": langs[0] if len(langs) == 1 else "all",
                    "nsfw": bool(V2_WARN.get(e.get("contentWarning")))})
    if not out:
        return None
    anime = sum(".animeextension." in e["packageName"] for e in rows if isinstance(e, dict) and isinstance(e.get("packageName"), str))
    return ("aniyomi" if anime * 2 >= len(out) else "mihon"), out


def parse_mangayomi(data):
    if not isinstance(data, list) or not data:
        return None
    rows = [e for e in data if isinstance(e, dict) and "sourceCodeUrl" in e and e.get("sourceCodeLanguage", 1) == 1
            and e.get("itemType", 0) in (0, 1)]
    if not rows:
        return None
    return "mangayomi", [{"name": str(e.get("name", ""))[:80], "lang": str(e.get("lang", ""))[:8],
                          "nsfw": bool(e.get("isNsfw"))} for e in rows]


def _objs(v):
    return [e for e in v if isinstance(e, dict)] if isinstance(v, list) else []


def _row(name, lang="", nsfw=False):
    return {"name": str(name or "")[:80], "lang": str(lang or "")[:8], "nsfw": bool(nsfw)}


ADULT_WORD = re.compile(r"(?:^|[^a-z])(?:nsfw|hentai|porn|xxx|18\+|adult)(?:$|[^a-z])", re.I)


def parse_scripts(data, url):
    """r37: the script formats Yumeiro's sandbox runs (same shapes as RepoFormats.kt). -> (kind, entries, format) or None."""
    if isinstance(data, dict) and isinstance(data.get("scrapers"), list):  # Nuvio manifest
        rows = [e for e in _objs(data["scrapers"]) if "id" in e]
        return ("scripts", [_row(e.get("name") or e["id"], "", ADULT_WORD.search(str(e.get("name", "")))) for e in rows], "nuvio") if rows else None
    if isinstance(data, list) and any("filename" in e and "id" in e for e in _objs(data)):  # Nuvio bare list
        rows = [e for e in _objs(data) if "filename" in e and "id" in e]
        return "scripts", [_row(e.get("name") or e["id"]) for e in rows], "nuvio"
    if isinstance(data, dict) and isinstance(data.get("sources"), list):  # Zangetsu index
        rows = [e for e in _objs(data["sources"]) if "id" in e and "file" in e]
        if rows:
            return "scripts", [_row(e.get("name") or e["id"], e.get("lang", ""), e.get("nsfw")) for e in rows], "zangetsu"
    if isinstance(data, dict) and isinstance(data.get("plugins"), list):  # Hikari repo
        rows = [e for e in _objs(data["plugins"]) if str(e.get("url", "")).split("?")[0].lower().endswith((".hiki", ".cs3"))]
        if rows:
            return "scripts", [_row(e.get("name") or e.get("id"), e.get("lang", ""), ADULT_WORD.search(str(e.get("name", "")))) for e in rows], "hikari"
    if isinstance(data, list) and any("display_name" in e and "value" in e and "version" in e for e in _objs(data)):  # Vega
        rows = [e for e in _objs(data) if "display_name" in e and "value" in e and not e.get("disabled")]
        return ("scripts", [_row(e["display_name"], "", ADULT_WORD.search(str(e["display_name"]))) for e in rows], "vega") if rows else None
    if isinstance(data, dict) and "name" in data and ("id" in data or "packageName" in data) and \
            (isinstance(data.get("pluginLists"), list) or isinstance(data.get("repos"), list)):  # SkyStream
        rows = []
        for child in [c for c in (data.get("pluginLists") or data.get("repos") or []) if isinstance(c, str)][:4]:
            try:
                lst = fetch_json(urllib.parse.urljoin(url, child), limit=4 << 20)
            except Exception:
                continue
            rows += [_row(e.get("name") or e["packageName"], e.get("language", ""), "nsfw" in str(e.get("tvTypes", "")).lower())
                     for e in _objs(lst) if "packageName" in e and str(e.get("url", "")).split("?")[0].endswith(".sky")]
        return ("scripts", rows, "skystream") if rows else None
    mods = [data] if isinstance(data, dict) and "sourceName" in data and "scriptUrl" in data else \
        _objs(data.get("modules")) if isinstance(data, dict) else _objs(data)
    mods = [m for m in mods if "sourceName" in m and "scriptUrl" in m]
    if mods:  # Sora modules
        return "scripts", [_row(m["sourceName"], m.get("language", ""), ADULT_WORD.search(str(m["sourceName"]))) for m in mods], "sora"
    return None


def parse_novels(data):
    """r37: LNReader plugins.min.json and Legado book sources. -> (kind, entries, format) or None."""
    rows = _objs(data) if isinstance(data, list) else [data] if isinstance(data, dict) else []
    ln = [e for e in rows if "id" in e and "site" in e and str(e.get("url", "")).split("?")[0].endswith(".js")]
    if ln:
        return "novels", [_row(e.get("name") or e["id"], e.get("lang", "")) for e in ln], "lnreader"
    lg = [e for e in rows if "bookSourceUrl" in e and (isinstance(e.get("ruleSearch"), dict) or isinstance(e.get("ruleContent"), dict))]
    if lg:
        return "novels", [_row(e.get("bookSourceName") or e["bookSourceUrl"], "zh" if re.search(r"[\u4e00-\u9fff]", str(e.get("bookSourceName", ""))) else "",
                               ADULT_WORD.search(str(e.get("bookSourceGroup", "")) + " " + str(e.get("bookSourceName", "")))) for e in lg], "legado"
    return None


def load_index(url):
    try:
        data = fetch_json(url, limit=12 << 20)
    except Exception:
        return None
    got = parse_tachiyomi(data) or parse_tachiyomi_v2(data) or parse_mangayomi(data)
    got = (got + (got[0],)) if got else (parse_scripts(data, url) or parse_novels(data))
    if not got or not got[1]:
        return None
    digest = hashlib.sha256(json.dumps(sorted(e["name"] + e["lang"] for e in got[1])).encode()).hexdigest()[:16]
    return {"url": url, "kind": got[0], "entries": got[1], "hash": digest, "format": got[2]}


# ---------- discovery ----------

def search(kind):
    seen = {}
    for q in SEARCH[kind]:
        for page in (1, 2):
            try:
                r = gh_api("search/repositories?" + urllib.parse.urlencode({"q": q, "sort": "stars", "per_page": 50, "page": page}))
            except Exception as e:
                log("  search failed:", q, e)
                break
            for it in r.get("items", []):
                seen.setdefault(it["full_name"].lower(), it)
            if len(r.get("items", [])) < 50:
                break
    ranked = sorted(seen.values(), key=lambda it: -it.get("stargazers_count", 0))
    return [it for it in ranked if not it.get("archived") or it.get("stargazers_count", 0) >= 50][:CANDIDATES]


def index_urls_for(meta):
    """Places a repo's index may live: README "Add repo" links first, then common publish paths."""
    full = meta["full_name"]
    branch = meta.get("default_branch") or "main"
    urls = []
    try:
        readme = fetch("https://raw.githubusercontent.com/%s/%s/README.md" % (full, branch), limit=1 << 20).decode("utf-8", "replace")
    except Exception:
        readme = ""
    for link in ADD_LINK.findall(readme):
        q = urllib.parse.parse_qs(urllib.parse.urlparse(link).query)
        for key in ("url", "anime", "manga"):
            for v in q.get(key, []):
                urls.append(v)
    urls += RAW_INDEX.findall(readme)
    if meta.get("_kinds", set()) & TREE_KINDS:
        for link in APP_LINK.findall(readme):
            q = urllib.parse.parse_qs(urllib.parse.urlparse(link).query)
            urls += [v for k in ("url", "src", "repo") for v in q.get(k, [])] or ["https://" + link.split("://", 1)[1]]
        urls += ANY_JSON.findall(readme)
        try:
            tree = gh_api("repos/%s/git/trees/%s?recursive=1" % (full, urllib.parse.quote(branch)))
            paths = [t["path"] for t in tree.get("tree", []) if t.get("type") == "blob" and t.get("size", 0) < (12 << 20)
                     and TREE_NAMES.search(t["path"]) and not TREE_SKIP.search(t["path"])]
            paths.sort(key=lambda x: (x.count("/"), len(x)))
            urls += ["https://raw.githubusercontent.com/%s/%s/%s" % (full, branch, urllib.parse.quote(x)) for x in paths[:10]]
        except Exception as e:
            log("  tree failed:", full, e)
    for b in ("repo", branch):
        urls += ["https://raw.githubusercontent.com/%s/%s/index.min.json" % (full, b)]
    # v2 stores (extensions-lib 1.6): index.min.json only holds update stubs; index.json is the v2 list.
    urls += ["https://raw.githubusercontent.com/%s/repo/index.json" % full]
    urls += ["https://raw.githubusercontent.com/%s/%s/%s" % (full, branch, f) for f in ("index.json", "anime_index.json")]
    clean = []
    for u in urls:
        u = to_raw(u.strip().rstrip("/"))
        if not u.startswith("https://"):
            continue
        if not re.search(r"\.json$", u):
            u += "/index.min.json"
        if u not in clean:
            clean.append(u)
    return clean[:24 if meta.get("_kinds", set()) & TREE_KINDS else 12]


def repo_meta(full, cache):
    if full not in cache:
        try:
            cache[full] = gh_api("repos/" + full)
        except Exception:
            cache[full] = None
    return cache[full]


def score(stars, updated_days, count):
    fresh = 30 * math.exp(-updated_days / 180)
    return round(25 * math.log10(stars + 1) + fresh + 6 * math.log2(count + 1), 2)


def build_repos(blocked, seeds):
    metas = {}
    candidates = {}
    for kind in SEARCH:
        log("search:", kind)
        for it in search(kind):
            f = it["full_name"].lower()
            it = candidates.get(f, it)
            it.setdefault("_kinds", set()).add(kind)
            metas[f] = it
            candidates[f] = it
    for s in seeds:
        m = repo_meta(s.lower(), metas)
        if m:
            candidates[s.lower()] = m
    log("candidates:", len(candidates))

    found = {}
    lock = threading.Lock()

    def probe(meta):
        for u in index_urls_for(meta):
            idx = load_index(u)
            if idx:
                with lock:
                    found.setdefault(u, idx)

    with cf.ThreadPoolExecutor(12) as pool:
        list(pool.map(probe, [m for f, m in candidates.items() if f not in blocked]))
    log("indexes:", len(found))

    rows = []
    for u, idx in found.items():
        full = github_of(u)
        if not full or full in blocked:
            continue
        meta = repo_meta(full, metas)
        if not meta:
            continue
        updated = meta.get("pushed_at") or meta.get("updated_at") or ""
        age = days_since(updated)
        if age > STALE_DAYS:
            continue
        ents = idx["entries"]
        safe = [e for e in ents if not e["nsfw"]]
        langs = {}
        for e in safe:
            langs[e["lang"]] = langs.get(e["lang"], 0) + 1
        rows.append({
            "kind": idx["kind"], "url": u, "github": meta["full_name"],
            "name": meta["full_name"].split("/")[1], "owner": meta["full_name"].split("/")[0],
            "desc": (meta.get("description") or "")[:200], "stars": meta.get("stargazers_count", 0),
            "updated": updated, "count": len(safe), "nsfw": len(ents) - len(safe),
            "langs": [k for k, _ in sorted(langs.items(), key=lambda kv: -kv[1])][:8],
            "sample": [e["name"] for e in safe[:6]], "score": score(meta.get("stargazers_count", 0), age, len(safe)),
            "format": idx["format"],
            "_hash": idx["hash"],
        })
    # Forks and mirrors publish the same index: keep the best-ranked copy.
    best = {}
    for r in sorted(rows, key=lambda r: -r["score"]):
        best.setdefault((r["kind"], r["_hash"]), r)
    out = {}
    for r in best.values():
        r.pop("_hash")
        out.setdefault(r["kind"], []).append(r)
    for kind in out:
        # A repository may publish several lists (per language / per type): keep its three biggest.
        per = {}
        ranked = []
        for r in sorted(out[kind], key=lambda r: (-r["score"], -r["count"])):
            per[r["github"]] = per.get(r["github"], 0) + 1
            if per[r["github"]] <= 3:
                ranked.append(r)
        out[kind] = ranked[:PER_KIND]
        log(kind, len(out[kind]), [r["github"] for r in out[kind][:5]])
    return out


# ---------- Stremio ----------

STREMIO_FEATURED = "https://api.strem.io/addonscollection.json"
STREMIO_COMMUNITY = "https://stremio-addons.net/api/addon_catalog/all/stremio-addons.net.json"


def stremio():
    lists = []
    for url, featured in ((STREMIO_FEATURED, True), (STREMIO_COMMUNITY, False)):
        try:
            data = fetch_json(url, limit=16 << 20)
            items = data["addons"] if isinstance(data, dict) else data
            lists += [(it, featured) for it in items if isinstance(it, dict)]
        except Exception as e:
            log("  stremio list failed:", url, e)
    seen = {}
    for it, featured in lists:
        url = str(it.get("transportUrl", ""))
        if url.startswith("https://") and url.endswith("/manifest.json") and url not in seen:
            seen[url] = featured
        elif url in seen and featured:
            seen[url] = True

    def check(item):
        url, featured = item
        try:
            m = fetch_json(url, limit=1 << 20, tries=1, timeout=12)
        except Exception:
            return None
        if not isinstance(m, dict) or not m.get("name"):
            return None
        hints = m.get("behaviorHints") or {}
        if hints.get("configurationRequired"):
            return None  # needs a setup page first; the user can still paste their configured link
        res = [r if isinstance(r, str) else (r or {}).get("name", "") for r in m.get("resources", [])]
        types = [t for t in m.get("types", []) if isinstance(t, str)][:6]
        return {
            "kind": "stremio", "url": url, "name": str(m["name"])[:60], "desc": str(m.get("description", ""))[:200],
            "version": str(m.get("version", ""))[:20], "types": types, "resources": [r for r in res if r][:6],
            "catalogs": len(m.get("catalogs") or []), "featured": featured, "adult": bool(hints.get("adult")),
        }

    with cf.ThreadPoolExecutor(24) as pool:
        rows = [r for r in pool.map(check, seen.items()) if r]
    rows.sort(key=lambda r: (not r["featured"], -r["catalogs"], r["name"].lower()))
    log("stremio:", len(rows), "of", len(seen), "answer")
    return rows[:300]


def main():
    cfg = json.load(open(CONFIG)) if os.path.exists(CONFIG) else {}
    blocked = {b.lower() for b in cfg.get("blocked", [])}
    seeds = cfg.get("sourceSeeds", [])
    repos = build_repos(blocked, seeds)
    out = {
        "version": 1, "generated": NOW.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "aniyomi": repos.get("aniyomi", []), "mihon": repos.get("mihon", []),
        "mangayomi": repos.get("mangayomi", []), "scripts": repos.get("scripts", []), "novels": repos.get("novels", []),
        "stremio": stremio(),
    }
    if sum(len(out[k]) for k in ("aniyomi", "mihon", "mangayomi", "scripts", "novels", "stremio")) == 0:
        sys.exit("nothing found; keeping the previous sources.json")
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, "sources.json"), "w") as f:
        json.dump(out, f, ensure_ascii=False, separators=(",", ":"))
    log("wrote", os.path.join(OUT, "sources.json"), os.path.getsize(os.path.join(OUT, "sources.json")), "bytes")


if __name__ == "__main__":
    main()
