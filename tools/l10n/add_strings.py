#!/usr/bin/env python3
"""r37: adds new strings to values/ and every translated base folder from one JSON table.

Table: {"key": {"en": "...", "ar": "...", "zh-Hans": "...", ...}, ...} with every language in LANGS.
Refuses to write when a language is missing or placeholders differ from English. Existing keys are replaced.
Usage: python3 tools/l10n/add_strings.py table.json && python3 tools/l10n/coverage.py
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res"
LANGS = {"ar": "ar", "zh-Hans": "b+zh+Hans", "zh-Hant": "b+zh+Hant", "bn": "bn", "de": "de", "es": "es", "fa": "fa",
         "fr": "fr", "hi": "hi", "id": "in", "it": "it", "ja": "ja", "ko": "ko", "ms": "ms", "nl": "nl", "pl": "pl",
         "pt": "pt", "ru": "ru", "th": "th", "tr": "tr", "uk": "uk", "ur": "ur", "vi": "vi"}
PH = re.compile(r"%(?:\d+\$)?[sd]")


def esc(v: str) -> str:
    v = v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    v = v.replace("\\", "\\\\").replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n")
    if v.startswith(" ") or v.endswith(" "):
        v = '"' + v + '"'
    return v


def put(path: Path, key: str, value: str):
    s = path.read_text(encoding="utf-8")
    line = f'    <string name="{key}">{esc(value)}</string>\n'
    rx = re.compile(r'^\s*<string name="' + re.escape(key) + r'"[^>]*>.*?</string>\s*\n', re.M | re.S)
    if rx.search(s):
        s = rx.sub(lambda _: line, s, count=1)
    else:
        i = s.rindex("</resources>")
        s = s[:i] + line + s[i:]
    path.write_text(s, encoding="utf-8")


def main():
    table = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
    for key, row in table.items():
        en = row["en"]
        want = sorted(PH.findall(en))
        for lang in LANGS:
            if lang not in row or not row[lang].strip():
                sys.exit(f"{key}: missing {lang}")
            if sorted(PH.findall(row[lang])) != want:
                sys.exit(f"{key}/{lang}: placeholders differ")
    for key, row in table.items():
        put(RES / "values/strings.xml", key, row["en"])
        for lang, folder in LANGS.items():
            put(RES / f"values-{folder}/strings.xml", key, row[lang])
    print(f"added {len(table)} strings in {len(LANGS) + 1} languages")


if __name__ == "__main__":
    main()
