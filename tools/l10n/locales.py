"""R28-24: the one list of interface languages Yumeiro ships (BCP 47 tag -> Android resource folder).

kind:
  full      every string written for this language (base of its family)
  variant   only the strings a speaker of this region words differently; the rest falls back to `base`
  translit  the `base` language written in Latin letters (Banglish, Hinglish, Roman Urdu)
  spelling  English regional spelling, made by rules (tools/l10n/english_variants.py)

Keep in sync with AppLanguage.SHIPPED (Kotlin) and res/xml/locales_config.xml; GroupSLocalizationTest checks all three.
"""

LOCALES = [
    # tag,          android dir,          kind,       base,      English name for prompts / tools
    ("en",          "values",             "source",   None,      "English"),
    ("en-US",       "values-en-rUS",      "spelling", "en",      "American English"),
    ("en-GB",       "values-en-rGB",      "spelling", "en",      "British English"),
    ("en-AU",       "values-en-rAU",      "spelling", "en",      "Australian English"),
    ("en-CA",       "values-en-rCA",      "spelling", "en",      "Canadian English"),
    ("bn",          "values-bn",          "full",     None,      "Bangla (Bangladesh, standard written Bangla)"),
    ("bn-IN",       "values-bn-rIN",      "variant",  "bn",      "Bangla as written in West Bengal, India"),
    ("bn-Latn",     "values-b+bn+Latn",   "translit", "bn",      "Banglish"),
    ("ar",          "values-ar",          "full",     None,      "Modern Standard Arabic"),
    ("ar-EG",       "values-ar-rEG",      "variant",  "ar",      "Arabic as used in Egypt"),
    ("ar-SA",       "values-ar-rSA",      "variant",  "ar",      "Arabic as used in Saudi Arabia and the Gulf"),
    ("ar-MA",       "values-ar-rMA",      "variant",  "ar",      "Arabic as used in Morocco and the Maghreb"),
    ("fr",          "values-fr",          "full",     None,      "French (France)"),
    ("fr-CA",       "values-fr-rCA",      "variant",  "fr",      "Canadian French (Quebec)"),
    ("hi",          "values-hi",          "full",     None,      "Hindi (Devanagari)"),
    ("hi-Latn",     "values-b+hi+Latn",   "translit", "hi",      "Hinglish (Hindi in Latin letters)"),
    ("ur",          "values-ur",          "full",     None,      "Urdu (Pakistan, Nastaliq/Arabic script)"),
    ("ur-IN",       "values-ur-rIN",      "variant",  "ur",      "Urdu as used in India"),
    ("ur-Latn",     "values-b+ur+Latn",   "translit", "ur",      "Roman Urdu (Urdu in Latin letters)"),
    ("es",          "values-es",          "full",     None,      "Spanish (Spain)"),
    ("es-419",      "values-b+es+419",    "variant",  "es",      "Latin American Spanish"),
    ("pt",          "values-pt",          "full",     None,      "Brazilian Portuguese"),
    ("pt-PT",       "values-pt-rPT",      "variant",  "pt",      "European Portuguese (Portugal)"),
    ("de",          "values-de",          "full",     None,      "German"),
    ("it",          "values-it",          "full",     None,      "Italian"),
    ("ru",          "values-ru",          "full",     None,      "Russian"),
    ("uk",          "values-uk",          "full",     None,      "Ukrainian"),
    ("pl",          "values-pl",          "full",     None,      "Polish"),
    ("nl",          "values-nl",          "full",     None,      "Dutch"),
    ("tr",          "values-tr",          "full",     None,      "Turkish"),
    ("fa",          "values-fa",          "full",     None,      "Persian (Farsi)"),
    ("zh-Hans",     "values-b+zh+Hans",   "full",     None,      "Simplified Chinese (Mainland China)"),
    ("zh-Hant",     "values-b+zh+Hant",   "full",     None,      "Traditional Chinese (Taiwan)"),
    ("zh-Hant-HK",  "values-b+zh+Hant+HK", "variant", "zh-Hant", "Traditional Chinese as used in Hong Kong"),
    ("ja",          "values-ja",          "full",     None,      "Japanese"),
    ("ko",          "values-ko",          "full",     None,      "Korean"),
    ("id",          "values-in",          "full",     None,      "Indonesian"),
    ("ms",          "values-ms",          "full",     None,      "Malay (Malaysia)"),
    ("th",          "values-th",          "full",     None,      "Thai"),
    ("vi",          "values-vi",          "full",     None,      "Vietnamese"),
]

# CLDR plural categories Android uses for <plurals> (only the forms each language actually has).
PLURALS = {
    "en": ["one", "other"], "bn": ["one", "other"], "hi": ["one", "other"], "ur": ["one", "other"],
    "ar": ["zero", "one", "two", "few", "many", "other"], "fr": ["one", "many", "other"],
    "es": ["one", "many", "other"], "pt": ["one", "many", "other"], "it": ["one", "many", "other"],
    "de": ["one", "other"], "nl": ["one", "other"], "tr": ["one", "other"], "fa": ["one", "other"],
    "ru": ["one", "few", "many", "other"], "uk": ["one", "few", "many", "other"], "pl": ["one", "few", "many", "other"],
    "zh": ["other"], "ja": ["other"], "ko": ["other"], "id": ["other"], "in": ["other"], "ms": ["other"],
    "th": ["other"], "vi": ["other"],
}


def by_tag(tag):
    return next(l for l in LOCALES if l[0] == tag)


def lang_of(tag):
    return tag.split("-")[0]
