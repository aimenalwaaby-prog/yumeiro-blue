/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.stream

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * B9 (issue #74 item 9, owner: "MAKE BROWSER IMPROVEMENT (MAKE IT LIKE CHROME)"). Chrome on Android has, and
 * Yumeiro's browser lacked: an address bar you can tap to type a link or a search, Find in page, Desktop site,
 * Share and Copy link in the menu, and pull down at the top of a page to reload. These are the pieces; the page
 * window (PageStreamFinderDialog) wires them to its WebView.
 */
internal object BrowserTools {
    /** "3/12" like Chrome's find bar; "0/0" when nothing matches. */
    fun findLabel(active: Int, count: Int): String = if (count <= 0) "0/0" else "${(active + 1).coerceIn(1, count)}/$count"

    /** The user agent for [desktop]: the desktop Chrome string, or null for the WebView's own (mobile) one. */
    fun userAgentFor(desktop: Boolean): String? = if (desktop) DESKTOP_UA else null

    fun isDesktop(ua: String?): Boolean = ua == DESKTOP_UA

    /** Text shown in the address field when it opens: the search words for a search page, else the address. */
    fun editText(url: String): String {
        if (!url.startsWith(dev.asfakul.yumeiro.ui.screens.sites.SiteGo.SEARCH)) return url
        val q = url.removePrefix(dev.asfakul.yumeiro.ui.screens.sites.SiteGo.SEARCH).substringBefore('&')
        return runCatching { java.net.URLDecoder.decode(q, "UTF-8") }.getOrDefault(url)
    }

    /** What the address field opens: a site for an address, a search for anything else, null when empty. */
    fun target(typed: String): String? = dev.asfakul.yumeiro.ui.screens.sites.SiteGo.target(typed)?.first

    /** Script: 1 when the touch at (x, y) CSS px is inside an element scrolled down (so a pull scrolls it, not reloads). */
    fun innerScrolledJs(x: Float, y: Float): String =
        "(function(){var e=document.elementFromPoint($x,$y);while(e&&e!==document.body&&e!==document.documentElement){" +
            "if(e.scrollTop>0)return 1;e=e.parentElement}return 0})()"

    /** How far (px) the finger must pull before a release reloads. */
    fun pullThreshold(density: Float): Float = 96f * density

    /**
     * Pull to refresh on a WebView, like Chrome: a pull that starts with the page at its top (and not inside a box
     * that is scrolled down) reports its progress 0..1 to [onPull]; letting go past the threshold calls [onReload].
     * The page still gets every touch (nothing is consumed), so taps, long presses and scrolling are unchanged.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachPull(web: WebView, enabled: () -> Boolean, onPull: (Float) -> Unit, onReload: () -> Unit) {
        val density = web.resources.displayMetrics.density
        val threshold = pullThreshold(density)
        var startY = 0f
        var startX = 0f
        var armed = false
        var blocked = false
        var pull = 0f
        web.setOnTouchListener { v, e ->
            val w = v as WebView
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = e.y; startX = e.x; pull = 0f; blocked = false
                    armed = enabled() && !w.canScrollVertically(-1)
                    if (armed) w.evaluateJavascript(innerScrolledJs(e.x / density, e.y / density)) { r -> if (r?.trim() == "1") blocked = true }
                }
                MotionEvent.ACTION_POINTER_DOWN -> { armed = false; if (pull > 0f) { pull = 0f; onPull(0f) } }
                MotionEvent.ACTION_MOVE -> if (armed) {
                    val dy = e.y - startY
                    val dx = kotlin.math.abs(e.x - startX)
                    if (blocked || w.canScrollVertically(-1) || dx > kotlin.math.abs(dy) * 1.2f && dx > 24f * density) {
                        armed = false; if (pull > 0f) { pull = 0f; onPull(0f) }
                    } else {
                        pull = dy.coerceAtLeast(0f)
                        onPull((pull / threshold).coerceIn(0f, 1.25f))
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val go = armed && !blocked && pull >= threshold
                    armed = false
                    if (pull > 0f) onPull(0f)
                    pull = 0f
                    if (go) onReload()
                }
                MotionEvent.ACTION_CANCEL -> { armed = false; if (pull > 0f) onPull(0f); pull = 0f }
            }
            false
        }
    }
}

/** B9: the round reload sign that follows the finger down during a pull (Chrome's pull to refresh). */
@Composable
internal fun BrowserPullSign(pull: Float, accent: Color, modifier: Modifier = Modifier) {
    if (pull <= 0f) return
    val ready = pull >= 1f
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.graphicsLayer { translationY = (pull.coerceAtMost(1.25f) * 72.dp.toPx()) - 20.dp.toPx(); alpha = pull.coerceIn(0.2f, 1f) }
                .size(40.dp).clip(CircleShape).background(dev.asfakul.yumeiro.ui.theme.DarkSurface)
                .testTag("browser_pull").semantics { stateDescription = if (ready) "Release" else "Pull" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Refresh, stringResource(R.string.reload), tint = if (ready) accent else TextPrimary, modifier = Modifier.size(22.dp).rotate(pull * 300f))
        }
    }
}

