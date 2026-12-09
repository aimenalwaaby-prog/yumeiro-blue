/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.addons.AdFilterLists
import dev.asfakul.yumeiro.addons.BlocklistDiscovery
import dev.asfakul.yumeiro.online.web.BrowserFilters
import dev.asfakul.yumeiro.online.web.WebSafety
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.components.sheetDragHandle
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * r37 item 30: Website settings → Ad blocking and WebView safety, plus the pop-up prompt the browser shows.
 * Same sheet / dialog / toast style as the rest of the app (YuSheet, TsukiDialog, AppMessages).
 */

@Composable
internal fun PopupAskDialog(host: String, onOnce: () -> Unit, onAlways: () -> Unit, onBlock: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalMtPalette.current
    TsukiDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("popup_ask"),
        title = { Text(stringResource(R.string.ws_popup_title, host), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ws_popup_body), color = p.textSecondary, fontSize = 14.sp)
                Spacer(Modifier.size(4.dp))
                FilledTonalButton(onClick = onOnce, modifier = Modifier.fillMaxWidth().testTag("popup_ask_once")) { Text(stringResource(R.string.ws_popup_once)) }
                FilledTonalButton(onClick = onAlways, modifier = Modifier.fillMaxWidth().testTag("popup_ask_always")) { Text(stringResource(R.string.ws_popup_add_allow)) }
                FilledTonalButton(onClick = onBlock, modifier = Modifier.fillMaxWidth().testTag("popup_ask_block")) { Text(stringResource(R.string.ws_popup_add_block)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("popup_ask_cancel")) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SectionHead(text: String, line: String? = null) {
    val p = LocalMtPalette.current
    Text(text, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
    if (line != null) Text(line, color = p.textTertiary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(bottom = 4.dp))
}

/** A removable row of a rule list. */
@Composable
private fun RuleRow(text: String, detail: String?, tag: String, onRemove: () -> Unit) {
    val p = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 4.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text, color = p.textPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, color = p.textTertiary, fontSize = 12.sp)
        }
        IconButton(onClick = onRemove, modifier = Modifier.testTag(tag + "_remove")) {
            Icon(Icons.Default.Close, stringResource(R.string.remove), tint = p.textTertiary)
        }
    }
}

