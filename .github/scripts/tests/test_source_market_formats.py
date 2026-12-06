#!/usr/bin/env python3
"""r37 items 2-3: the source market recognises every format Yumeiro runs (offline, no network)."""
import importlib.util, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("m", os.path.join(HERE, "..", "build_source_market.py"))
m = importlib.util.module_from_spec(spec)
sys.argv = [sys.argv[0]]
spec.loader.exec_module(m)
U = "https://raw.githubusercontent.com/a/b/main/manifest.json"


def fmt(data):
    got = m.parse_scripts(data, U) or m.parse_novels(data)
    return (got[0], got[2], len(got[1])) if got else None


def main():
    assert fmt({"name": "N", "version": "1", "scrapers": [{"id": "x", "filename": "x.js", "name": "X"}]}) == ("scripts", "nuvio", 1)
    assert fmt([{"id": "x", "filename": "x.js"}]) == ("scripts", "nuvio", 1)
    assert fmt([{"display_name": "Vega", "value": "v", "version": "1"}]) == ("scripts", "vega", 1)
    assert fmt({"sources": [{"id": "z", "file": "z.js", "name": "Z"}]}) == ("scripts", "zangetsu", 1)
    assert fmt({"plugins": [{"name": "H", "url": "https://x/p.hiki"}]}) == ("scripts", "hikari", 1)
    assert fmt({"sourceName": "S", "scriptUrl": "https://x/s.js"}) == ("scripts", "sora", 1)
    assert fmt({"modules": [{"sourceName": "S", "scriptUrl": "https://x/s.js"}, {"no": 1}]}) == ("scripts", "sora", 1)
    assert fmt([{"id": "l", "name": "L", "site": "https://l", "url": "https://x/l.js", "lang": "en"}]) == ("novels", "lnreader", 1)
    assert fmt([{"bookSourceUrl": "https://b", "bookSourceName": "书", "ruleSearch": {}}]) == ("novels", "legado", 1)
    # Not a source list: package.json, a CloudStream repo (own market), random JSON.
    assert fmt({"name": "pkg", "version": "1.0.0", "dependencies": {}}) is None
    assert fmt({"name": "cs", "manifestVersion": 1, "pluginLists": ["p.json"]}) is None
    assert fmt([1, 2, 3]) is None
    # Tree file filter keeps list files and drops app assets / tooling.
    assert m.TREE_NAMES.search("dist/manifest.json") and m.TREE_NAMES.search("plugins/v3.0.0/.dist/plugins.min.json")
    assert m.TREE_SKIP.search("app/src/main/assets/defaultData/bookSources.json") and m.TREE_SKIP.search("package.json")
    assert {"scripts", "novels"} <= set(m.SEARCH) and any("tsundoku" in q for q in m.SEARCH["mihon"])
    print("source market formats ok")


if __name__ == "__main__":
    main()
