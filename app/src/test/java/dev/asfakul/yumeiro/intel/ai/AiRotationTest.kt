/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.intel.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.profiles.Profiles
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R28 item 41: a fresh Gemini key ("AQ." keys are AI Studio keys now) must pick a model by itself, and a chat must move
 * to another model when the chosen one is gone (404 "no longer available to new users"), busy (503 "high demand") or out
 * of free use (429) — the answers Google really gives on a new free key (checked live 2026-11-29). The fake server below
 * answers per model with those bodies.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiRotationTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val realClient = AiHttp.client
    private var server: MockWebServer? = null
    private val asked = mutableListOf<String>()

    private val gone = """{"error":{"code":404,"message":"This model models/gemini-2.5-flash is no longer available to new users. Please update your code to use models/gemini-3.5-flash.","status":"NOT_FOUND"}}"""
    private val busy = """{"error":{"code":503,"message":"This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later.","status":"UNAVAILABLE"}}"""
    private val quota = """{"error":{"code":429,"message":"You exceeded your current quota, please check your plan and billing details.","status":"RESOURCE_EXHAUSTED"}}"""
    private val rejected = """{"error":{"code":401,"message":"API key not valid.","status":"UNAUTHENTICATED"}}"""
    private fun ok(text: String) = """{"candidates":[{"content":{"parts":[{"text":"$text"}]},"finishReason":"STOP"}],"modelVersion":"MODEL"}"""
    private val thinkingOnly = """{"candidates":[{"content":{"role":"model"},"finishReason":"MAX_TOKENS"}],"usageMetadata":{"thoughtsTokenCount":13}}"""
    private val list = """{"models":[""" + listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-flash-latest", "gemini-flash-lite-latest", "gemini-pro-latest",
        "gemini-3-flash-preview", "gemini-3.5-flash-lite", "gemini-2.5-flash-preview-tts", "deep-research-preview-04-2026", "antigravity-preview-latest")
        .joinToString(",") { """{"name":"models/$it","displayName":"$it","supportedGenerationMethods":["generateContent"]}""" } + "]}"

    /** model id → (code, body); anything else answers 200. */
    private var answers: Map<String, Pair<Int, String>> = emptyMap()

    @Before fun setUp() {
        dev.asfakul.yumeiro.AppStartupForTests.await()
        Profiles.resetForTests(ctx)
        AiSettings.clear(ctx); AiSettings.unload()
        AiHttp.client = { OkHttpClient() }
        val s = MockWebServer()
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (path.endsWith("/models")) return MockResponse.Builder().code(200).body(list).build()
                val model = path.substringAfter("/models/").substringBefore(":")
                synchronized(asked) { asked += model }
                val (code, body) = answers[model] ?: (200 to ok("ready from $model"))
                return MockResponse.Builder().code(code).body(body.replace("MODEL", model)).build()
            }
        }
        s.start(); server = s
        AiSettings.providerForTests = GeminiProvider(s.url("/v1beta").toString().trimEnd('/'))
        AiSettings.setProvider(ctx, AiPreset.GEMINI)
    }

    @After fun tearDown() {
        server?.close(); AiHttp.client = realClient; AiSettings.providerForTests = null
        AiSettings.clear(ctx); AiSettings.unload(); Profiles.resetForTests(ctx)
    }

    @Test fun anAqKeyIsAGeminiKeyAndCanBeSaved() {
        assertEquals(AiKeys.Guess.Provider(AiPreset.GEMINI), AiKeys.guess("AQ.TestKeyExample"))
        assertEquals(null, AiKeys.mismatch("AQ.TestKeyExample", AiPreset.GEMINI))
        assertTrue(AiKeys.mismatch("AQ.TestKeyExample", AiPreset.GROQ)!!.contains("Gemini"))
        assertEquals(AiKeys.Guess.GoogleToken, AiKeys.guess("ya29.a0Example"))
    }

    @Test fun setupSkipsGoneAndBusyModelsAndSelectsOneThatAnswers() = runBlocking {
        answers = mapOf("gemini-2.5-flash" to (404 to gone), "gemini-flash-latest" to (503 to busy), "gemini-pro-latest" to (429 to quota), "gemini-2.5-pro" to (404 to gone))
        AiSettings.setKey(ctx, "AQ.TESTKEY000000000000")
        val r = AiSettings.autoSetup(ctx)
        assertEquals("gemini-flash-lite-latest", r.model)
        assertEquals("gemini-flash-lite-latest", AiSettings.get(ctx).model)
        assertEquals("the current Flash aliases are tried first, not the retired 2.5", listOf("gemini-flash-latest", "gemini-flash-lite-latest"), asked)
        val ranked = AiCatalog.rank(AiPreset.GEMINI, r.models).map { it.id }
        assertFalse("research / agent models aren't chat models", ranked.any { it.startsWith("deep-research") || it.startsWith("antigravity") })
        assertTrue("Pro (no free quota) ranks below every Flash", ranked.indexOf("gemini-pro-latest") > ranked.indexOf("gemini-2.5-flash"))
    }

    @Test fun aThinkingModelThatOnlyThoughtStillCountsAsAnswering() = runBlocking {
        answers = mapOf("gemini-3-flash-preview" to (200 to thinkingOnly))
        AiSettings.setKey(ctx, "AQ.TESTKEY000000000000")
        assertTrue(AiSettings.probe(ctx, "gemini-3-flash-preview").ok)
    }

    @Test fun aChatOnARetiredModelMovesToOneThatAnswersAndKeepsIt() = runBlocking {
        answers = mapOf("gemini-2.5-flash" to (404 to gone), "gemini-flash-latest" to (429 to quota))
        AiSettings.setKey(ctx, "AQ.TESTKEY000000000000")
        AiSettings.models(ctx)
        AiSettings.setModel(ctx, "gemini-2.5-flash")
        val reply = AiSettings.chat(ctx, AiRequest("", "", listOf(AiMessage(true, "hi"))))
        assertEquals("ready from gemini-flash-lite-latest", reply.text)
        assertEquals("gemini-2.5-flash", reply.switchedFrom)
        assertEquals("the next message goes straight to the model that answered", "gemini-flash-lite-latest", AiSettings.get(ctx).model)
        assertFalse(AiSettings.loadStatus(ctx).getValue("gemini-2.5-flash").ok)
        asked.clear()
        AiSettings.chat(ctx, AiRequest("", "", listOf(AiMessage(true, "again"))))
        assertEquals(listOf("gemini-flash-lite-latest"), asked)
    }

    @Test fun aRejectedKeyIsNotHiddenBySwitchingModels() = runBlocking {
        answers = listOf("gemini-2.5-flash", "gemini-flash-latest", "gemini-flash-lite-latest").associateWith { 401 to rejected }
        AiSettings.setKey(ctx, "AQ.TESTKEY000000000000")
        AiSettings.setModel(ctx, "gemini-2.5-flash")
        try { AiSettings.chat(ctx, AiRequest("", "", listOf(AiMessage(true, "hi")))); fail() } catch (_: AiError.KeyRejected) {}
        assertEquals(listOf("gemini-2.5-flash"), asked)
    }

    @Test fun whenNoModelAnswersItSaysSoInPlainWords() = runBlocking {
        answers = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-flash-latest", "gemini-flash-lite-latest", "gemini-pro-latest", "gemini-3-flash-preview", "gemini-3.5-flash-lite")
            .associateWith { 429 to quota }
        AiSettings.setKey(ctx, "AQ.TESTKEY000000000000")
        AiSettings.models(ctx)
        AiSettings.setModel(ctx, "gemini-flash-latest")
        try { AiSettings.chat(ctx, AiRequest("", "", listOf(AiMessage(true, "hi")))); fail() } catch (e: AiError.Failed) {
            assertTrue(e.message!!, e.message!!.contains("None of this key's models answered"))
        }
        assertTrue("at most 1 + 5 tries: ${asked.size}", asked.size in 2..6)
    }

    @Test fun errorsMapToWhatTheUserCanDo() {
        assertTrue(AiHttp.mapError(503, busy, "m") is AiError.Busy)
        assertTrue(AiHttp.mapError(404, gone, "m") is AiError.ModelGone)
        assertTrue(AiHttp.mapError(429, quota, "m") is AiError.LimitReached)
        assertTrue(AiCatalog.shouldRotate(AiError.Busy()) && AiCatalog.shouldRotate(AiError.ModelGone("m")) && AiCatalog.shouldRotate(AiError.LimitReached()))
        assertFalse(AiCatalog.shouldRotate(AiError.KeyRejected()))
    }
}
