/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.reducedMotion
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.delay

/**
 * r33 item 37: the Yumix "playing-card" banner — a hand of tall cards near the top of Home, one per way in:
 * Genres, Coming up, Last watched, Streaming service, If you like, Discover, Random from For you.
 *
 * Every card wears real pictures from what that card opens (the genre cards' art, the calendar's posters, the last
 * title watched, today's hot titles, the For you pick) and turns to the next one every few seconds (one card at a
 * time, standing still with reduced motion). No picture yet: the theme's own gradient, never invented artwork.
 * The hand is dealt in once when Home first shows it; a pressed card lifts.
 */
/** r36 Form 1 (#74 comment, "switch off Yumix Genres / Services / Discover cards"): the cards the profile turned off. */
internal object YumixDeckPrefs {
    const val PREFS = "yumix_deck"
    private const val KEY = "hidden"
    private val _hidden = kotlinx.coroutines.flow.MutableStateFlow<Set<YumixDeck.Card>>(emptySet())
    val hidden: kotlinx.coroutines.flow.StateFlow<Set<YumixDeck.Card>> = _hidden

    private fun prefs(context: android.content.Context) = context.applicationContext.getSharedPreferences(
        runCatching { dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS) }.getOrDefault(PREFS), android.content.Context.MODE_PRIVATE)

    /** Reads the open profile's choice (call again after a profile switch). */
    fun init(context: android.content.Context) {
        val tags = prefs(context).getStringSet(KEY, emptySet()).orEmpty()
        _hidden.value = YumixDeck.Card.entries.filter { it.tag in tags }.toSet()
    }

    fun isOn(card: YumixDeck.Card) = card !in _hidden.value

    fun setOn(context: android.content.Context, card: YumixDeck.Card, on: Boolean) {
        val next = if (on) _hidden.value - card else _hidden.value + card
        _hidden.value = next
        prefs(context).edit().putStringSet(KEY, next.map { it.tag }.toSet()).apply()
    }
}

internal object YumixDeck {
    enum class Card(val tag: String, val pip: String) {
        GENRES("genres", "類"), COMING_UP("coming_up", "予"), LAST_WATCHED("last_watched", "続"), SERVICES("services", "配"),
        IF_YOU_LIKE("if_you_like", "好"), DISCOVER("discover", "探"), RANDOM_FOR_YOU("random_for_you", "運"),
    }

    data class Face(val card: Card, val images: List<String>)

    /** One card turns to its next picture every tick, so each card turns every (cards x tick). */
    const val TICK_MS = 1_600L
    const val MAX_IMAGES = 3

    /** Pure: the cards that have somewhere to go, in the owner's order. Fewer than three: no hand at all. */
    fun cards(discover: Boolean, upcoming: Boolean, lastWatched: Boolean, forYou: Boolean, hidden: Set<Card> = emptySet()): List<Card> {
        val out = Card.entries.filter {
            // r36 Form 1 (#74 comment): the user switches cards off in Settings › Layout › Yumix cards.
            it !in hidden && when (it) {
                Card.GENRES, Card.SERVICES, Card.IF_YOU_LIKE, Card.DISCOVER -> discover
                Card.COMING_UP -> upcoming
                Card.LAST_WATCHED -> lastWatched
                Card.RANDOM_FOR_YOU -> forYou
            }
        }
        return if (out.size >= 3) out else emptyList()
    }

    /**
     * Pure: up to [per] pictures per card from its own [candidates], blank and repeated ones dropped, a picture an
     * earlier card already wears skipped while the card has another (each card looks like itself).
     */
    fun faces(order: List<Card>, candidates: Map<Card, List<String?>>, per: Int = MAX_IMAGES): List<Face> {
        val used = HashSet<String>()
        return order.map { c ->
            val own = candidates[c].orEmpty().filterNotNull().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val fresh = own.filter { it !in used }
            val pick = (fresh + own.filter { it in used }).take(per)
            used += pick
            Face(c, pick)
        }
    }

    /**
     * Pure: the picture the card at [position] of [count] shows on [tick]. One card turns per tick, left to right,
     * so the hand never flips all at once.
     */
    fun imageAt(face: Face, tick: Int, position: Int, count: Int): String? {
        if (face.images.isEmpty()) return null
        val turns = Math.floorDiv(tick + count - 1 - position, count.coerceAtLeast(1))
        return face.images[turns.mod(face.images.size)]
    }

    /** The full page a card opens: the same page as its section's "See all" (a real route, Back returns to Yumix). */
    enum class Page { GENRES, SERVICES, DISCOVER }

    /** Pure: the page a card opens (null = the card has its own action: Coming up, Last watched, a random pick). */
    fun page(card: Card): Page? = when (card) {
        Card.GENRES -> Page.GENRES
        Card.SERVICES -> Page.SERVICES
        Card.DISCOVER -> Page.DISCOVER
        else -> null
    }

    /** Opens [page]: All genres, All services, or the Discover page (the same routes as the shelves' "See all"). */
    fun open(page: Page) = when (page) {
        Page.GENRES -> Discover.openGenres(dev.asfakul.yumeiro.sources.hub.GenreCatalog.Kind.ALL)
        Page.SERVICES -> Discover.openServices()
        Page.DISCOVER -> Discover.openFilter(dev.asfakul.yumeiro.sources.hub.DiscoverFilter())
    }

