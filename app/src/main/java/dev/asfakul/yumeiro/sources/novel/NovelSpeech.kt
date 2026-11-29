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
        t.setSpeechRate(rate.coerceIn(0.5f, 3f))
        if (!lang.isNullOrBlank()) {
            val r = runCatching { t.setLanguage(Locale.forLanguageTag(lang)) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (r < 0) runCatching { t.setLanguage(Locale.getDefault()) }
        }
        val max = runCatching { TextToSpeech.getMaxSpeechInputLength() }.getOrDefault(4000).coerceAtLeast(200) - 50
        var first = true
        var last: String? = null
        for (i in from until texts.size) {
            val pieces = split(texts[i], max)
            pieces.forEachIndexed { k, piece ->
                val id = "$i:$k:${pieces.size}"
                t.speak(piece, if (first) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
                first = false
                last = id
            }
        }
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

    companion object {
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
