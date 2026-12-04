/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * R29 item 3: read aloud for the novel reader, with the phone's own text-to-speech engine (no extra download in the
 * app, works offline with the engine's voices). Speaks paragraph by paragraph so the reader can follow along and
 * jump; "pause" stops and remembers the paragraph, "play" goes on from it. Every event arrives on the main thread.
 */
class NovelSpeech(context: Context, private val onEvent: (Event) -> Unit) {
    sealed interface Event {
        /** The engine is up ([ok]) or there is no text-to-speech engine on this device. */
        data class Ready(val ok: Boolean) : Event
        /** Paragraph [index] started. */
        data class Speaking(val index: Int) : Event
        /** The last paragraph finished. */
        data object Finished : Event
        data class Failed(val message: String) : Event
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var ready = false
    @Volatile private var lastId: String? = null
    private var tts: TextToSpeech? = null

    val isReady: Boolean get() = ready

    /** The language of the voice in use (for checks and the reader's voice line). */
    val voiceLanguage: String? get() = runCatching { tts?.voice?.locale?.language ?: tts?.language?.language }.getOrNull()

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val id = utteranceId ?: return
            if (id.substringAfter(':').substringBefore(':') != "0") return // only the first piece of a paragraph
            val i = id.substringBefore(':').toIntOrNull() ?: return
            main.post { onEvent(Event.Speaking(i)) }
        }
        override fun onDone(utteranceId: String?) {
            if (utteranceId != null && utteranceId == lastId) main.post { onEvent(Event.Finished) }
        }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) { main.post { onEvent(Event.Failed("error")) } }
        override fun onError(utteranceId: String?, errorCode: Int) { main.post { onEvent(Event.Failed("error $errorCode")) } }
        override fun onStop(utteranceId: String?, interrupted: Boolean) = Unit
    }

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) tts?.setOnUtteranceProgressListener(listener)
            main.post { onEvent(Event.Ready(ready)) }
        }
    }

    /**
     * Speaks [texts] from paragraph [from] on, at [rate] (1 = normal), in [lang] when the engine has it (else its own
     * default voice). Returns false when the engine isn't ready or there is nothing to say.
     */
    fun speak(texts: List<String>, from: Int, rate: Float, lang: String?): Boolean {
        val t = tts ?: return false
        if (!ready || from !in texts.indices) return false
        t.setOnUtteranceProgressListener(listener)
        t.stop()
        val base = rate.coerceIn(0.5f, 3f)
        // r33 item 24: the voice follows the words on the page. A Chinese or Japanese voice given English text (a
        // translation site listed under its source language) spells it letter by letter; the text decides now.
        val sample = texts.subList(from, minOf(texts.size, from + 6)).joinToString(" ")
        val want = voiceLang(sample, lang)
        val loc = want?.let { Locale.forLanguageTag(it) }
        val r = if (loc == null) TextToSpeech.LANG_NOT_SUPPORTED else runCatching { t.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (r < 0) runCatching { t.setLanguage(Locale.getDefault()) }
        // The best installed voice of that language: the engine's default is often a compact, flat one.
        runCatching {
            val cur = t.voice
            val lng = (loc ?: cur?.locale ?: Locale.getDefault()).language
            val best = t.voices.orEmpty().filter { it.locale.language == lng }
                .filter { "notInstalled" !in it.features.orEmpty() }
                .maxWithOrNull(compareBy<android.speech.tts.Voice>({ if (it.isNetworkConnectionRequired) 0 else 1 }, { it.quality }, { if (it.locale.country == cur?.locale?.country) 1 else 0 }))
            if (best != null && best.name != cur?.name && best.quality >= (cur?.quality ?: 0)) t.setVoice(best)
        }
        val max = runCatching { TextToSpeech.getMaxSpeechInputLength() }.getOrDefault(4000).coerceAtLeast(200) - 50
        var first = true
        var last: String? = null
        for (i in from until texts.size) {
            val pieces = phrases(clean(texts[i]), max)
            pieces.forEachIndexed { k, ph ->
                val id = "$i:$k:${pieces.size}"
                // Dialogue a touch brighter than narration, questions and exclamations kept as written: the engine's
                // own intonation does the rest. Pitch and rate are read by the engine per utterance.
                t.setPitch(ph.pitch)
                t.setSpeechRate(base * ph.pace)
                t.speak(ph.text, if (first) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
                first = false
                last = id
            }
            // A breath between paragraphs, as a reader takes one.
            if (i < texts.size - 1) t.playSilentUtterance(PARAGRAPH_PAUSE_MS, TextToSpeech.QUEUE_ADD, "$i:p")
        }
        t.setPitch(1f); t.setSpeechRate(base)
        lastId = last
        return last != null
    }

    fun stop() { lastId = null; runCatching { tts?.stop() } }

    fun shutdown() {
        lastId = null
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
        ready = false
    }

    /** One spoken phrase: its text and how it is said (pitch and pace relative to normal). */
    data class Phrase(val text: String, val pitch: Float, val pace: Float)

    companion object {
        const val PARAGRAPH_PAUSE_MS = 320L
        private val SPACED = Regex("""\b(?:\p{L}[ .\-]){3,}\p{L}\b""")
        private val RUNS = Regex("""([.\u2026\u2014\-_~*=#])\1{2,}""")
        private val CAPS = Regex("""\b\p{Lu}{5,}\b""")
        private val SENTENCE = Regex("""(?<=[.!?\u3002\uff01\uff1f\u2026][\"'\u201d\u2019\u300d\u300f)]?)\s+""")
        private val WS = Regex("""\s+""")
        private val QUOTED = Regex("""^[\"'\u201c\u2018\u300c\u300e]""")
        private val NAMES = mapOf(
            "english" to "en", "japanese" to "ja", "chinese" to "zh", "korean" to "ko", "spanish" to "es", "portuguese" to "pt",
            "french" to "fr", "german" to "de", "italian" to "it", "russian" to "ru", "arabic" to "ar", "indonesian" to "id",
            "vietnamese" to "vi", "thai" to "th", "turkish" to "tr", "polish" to "pl", "ukrainian" to "uk", "hindi" to "hi",
            "bengali" to "bn", "bangla" to "bn",
        )

        /** Pure: a language code from a plugin's code or name ("English", "en-US", "multi"); null when it isn't one. */
        fun langCode(lang: String?): String? {
            val l = lang?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (l.isEmpty()) return null
            NAMES[l]?.let { return it }
            val head = l.substringBefore('-').substringBefore('_')
            return head.takeIf { it.length in 2..3 && it.all { c -> c in 'a'..'z' } && it != "mul" }
        }

        /** Pure: the script most letters of [text] are written in. */
        fun script(text: String): String {
            var latin = 0; var han = 0; var kana = 0; var hangul = 0; var cyr = 0; var arab = 0; var thai = 0; var deva = 0; var beng = 0
            for (ch in text) {
                if (!ch.isLetter()) continue
                when (Character.UnicodeBlock.of(ch)) {
                    Character.UnicodeBlock.HIRAGANA, Character.UnicodeBlock.KATAKANA -> kana++
                    Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS, Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A -> han++
                    Character.UnicodeBlock.HANGUL_SYLLABLES, Character.UnicodeBlock.HANGUL_JAMO -> hangul++
                    Character.UnicodeBlock.CYRILLIC -> cyr++
                    Character.UnicodeBlock.ARABIC -> arab++
                    Character.UnicodeBlock.THAI -> thai++
                    Character.UnicodeBlock.DEVANAGARI -> deva++
                    Character.UnicodeBlock.BENGALI -> beng++
                    else -> if (ch.code < 0x250) latin++
                }
            }
            val cjk = han + kana
            val top = listOf("latin" to latin, "cjk" to cjk, "hangul" to hangul, "cyrillic" to cyr, "arabic" to arab, "thai" to thai, "devanagari" to deva, "bengali" to beng).maxBy { it.second }
            if (top.second == 0) return "none"
            return if (top.first == "cjk") (if (kana * 10 >= cjk) "ja" else "zh") else top.first
        }

        private fun scriptOf(code: String): String = when (code) {
            "ja" -> "ja"; "zh" -> "zh"; "ko" -> "hangul"; "ru", "uk", "bg", "sr", "be", "kk" -> "cyrillic"
            "ar", "fa", "ur" -> "arabic"; "th" -> "thai"; "hi", "mr", "ne" -> "devanagari"; "bn" -> "bengali"; else -> "latin"
        }

        /**
         * Pure: the language to speak [text] in. The plugin's language when the words are written in its script;
         * otherwise the language of the script itself (Latin: null, the device's own voice, unless the device
         * speaks a non-Latin language, then English).
         */
        fun voiceLang(text: String, pluginLang: String?, deviceLang: String = Locale.getDefault().language): String? {
            val sc = script(text)
            val code = langCode(pluginLang)
            if (sc == "none") return code
            if (code != null && scriptOf(code) == sc) return code
            return when (sc) {
                "ja" -> "ja"; "zh" -> "zh"; "hangul" -> "ko"; "cyrillic" -> "ru"; "arabic" -> "ar"; "thai" -> "th"; "devanagari" -> "hi"; "bengali" -> "bn"
                else -> if (scriptOf(deviceLang) == "latin") null else "en"
            }
        }

        /**
         * Pure: the text as a reader would say it. Letter-spaced words (H E L L O, N-o-o-o) are read as words,
         * runs of dots, dashes and stars are a short pause, and shouted words are not spelled out.
         */
        fun clean(text: String): String {
            var t = text.replace('\u00a0', ' ').replace("\u200b", "").replace("\u00ad", "")
            t = SPACED.replace(t) { m -> m.value.filter { it.isLetter() } }
            t = RUNS.replace(t) { m -> if (m.groupValues[1] == "." || m.groupValues[1] == "\u2026") "\u2026" else "," }
            t = CAPS.replace(t) { m -> m.value.lowercase().replaceFirstChar { it.titlecase() } }
            return t.replace(WS, " ").replace(" ,", ",").trim()
        }

        /** Pure: [text] as phrases of whole sentences (none longer than [max]), dialogue marked to be said brighter. */
        fun phrases(text: String, max: Int): List<Phrase> {
            if (text.isBlank()) return listOf(Phrase(" ", 1f, 1f))
            return SENTENCE.split(text).filter { it.isNotBlank() }.flatMap { s -> split(s, max) }.map { s ->
                val dialogue = QUOTED.containsMatchIn(s)
                val loud = s.trimEnd('"', '\'', '\u201d', '\u2019', '\u300d').endsWith("!")
                Phrase(s, pitch = when { dialogue && loud -> 1.1f; dialogue -> 1.05f; else -> 1f }, pace = if (loud) 1.04f else 1f)
            }
        }

        /** Splits [text] into pieces of at most [max] characters, at a sentence or word break where it can. */
        fun split(text: String, max: Int): List<String> {
            val t = text.trim()
            if (t.isEmpty()) return listOf(" ")
            if (t.length <= max) return listOf(t)
            val out = ArrayList<String>()
            var rest = t
            while (rest.length > max) {
                val window = rest.substring(0, max)
                var cut = maxOf(window.lastIndexOf(". "), window.lastIndexOf("! "), window.lastIndexOf("? "), window.lastIndexOf("。"))
                if (cut < max / 2) cut = window.lastIndexOf(' ')
                if (cut < max / 4) cut = max - 1
                out += rest.substring(0, cut + 1).trim()
                rest = rest.substring(cut + 1).trimStart()
            }
            if (rest.isNotBlank()) out += rest
            return out
        }
    }
}