    /**
     * Pure: the Discover list row a card scrolls to. Only If you like: its row has no "See all" page (it follows the
     * title you pick in its own menu), so the card brings the row into view. Every other card opens a page.
     */
    fun targetKey(card: Card): String? = when (card) {
        Card.IF_YOU_LIKE -> "discover_DISCOVER_if_you_like"
        else -> null
    }

    /** Pure: the text on a card. */
    fun label(card: Card): String = when (card) {
        Card.GENRES -> tr(R.string.dw_genres, "Genres")
        Card.COMING_UP -> tr(R.string.coming_up, "Coming up")
        Card.LAST_WATCHED -> tr(R.string.deck_last_watched, "Last watched")
        Card.SERVICES -> tr(R.string.deck_streaming_service, "Streaming service")
        Card.IF_YOU_LIKE -> tr(R.string.deck_if_you_like, "If you like")
        Card.DISCOVER -> tr(R.string.discover, "Discover")
        Card.RANDOM_FOR_YOU -> tr(R.string.deck_random_for_you, "Random from For you")
    }

    /**
     * Brings the list row [key] into view: it is lazily laid out, so the list steps down a screen at a time until the
     * row is composed, then settles on it (at most [maxSteps] screens; the row may not exist yet).
     */
    suspend fun scrollToKey(state: LazyListState, key: String, maxSteps: Int = 24): Boolean {
        repeat(maxSteps) {
            val hit = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
            if (hit != null) { state.animateScrollToItem(hit.index); return true }
            val step = state.layoutInfo.viewportSize.height.coerceAtLeast(400) * 0.9f
            if (!state.canScrollForward) return false
            state.scrollBy(step)
        }
        return false
    }
}

@Composable
internal fun YumixDeckRow(faces: List<YumixDeck.Face>, onPick: (YumixDeck.Card) -> Unit, modifier: Modifier = Modifier) {
    if (faces.isEmpty()) return
    val reduced = reducedMotion()
    var tick by remember { mutableIntStateOf(0) }
    val started = dev.asfakul.yumeiro.ui.components.rememberIsStarted()
    val auto = remember { android.os.Build.FINGERPRINT != "robolectric" }
    LaunchedEffect(reduced, started) {
        if (reduced || !started || !auto) return@LaunchedEffect
        while (true) {
            delay(YumixDeck.TICK_MS)
            if (dev.asfakul.yumeiro.player.HeatGuard.allowDecorativeMotion()) tick++
        }
    }
    LazyRow(
        modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("yumix_deck"),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(faces, key = { _, f -> f.card.tag }) { i, f ->
            DeckCard(f, YumixDeck.imageAt(f, tick, i, faces.size), i, reduced) { onPick(f.card) }
        }
    }
}

@Composable
private fun DeckCard(face: YumixDeck.Face, image: String?, index: Int, reduced: Boolean, onClick: () -> Unit) =
    PlayingCard(YumixDeck.label(face.card), face.card.pip, image, index, reduced, "yumix_deck_${face.card.tag}", onClick)

/**
 * The Yumix playing card: a tall card dealt in once, a pressed card lifts, a picture crossfades in, the mark in two
 * corners like a playing card's pips. r36 N4: shared with the Telegram home's banner so both look the same.
 */
@Composable
internal fun PlayingCard(label: String, pip: String, image: String?, index: Int, reduced: Boolean, tag: String, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    val shape = yuRound(18)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Dealt in once: each card slides up from a slight turn, a beat after the one before (no motion when reduced).
    val deal = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (deal.value < 1f) { delay(60L * index); deal.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow)) }
    }
    val lift = remember { Animatable(0f) }
    LaunchedEffect(pressed) { lift.animateTo(if (pressed) 1f else 0f, if (reduced) tween(0) else tween(140)) }
    val tilt = if (index % 2 == 0) -2.2f else 2.2f
    Box(
        Modifier.width(132.dp).height(184.dp)
            .graphicsLayer {
                val d = deal.value
                alpha = d.coerceIn(0f, 1f)
                translationY = (1f - d) * 46.dp.toPx() - lift.value * 6.dp.toPx()
                rotationZ = tilt * d * (1f - lift.value) + (1f - d) * tilt * 4f
                val k = 1f + lift.value * 0.03f; scaleX = k; scaleY = k
            }
            .clip(shape).background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.55f), p.surfaceContainerHigh)), shape)
            .border(1.dp, p.accent.copy(alpha = 0.32f), shape)
            .clickable(source, indication = androidx.compose.foundation.LocalIndication.current, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag(tag),
    ) {
        Crossfade(image, animationSpec = tween(if (reduced) 0 else 700), label = "deck_face") { url ->
            if (url != null) PosterImage(url, emptyMap(), Modifier.fillMaxSize().testTag("yumix_deck_img"))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))))
        // Card corners: the card's mark top-left and, turned over, bottom-right, like a playing card's pips.
        Pip(pip, Modifier.align(Alignment.TopStart).padding(8.dp))
        Pip(pip, Modifier.align(Alignment.BottomEnd).padding(8.dp).graphicsLayer { rotationZ = 180f })
        Text(
            label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp, modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 34.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun Pip(text: String, modifier: Modifier) {
    val p = LocalMtPalette.current
    Box(modifier.size(22.dp).clip(CircleShape).background(p.accent.copy(alpha = 0.92f)), contentAlignment = Alignment.Center) {
        Text(text, color = p.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