/** A text field with an Add button; [onAdd] returns false when the entry isn't valid. */
@Composable
private fun AddField(hint: String, tag: String, onAdd: (String) -> Boolean) {
    var text by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            text, { text = it.take(300); bad = false }, singleLine = true, label = { Text(hint) },
            isError = bad, supportingText = if (bad) { { Text(stringResource(R.string.ws_not_valid)) } } else null,
            modifier = Modifier.weight(1f).testTag(tag + "_field"),
        )
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = { if (onAdd(text)) text = "" else bad = true }, enabled = text.isNotBlank(), modifier = Modifier.testTag(tag + "_add")) {
            Text(stringResource(R.string.add))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdBlockingSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    val auto by WebSafety.autoUpdateLists.collectAsState()
    val version by WebSafety.version.collectAsState()
    var listsVersion by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    var discover by remember { mutableStateOf(false) }
    var counts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    LaunchedEffect(listsVersion) {
        withContext(Dispatchers.IO) {
            counts = AdFilterLists.allLists(context).associate { it.id to AdFilterLists.ruleCount(context, it.id) }
            count = AdFilterLists.ruleCount(context)
        }
    }
    val lists = remember(listsVersion) { AdFilterLists.allLists(context) }
    fun toggle(id: String, on: Boolean) {
        AdFilterLists.setEnabled(context, id, on); listsVersion++
        if (on) scope.launch { AdFilterLists.refresh(context, id); listsVersion++ }
    }
    if (discover) DiscoverListsDialog(onDismiss = { discover = false }, onAdded = { listsVersion++ })
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.surfaceContainerHigh, dragHandle = sheetDragHandle(), modifier = Modifier.testTag("adblock_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(stringResource(R.string.ws_adblock_link), style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = p.textPrimary)
            Text(
                if (count < 0) "…" else stringResource(R.string.ws_rules_active, java.text.NumberFormat.getIntegerInstance().format(count + WebSafety.manualList().size)),
                color = p.accentBright, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp).testTag("adblock_rule_count"),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = {
                    busy = true
                    scope.launch {
                        val (ok, bad) = AdFilterLists.refreshAll(context)
                        busy = false; listsVersion++
                        if (bad.isEmpty()) AppMessages.success(context, tr(R.string.ws_updated, "%1\$d lists updated", ok))
                        else AppMessages.error(context, tr(R.string.ws_update_failed, "Couldn't update: %1\$s", bad.joinToString(", ")))
                    }
                }, enabled = !busy, modifier = Modifier.testTag("adblock_update_now")) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.ws_update_now))
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { discover = true }, modifier = Modifier.testTag("adblock_discover")) {
                    Icon(Icons.Default.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.ws_discover))
                }
            }
            SettingSwitch(stringResource(R.string.ws_auto_update), stringResource(R.string.ws_auto_update_line), auto, "adblock_auto_update") { WebSafety.setAutoUpdate(context, it) }

            @Composable
            fun listRows(rows: List<AdFilterLists.FilterList>) = rows.forEach { l ->
                val on = AdFilterLists.enabled(context, l.id)
                val at = AdFilterLists.lastFetched(context, l.id)
                val n = counts[l.id] ?: 0
                val line = if (at > 0) stringResource(R.string.ws_list_rules, java.text.NumberFormat.getIntegerInstance().format(n), java.text.DateFormat.getDateInstance().format(java.util.Date(at)))
                    else stringResource(R.string.ws_not_downloaded)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { SettingSwitch(l.name, if (l.licence.isNotEmpty()) "$line · ${l.licence}" else line, on, "adblock_list_${l.id}") { toggle(l.id, it) } }
                    if (l.custom) IconButton(onClick = { AdFilterLists.removeCustom(context, l.id); listsVersion++ }, modifier = Modifier.testTag("adblock_list_${l.id}_remove")) {
                        Icon(Icons.Default.Close, stringResource(R.string.remove), tint = p.textTertiary)
                    }
                }
            }
            SectionHead(stringResource(R.string.ws_lists))
            listRows(lists.filter { !it.custom && it.language == null })
            SectionHead(stringResource(R.string.ws_lists_language))
            listRows(lists.filter { !it.custom && it.language != null })
            SectionHead(stringResource(R.string.ws_lists_yours))
            listRows(lists.filter { it.custom })
            AddField(stringResource(R.string.ws_add_list_hint), "adblock_custom") { url ->
                if (AdFilterLists.listUrl(url) == null) return@AddField false
                scope.launch {
                    AdFilterLists.addCustom(context, url).onSuccess { n -> AppMessages.success(context, tr(R.string.ws_list_added, "List added: %1\$d rules", n)) }
                        .onFailure { e -> AppMessages.error(context, tr(R.string.ws_list_add_failed, "Couldn't add the list: %1\$s", e.message.orEmpty())) }
                    listsVersion++
                }
                true
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = p.textPrimary.copy(alpha = 0.08f))
            SectionHead(stringResource(R.string.ws_manual), stringResource(R.string.ws_manual_line))
            val manual = remember(version) { WebSafety.manualList() }
            if (manual.isEmpty()) Text(stringResource(R.string.ws_nothing_yet), color = p.textTertiary, fontSize = 13.sp)
            manual.forEach { h -> RuleRow(h, null, "adblock_manual_row") { WebSafety.removeManual(context, h) } }
            AddField(stringResource(R.string.ws_manual_hint), "adblock_manual") { WebSafety.addManual(context, it) != null }

            SectionHead(stringResource(R.string.ws_white), stringResource(R.string.ws_white_line))
            val white = remember(version) { WebSafety.whitelist() }
            if (white.isEmpty()) Text(stringResource(R.string.ws_nothing_yet), color = p.textTertiary, fontSize = 13.sp)
            white.forEach { h -> RuleRow(h, null, "adblock_white_row") { WebSafety.removeWhite(context, h) } }
            AddField(stringResource(R.string.ws_white_hint), "adblock_white") { WebSafety.addWhite(context, it) != null }
        }
    }
}

