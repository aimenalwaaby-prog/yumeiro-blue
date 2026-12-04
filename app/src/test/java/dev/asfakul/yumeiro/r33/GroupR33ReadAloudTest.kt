/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.sources.novel.NovelSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r33 (carried r32) item 24: read aloud speaks words in the language they are written in, sentence by sentence. */
class GroupR33ReadAloudTest {
    private val english = "The young man looked up at the sky. \"Are you coming?\" she asked."

    @Test fun englishTextUnderAChineseSiteIsReadByAnEnglishVoice() {
        assertNull("device voice for Latin text on a Latin device", NovelSpeech.voiceLang(english, "zh", deviceLang = "en"))
        assertEquals("en", NovelSpeech.voiceLang(english, "Chinese", deviceLang = "ja"))
        assertEquals("en", NovelSpeech.voiceLang(english, "English", deviceLang = "en"))
    }

    @Test fun pluginLanguageKeptWhenTheScriptMatches() {
        assertEquals("ja", NovelSpeech.voiceLang("彼はゆっくりと立ち上がった。", "ja"))
        assertEquals("zh", NovelSpeech.voiceLang("他慢慢地站了起来。", null))
        assertEquals("ja", NovelSpeech.voiceLang("彼はゆっくりと立ち上がった。", "en"))
        assertEquals("ko", NovelSpeech.voiceLang("그는 천천히 일어났다.", "multi"))
        assertEquals("es", NovelSpeech.voiceLang("Él se levantó despacio.", "Spanish"))
    }

    @Test fun languageNamesAndCodes() {
        assertEquals("en", NovelSpeech.langCode("English"))
        assertEquals("pt", NovelSpeech.langCode("pt-BR"))
        assertNull(NovelSpeech.langCode("multi"))
        assertNull(NovelSpeech.langCode(""))
    }

    @Test fun spelledOutTextIsReadAsWords() {
        assertEquals("Hello there", NovelSpeech.clean("H E L L O there"))
        assertEquals("Nooo, stop", NovelSpeech.clean("N-o-o-o, stop"))
        assertEquals("Wait\u2026 what", NovelSpeech.clean("Wait...... what"))
        assertEquals("Then, silence", NovelSpeech.clean("Then ***** silence"))
        assertEquals("He shouted Enough at them", NovelSpeech.clean("He shouted ENOUGH at them"))
        assertEquals("NASA is short", NovelSpeech.clean("NASA is short"))
    }

    @Test fun sentencesAreSeparatePhrasesAndDialogueIsBrighter() {
        val p = NovelSpeech.phrases(english, 3_900)
        assertEquals(listOf("The young man looked up at the sky.", "\"Are you coming?\"", "she asked."), p.map { it.text })
        assertEquals(1f, p[0].pitch)
        assertTrue("dialogue said brighter", p[1].pitch > 1f)
        assertTrue(p.all { it.text.split(' ').size > 1 })
    }
}