/** B9: the address bar while typing: the address selected (type to replace it), Go opens a site or a search. */
@Composable
internal fun BrowserAddressField(url: String, onGo: (String) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val start = remember(url) { BrowserTools.editText(url) }
    var value by remember(url) { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun go() { BrowserTools.target(value.text)?.let(onGo) }
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onCancel, modifier = Modifier.testTag("browser_address_cancel")) { Icon(Icons.Default.Close, stringResource(R.string.close), tint = TextPrimary) }
        Row(
            Modifier.weight(1f).clip(yuRound(20)).background(TextPrimary.copy(alpha = 0.08f)).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Language, null, tint = TextTertiary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = value, onValueChange = { value = it.copy(text = it.text.take(2000)) }, singleLine = true,
                textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp), cursorBrush = SolidColor(TextPrimary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { go() }, onDone = { go() }),
                modifier = Modifier.weight(1f).focusRequester(focus).testTag("browser_address_field"),
            )
            if (value.text.isNotEmpty()) IconButton(onClick = { value = TextFieldValue("") }, modifier = Modifier.size(28.dp).testTag("browser_address_clear")) {
                Icon(Icons.Default.Close, stringResource(R.string.clear), tint = TextTertiary, modifier = Modifier.size(16.dp))
            }
        }
        IconButton(onClick = { go() }, enabled = value.text.isNotBlank(), modifier = Modifier.testTag("browser_address_go")) { Icon(Icons.Default.Search, stringResource(R.string.address_or_search), tint = TextPrimary) }
    }
}

/** B9: Chrome's find bar: the words, "3/12", previous / next match, close. */
@Composable
internal fun BrowserFindBar(
    query: String, onQuery: (String) -> Unit, active: Int, count: Int,
    onPrev: () -> Unit, onNext: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp).testTag("browser_find_bar"), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).padding(start = 8.dp).clip(yuRound(20)).background(TextPrimary.copy(alpha = 0.08f)).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = query, onValueChange = { onQuery(it.take(200)) }, singleLine = true,
                textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp), cursorBrush = SolidColor(TextPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onNext() }),
                decorationBox = { inner -> Box { if (query.isEmpty()) Text(stringResource(R.string.find_in_page), color = TextTertiary, fontSize = 15.sp); inner() } },
                modifier = Modifier.weight(1f).focusRequester(focus).testTag("browser_find_field"),
            )
            if (query.isNotEmpty()) Text(BrowserTools.findLabel(active, count), color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp).testTag("browser_find_count"))
        }
        IconButton(onClick = onPrev, enabled = count > 0, modifier = Modifier.testTag("browser_find_prev")) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.previous), tint = if (count > 0) TextPrimary else TextTertiary) }
        IconButton(onClick = onNext, enabled = count > 0, modifier = Modifier.testTag("browser_find_next")) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.next), tint = if (count > 0) TextPrimary else TextTertiary) }
        IconButton(onClick = onClose, modifier = Modifier.testTag("browser_find_close")) { Icon(Icons.Default.Close, stringResource(R.string.close), tint = TextPrimary) }
    }
}