/** "Discover lists": the most-starred blocklist repos on GitHub; open one, pick a list file, it is added. */
@Composable
private fun DiscoverListsDialog(onDismiss: () -> Unit, onAdded: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    var repos by remember { mutableStateOf<List<BlocklistDiscovery.Repo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var repo by remember { mutableStateOf<BlocklistDiscovery.Repo?>(null) }
    var path by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<BlocklistDiscovery.Entry>?>(null) }
    LaunchedEffect(Unit) { BlocklistDiscovery.search(context).onSuccess { repos = it }.onFailure { error = it.message } }
    LaunchedEffect(repo, path) {
        val r = repo ?: return@LaunchedEffect
        entries = null; error = null
        BlocklistDiscovery.files(context, r.fullName, path).onSuccess { entries = it }.onFailure { error = it.message }
    }
    TsukiDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("adblock_discover_dialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (repo != null) IconButton(onClick = { if (path.isEmpty()) repo = null else path = path.substringBeforeLast('/', "") }, modifier = Modifier.testTag("adblock_discover_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                }
                Text(repo?.fullName ?: stringResource(R.string.ws_discover), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column {
                if (repo == null) Text(stringResource(R.string.ws_discover_line), color = p.textTertiary, fontSize = 12.sp)
                error?.let { Text(it, color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp)) }
                val r = repo
                if (r == null) {
                    val list = repos
                    if (list == null && error == null) CircularProgressIndicator(Modifier.padding(16.dp))
                    else LazyColumn(Modifier.heightIn(max = 440.dp)) {
                        items(list.orEmpty(), key = { it.fullName }) { x ->
                            Column(Modifier.fillMaxWidth().clip(yuRound(12)).clickable { path = ""; repo = x }.padding(horizontal = 6.dp, vertical = 8.dp).testTag("adblock_discover_repo")) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(x.fullName, color = p.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Icon(Icons.Default.Star, null, tint = p.accentBright, modifier = Modifier.size(14.dp))
                                    Text(" ${x.stars}", color = p.textTertiary, fontSize = 12.sp)
                                }
                                if (x.description.isNotEmpty()) Text(x.description, color = p.textTertiary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    val list = entries
                    if (list == null && error == null) CircularProgressIndicator(Modifier.padding(16.dp))
                    else if (list != null && list.isEmpty()) Text(stringResource(R.string.ws_discover_empty), color = p.textTertiary, fontSize = 13.sp)
                    else LazyColumn(Modifier.heightIn(max = 440.dp)) {
                        items(list.orEmpty(), key = { it.path }) { e ->
                            Row(Modifier.fillMaxWidth().clip(yuRound(12)).clickable {
                                if (e.dir) path = e.path
                                else e.rawUrl?.let { url ->
                                    scope.launch {
                                        AdFilterLists.addCustom(context, url, "${r.fullName.substringAfter('/')}/${e.name}", r.licence)
                                            .onSuccess { n -> AppMessages.success(context, tr(R.string.ws_list_added, "List added: %1\$d rules", n)); onAdded() }
                                            .onFailure { x -> AppMessages.error(context, tr(R.string.ws_list_add_failed, "Couldn't add the list: %1\$s", x.message.orEmpty())) }
                                    }
                                }
                            }.padding(horizontal = 6.dp, vertical = 10.dp).testTag("adblock_discover_entry"), verticalAlignment = Alignment.CenterVertically) {
                                if (e.dir) { Icon(Icons.Default.Folder, null, tint = p.textTertiary, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
                                Text(e.name, color = p.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!e.dir) Text(android.text.format.Formatter.formatShortFileSize(context, e.size), color = p.textTertiary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("adblock_discover_done")) { Text(stringResource(R.string.done)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WebSafetySheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val version by WebSafety.version.collectAsState()
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.surfaceContainerHigh, dragHandle = sheetDragHandle(), modifier = Modifier.testTag("websafety_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(stringResource(R.string.ws_safety_link), style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = p.textPrimary)

            SectionHead(stringResource(R.string.ws_redirects), stringResource(R.string.ws_redirects_line))
            val allowed = remember(version) { WebSafety.allowedRedirects() }
            if (allowed.isEmpty()) Text(stringResource(R.string.ws_nothing_yet), color = p.textTertiary, fontSize = 13.sp)
            allowed.forEach { e -> RuleRow(e, null, "websafety_redirect_row") { WebSafety.removeRedirect(context, e) } }
            AddField(stringResource(R.string.ws_redirects_hint), "websafety_redirect") { WebSafety.addRedirect(context, it) != null }

            SectionHead(stringResource(R.string.ws_popups), stringResource(R.string.ws_popups_line))
            val ex = remember(version) { WebSafety.popupExceptions() }
            if (ex.isEmpty()) Text(stringResource(R.string.ws_nothing_yet), color = p.textTertiary, fontSize = 13.sp)
            ex.forEach { (h, rule) ->
                RuleRow(h, stringResource(if (rule == WebSafety.Popup.ALLOW) R.string.ws_popup_allowed else R.string.ws_popup_blocked), "websafety_popup_row") { WebSafety.removePopup(context, h) }
            }
            var allow by remember { mutableStateOf(true) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf(true to R.string.ws_popup_add_allow, false to R.string.ws_popup_add_block).forEach { (v, label) ->
                    Row(Modifier.clip(yuRound(12)).selectable(selected = allow == v, role = Role.RadioButton) { allow = v }.padding(end = 12.dp).testTag("websafety_popup_kind_$v"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = allow == v, onClick = null)
                        Text(stringResource(label), color = p.textPrimary, fontSize = 13.sp)
                    }
                }
            }
            AddField(stringResource(R.string.ws_popup_hint), "websafety_popup") { WebSafety.setPopup(context, it, if (allow) WebSafety.Popup.ALLOW else WebSafety.Popup.BLOCK) != null }
        }
    }
}

/** Website settings → User agent: Automatic, Android default, or a custom one. */
@Composable
internal fun UserAgentDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    var mode by remember { mutableStateOf(WebSafety.agentMode()) }
    var custom by remember { mutableStateOf(WebSafety.customAgent()) }
    TsukiDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("ua_dialog"),
        title = { Text(stringResource(R.string.ws_agent_link)) },
        text = {
            Column {
                listOf(
                    Triple(WebSafety.Agent.AUTO, R.string.ws_agent_auto, R.string.ws_agent_auto_line),
                    Triple(WebSafety.Agent.ANDROID, R.string.ws_agent_android, R.string.ws_agent_android_line),
                    Triple(WebSafety.Agent.CUSTOM, R.string.ws_agent_custom, null),
                ).forEach { (m, title, line) ->
                    Row(Modifier.fillMaxWidth().clip(yuRound(12)).selectable(selected = mode == m, role = Role.RadioButton) { mode = m }.padding(vertical = 6.dp).testTag("ua_mode_${m.name}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == m, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(stringResource(title), color = p.textPrimary, fontSize = 14.sp)
                            if (line != null) Text(stringResource(line), color = p.textTertiary, fontSize = 12.sp)
                        }
                    }
                }
                if (mode == WebSafety.Agent.CUSTOM) OutlinedTextField(custom, { custom = it.take(400) }, label = { Text(stringResource(R.string.ws_agent_link)) }, modifier = Modifier.fillMaxWidth().testTag("ua_custom_field"))
                Text(stringResource(R.string.ws_agent_reload), color = p.textTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { WebSafety.setAgent(context, mode, custom); onDismiss() }, enabled = mode != WebSafety.Agent.CUSTOM || custom.isNotBlank(), modifier = Modifier.testTag("ua_save")) {
                Text(stringResource(R.string.done))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
