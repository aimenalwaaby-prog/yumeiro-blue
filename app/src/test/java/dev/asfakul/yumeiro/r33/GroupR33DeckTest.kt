/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.ui.screens.online.YumixDeck
import dev.asfakul.yumeiro.ui.screens.online.YumixDeck.Card
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r33 item 37: the Yumix playing-card hand. */
class GroupR33DeckTest {
    @Test fun allSevenInTheOwnersOrder() = assertEquals(
        listOf(Card.GENRES, Card.COMING_UP, Card.LAST_WATCHED, Card.SERVICES, Card.IF_YOU_LIKE, Card.DISCOVER, Card.RANDOM_FOR_YOU),
        YumixDeck.cards(discover = true, upcoming = true, lastWatched = true, forYou = true),
    )

    @Test fun cardsWithNowhereToGoAreLeftOut() {
        assertEquals(listOf(Card.GENRES, Card.SERVICES, Card.IF_YOU_LIKE, Card.DISCOVER), YumixDeck.cards(true, false, false, false))
        assertEquals(emptyList<Card>(), YumixDeck.cards(discover = false, upcoming = true, lastWatched = true, forYou = false))
    }

    @Test fun facesDropBlanksAndPreferUnusedPictures() {
        val f = YumixDeck.faces(listOf(Card.DISCOVER, Card.SERVICES), mapOf(
            Card.DISCOVER to listOf("a", "", null, "b", "a"),
            Card.SERVICES to listOf("a", "c"),
        ), per = 2)
        assertEquals(listOf("a", "b"), f[0].images)
        assertEquals("c", f[1].images.first())
        assertTrue(f[1].images.contains("a"))
    }

    @Test fun oneCardTurnsPerTick() {
        val faces = (0 until 4).map { YumixDeck.Face(Card.entries[it], listOf("x$it", "y$it")) }
        val at = { t: Int -> faces.mapIndexed { i, f -> YumixDeck.imageAt(f, t, i, faces.size) } }
        assertEquals(listOf("x0", "x1", "x2", "x3"), at(0))
        for (t in 1..8) assertEquals("tick $t turns exactly one card", 1, at(t).zip(at(t - 1)).count { (a, b) -> a != b })
        assertNotEquals(at(0), at(4))
        assertNull(YumixDeck.imageAt(YumixDeck.Face(Card.GENRES, emptyList()), 3, 0, 4))
    }

    /** r33b: Genres, Streaming service and Discover open their "See all" page instead of scrolling the feed. */
    @Test fun sectionCardsOpenTheirSeeAllPage() {
        assertEquals(YumixDeck.Page.GENRES, YumixDeck.page(Card.GENRES))
        assertEquals(YumixDeck.Page.SERVICES, YumixDeck.page(Card.SERVICES))
        assertEquals(YumixDeck.Page.DISCOVER, YumixDeck.page(Card.DISCOVER))
        listOf(Card.GENRES, Card.SERVICES, Card.DISCOVER).forEach { assertNull("$it does not scroll", YumixDeck.targetKey(it)) }
        // If you like has no See all page: it still brings its row into view.
        assertNull(YumixDeck.page(Card.IF_YOU_LIKE))
        assertEquals("discover_DISCOVER_if_you_like", YumixDeck.targetKey(Card.IF_YOU_LIKE))
        listOf(Card.COMING_UP, Card.LAST_WATCHED, Card.RANDOM_FOR_YOU).forEach { assertNull(YumixDeck.page(it)); assertNull(YumixDeck.targetKey(it)) }
    }
}
