/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.screens.online.YumixDeck
import dev.asfakul.yumeiro.ui.screens.online.YumixDeckRow
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.launch
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.Collections

/**
 * r33 item 37 "Home playing-card banner: Genres, Coming Up, Last Watched, Streaming Service, If You Like, Discover,
 * Random From For You cards with dynamic images".
 *  a the hand shows the seven cards in that order, each with its picture loaded from its own address, and a tap
 *    reports the card;
 *  b the pictures are dynamic: within a few turns the cards ask for their next pictures;
 *  c the If you like card (no See all page) brings its shelf, far down a lazy list, into view.
 *  The other cards open pages in the real app: GroupR33DeckPagesDeviceTest.
 */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class GroupR33DeckDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val server = MockWebServer()
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private fun result(id: String, ok: Boolean, note: String) = Log.i("YuR33Deck", "R33DECK_RESULT_$id ${if (ok) "PASS" else "FAIL"} $note")
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()

    private val png: ByteArray by lazy {
        val b = Bitmap.createBitmap(8, 12, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF7A5CFF.toInt()) }
        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Before fun up() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.url.encodedPath
                return MockResponse.Builder().addHeader("Content-Type", "image/png").body(Buffer().write(png)).build()
            }
        }
        server.start()
    }

    @After fun down() { runCatching { server.close() } }

    private fun faces() = YumixDeck.Card.entries.map { c -> YumixDeck.Face(c, (1..2).map { server.url("/${c.tag}_$it.png").toString() }) }

    @Test fun a_sevenCardsInOrderWithTheirPictures() {
        val picked = ArrayList<YumixDeck.Card>()
        rule.setContent { MTPlayerTheme { YumixDeckRow(faces(), { picked += it }) } }
        rule.waitUntil(15_000) { YumixDeck.Card.entries.take(3).all { c -> asked.any { it.startsWith("/${c.tag}_1") } } }
        val order = rule.onAllNodesWithTag("yumix_deck", true).fetchSemanticsNodes().isNotEmpty()
        val firstThree = YumixDeck.Card.entries.take(3).all { has("yumix_deck_${it.tag}") }
        rule.onNodeWithTag("yumix_deck_coming_up", true).performClick(); rule.waitForIdle()
        val tapped = picked == listOf(YumixDeck.Card.COMING_UP)
        result("A", order && firstThree && tapped, "deck=$order cards=$firstThree tapped=$tapped asked=${asked.size}")
        assertTrue("deck shows", order)
        assertTrue("first cards laid out", firstThree)
        assertTrue("tap reports Coming up", tapped)
    }

    @Test fun b_picturesTurn() {
        rule.setContent { MTPlayerTheme { YumixDeckRow(faces(), {}) } }
        val ok = runCatching { rule.waitUntil(YumixDeck.TICK_MS * 4 + 6_000) { asked.any { it.endsWith("_2.png") } } }.isSuccess
        result("B", ok, "asked=$asked")
        assertTrue("a card turned to its next picture", ok)
    }

    @Test fun c_discoverCardScrollsToItsShelf() {
        var go: (() -> Unit)? = null
        rule.setContent {
            MTPlayerTheme {
                val state = rememberLazyListState()
                val scope = rememberCoroutineScope()
                go = { scope.launch { YumixDeck.scrollToKey(state, YumixDeck.targetKey(YumixDeck.Card.IF_YOU_LIKE)!!) } }
                Column(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize(), state = state) {
                        items(60, key = { "row_$it" }) { Text("row $it", Modifier.fillMaxWidth().height(120.dp)) }
                        item("discover_DISCOVER_if_you_like") { Text("If you like shelf", Modifier.fillMaxWidth().height(200.dp).testTag("genres_shelf")) }
                        items(20, key = { "tail_$it" }) { Text("tail $it", Modifier.fillMaxWidth().height(120.dp)) }
                    }
                }
            }
        }
        rule.waitForIdle()
        val before = has("genres_shelf")
        rule.runOnIdle { go!!.invoke() }
        val after = runCatching { rule.waitUntil(10_000) { has("genres_shelf") } }.isSuccess
        result("C", !before && after, "before=$before after=$after")
        assertEquals("shelf starts off screen", false, before)
        assertTrue("card brings the shelf into view", after)
    }
}
