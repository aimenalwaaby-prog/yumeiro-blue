/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * R28 item 22: the logo for a source shown on Home (and wherever a title says where it is from).
 * Order: the extension's own icon from its repository → the provider site's icon (`/favicon.ico` of its
 * address; for built-in providers and extensions without an icon) → the first letter on a tinted tile.
 * Lookups run off the main thread (a provider's `mainUrl` can run extension code) and are cached per
 * extension generation, so a scrolling Home never asks twice.
 */
object ExtensionLogos {
    private data class Key(val api: String, val generation: Int)
    private val cache = ConcurrentHashMap<Key, String>()
    private const val NONE = ""

    /** Pure: the logo address for an extension icon and/or a provider address (null: letter only). */
    fun pick(iconUrl: String?, mainUrl: String?): String? {
        iconUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { return it.replace("%size%", "64") }
        val site = mainUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
        val origin = runCatching { java.net.URI(site) }.getOrNull()?.takeIf { !it.host.isNullOrBlank() } ?: return null
        return "${origin.scheme}://${origin.host}${if (origin.port > 0) ":${origin.port}" else ""}/favicon.ico"
    }

    /** Blocking (call off the main thread). */
    fun urlFor(api: String, generation: Int): String? {
        if (api.isBlank()) return null
        val k = Key(api, generation)
        cache[k]?.let { return it.ifEmpty { null } }
        val provider = runCatching { ExtensionManager.provider(api) }.getOrNull()
        val icon = (provider as? dev.asfakul.yumeiro.sources.ecosystem.EcosystemLogo)?.logoUrl
            ?: provider?.let { p -> runCatching { ExtensionManager.extensionOf(p)?.iconUrl }.getOrNull() }
        val main = provider?.let { p -> runCatching { p.mainUrl }.getOrNull() }
        val url = pick(icon, main)
        if (cache.size > 400) cache.clear()
        cache[k] = url ?: NONE
        return url
    }
}

@Composable
internal fun ExtensionLogo(api: String, size: Dp = 26.dp, modifier: Modifier = Modifier) {
    val p = LocalMtPalette.current
    val generation = ExtensionManager.state.collectAsState().value.generation
    val url by produceState<String?>(null, api, generation) {
        value = withContext(Dispatchers.Default) { ExtensionLogos.urlFor(api, generation) }
    }
    Box(
        modifier.size(size).clip(yuRound((size.value * 0.3f).toInt().coerceAtLeast(3))).background(p.accent.copy(alpha = 0.16f))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        var loaded by remember(url) { mutableStateOf(false) }
        // The letter until a logo has really loaded (a failed or missing image leaves it).
        if (!loaded) Text(api.take(1).uppercase(), color = p.accent, fontSize = (size.value * 0.46f).sp, lineHeight = (size.value * 0.5f).sp, fontWeight = FontWeight.Black)
        if (url != null) dev.asfakul.yumeiro.ui.components.AdaptiveLogo(
            url, null, Modifier.fillMaxSize().padding(size * 0.04f), onSuccess = { loaded = true },
            shape = yuRound((size.value * 0.26f).toInt().coerceAtLeast(3)), inset = size * 0.06f,
            surface = p.accent.copy(alpha = 0.16f).compositeOver(p.surface),
        )
    }
}
