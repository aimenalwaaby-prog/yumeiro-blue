/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.novel.NovelSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Carried r32 item 24 on the emulator's real text-to-speech engine: an English chapter from a site listed under
 * Chinese is spoken by an English voice (a Chinese voice spells English letter by letter), paragraph by paragraph
 * to the end. Log tag YuR33Tts; R33TTS_RESULT_A PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR33ReadAloudDeviceTest {
    @Test fun a_englishChapterFromAChineseSiteIsSpokenInEnglishToTheEnd() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val events = CopyOnWriteArrayList<NovelSpeech.Event>()
        val ready = CountDownLatch(1); val done = CountDownLatch(1)
        var sp: NovelSpeech? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            sp = NovelSpeech(ctx) { ev ->
                events += ev
                if (ev is NovelSpeech.Event.Ready) ready.countDown()
                if (ev is NovelSpeech.Event.Finished || ev is NovelSpeech.Event.Failed) done.countDown()
            }
        }
        assertTrue("engine answered", ready.await(30, TimeUnit.SECONDS))
        val ok = (events.first { it is NovelSpeech.Event.Ready } as NovelSpeech.Event.Ready).ok
        Log.i("YuR33Tts", "R33TTS engine ready=$ok")
        assumeTrue("this emulator image has no text-to-speech engine", ok)
        val paras = listOf("The young man looked up at the sky.", "\"Are you coming?\" she asked, smiling.", "He nodded.")
        var started = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync { started = sp!!.speak(paras, 0, 1.6f, "zh") }
        assertTrue("speaking started", started)
        val lang = sp!!.voiceLanguage
        Log.i("YuR33Tts", "R33TTS voice language=$lang")
        assertTrue("finished speaking", done.await(60, TimeUnit.SECONDS))
        val spoken = events.filterIsInstance<NovelSpeech.Event.Speaking>().map { it.index }
        Log.i("YuR33Tts", "R33TTS events=$events")
        InstrumentationRegistry.getInstrumentation().runOnMainSync { sp!!.shutdown() }
        assertTrue("no failure: $events", events.none { it is NovelSpeech.Event.Failed })
        assertEquals("an English voice reads English text", "en", lang)
        assertEquals("every paragraph spoken in order", listOf(0, 1, 2), spoken)
        Log.i("YuR33Tts", "R33TTS_RESULT_A PASS")
    }
}
