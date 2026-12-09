/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.asfakul.yumeiro.ui.screens.online

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * R28 item 3: an extension that isn't installed found the episode (MarketProbe) and its video is already playing.
 * A small dialog names it, shows its logo, repository and the same safety check an install runs, and offers Install.
 * The video keeps playing behind it. Focus starts on Install (TV remotes land there); Back is "Not now".
 */
@Composable
fun ExtensionSuggestHost() {
    val state by OnlineSession.state.collectAsState()
    val s = state?.suggest ?: return
    val context = LocalContext.current
    var busy by remember(s.remote.key) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    // r31 §2: the one Yumeiro sheet; it can't be swiped away while the install runs.
    dev.asfakul.yumeiro.ui.components.YuSheet(
        onDismissRequest = { if (!busy) OnlineSession.dismissSuggested() },
        sheetState = dev.asfakul.yumeiro.ui.components.rememberLockedSheetState(busy),
        dismissOnClickOutside = !busy,
    ) {
        Box(Modifier.fillMaxWidth().testTag("ext_suggest")) {
            Column(Modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ExtensionIcon(s.remote.iconUrl, size = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.remote.name, color = dev.asfakul.yumeiro.ui.theme.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("ext_suggest_name"))
                        Text(s.remote.repoName, color = dev.asfakul.yumeiro.ui.theme.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.ext_suggest_body, s.remote.name), color = dev.asfakul.yumeiro.ui.theme.TextPrimary.copy(alpha = 0.9f), fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("ext_suggest_safety")) {
                    Icon(Icons.Default.Shield, null, tint = levelColor(s.level), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${levelLabel(s.level)} · ${s.summary}", color = levelColor(s.level), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = { OnlineSession.dismissSuggested() }, enabled = !busy, modifier = Modifier.testTag("ext_suggest_later")) {
                        Text(stringResource(R.string.ext_suggest_later), color = dev.asfakul.yumeiro.ui.theme.TextSecondary)
                    }
                    Button(
                        onClick = {
                            busy = true
                            OnlineSession.installSuggested(context) { r ->
                                busy = false
                                val msg = r.fold({ dev.asfakul.yumeiro.l10n.tr(R.string.ext_suggest_installed, "%1\$s installed", it.name) }, { it.message ?: dev.asfakul.yumeiro.l10n.tr(R.string.ext_suggest_failed, "Could not install the extension") })
                                // K1: the themed app message, not the system toast.
                                if (r.isSuccess) dev.asfakul.yumeiro.ui.components.AppMessages.success(context, msg) else dev.asfakul.yumeiro.ui.components.AppMessages.error(context, msg)
                            }
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                        modifier = Modifier.focusRequester(focus).testTag("ext_suggest_install"),
                    ) { Text(if (busy) stringResource(R.string.ext_suggest_installing) else stringResource(R.string.ext_suggest_install)) }
                }
            }
        }
    }
    LaunchedEffect(s.remote.key) { runCatching { focus.requestFocus() } }
}
