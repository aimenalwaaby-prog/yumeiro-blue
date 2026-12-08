/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sources

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import dev.asfakul.yumeiro.ui.theme.yuRound

/** Result of one source check. */
data class Health(val ok: Boolean, val ms: Long, val detail: String)

/**
 * "Which sources work right now?" Loads every installed source's home page (or a search for
 * sources without one) on this phone, and lets the user share the report — handy when filing an
 * issue. The public status page on the website shows the repositories' state from the market check.
 */
@Composable
fun SourceHealthScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { ExtensionManager.start(context) }
    // Keyed on the engine: opened before the extensions finished loading, this used to stay
    // "No sources installed yet" for the whole visit.
    val engine by ExtensionManager.state.collectAsState()
    val apis = remember(engine.generation, engine.ready) { if (engine.ready) ExtensionManager.providers().sortedBy { it.name.lowercase() } else emptyList() }
    val results = remember { mutableStateMapOf<String, Health>() }
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(0) }

    suspend fun check(api: MainAPI): Health {
        val t0 = System.currentTimeMillis()
        return runCatching {
            // Extension code does blocking network calls; never on the main thread.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { withTimeout(25_000) {
                if (api.hasMainPage) {
                    val rows = OnlineRepository.home(api, force = true)
                    val n = rows.sumOf { it.items.size }
                    if (n > 0) Health(true, System.currentTimeMillis() - t0, tr(R.string.titles_on_home, "%1\$s titles on home", n)) else Health(false, System.currentTimeMillis() - t0, dev.asfakul.yumeiro.online.EmptyHome.probe(api, dev.asfakul.yumeiro.network.NetworkClient.get()).message) // B-32
                } else {
                    val r = dev.asfakul.yumeiro.online.ExtensionCall.bounded(25_000) { api.search("the", 1) }?.items.orEmpty()
                    if (r.isNotEmpty()) Health(true, System.currentTimeMillis() - t0, "${r.size} search results") else Health(false, System.currentTimeMillis() - t0, tr(R.string.search_returned_nothing, "Search returned nothing"))
                }
            } }
        }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it
            Health(false, System.currentTimeMillis() - t0, OnlineErrors.friendly(it))
        }
    }

    fun runAll() = scope.launch {
        running = true; done = 0; results.clear()
        val gate = Semaphore(4)
        apis.map { api -> async { gate.withPermit { results[api.name] = check(api); done++ } } }.awaitAll()
        running = false
    }

    fun share() {
        val text = buildString {
            appendLine(tr(R.string.yumeiro_source_status, "Yumeiro source status — ") + java.text.DateFormat.getDateTimeInstance().format(java.util.Date()))
            appendLine()
            appendLine(tr(R.string.source_type_status_time_details, "| Source | Type | Status | Time | Details |"))
            appendLine("|---|---|---|---|---|")
            apis.forEach { a ->
                val h = results[a.name]
                appendLine("| ${a.name} | ${SourceHub.ecosystemOf(a).label} | ${when { h == null -> "not checked"; h.ok -> "working"; else -> "failing" }} | ${h?.ms?.let { "${it} ms" } ?: ""} | ${h?.detail.orEmpty().replace("|", "/")} |")
            }
        }
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share status").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    Column(Modifier.fillMaxSize()) {
        SubPageHeader(title = tr(R.string.source_status, "Source status"), onBack = onBack, subtitle = if (results.isEmpty()) (when (apis.size) { 0 -> if (engine.ready) tr(R.string.no_sources_installed_yet, "No sources installed yet") else tr(R.string.loading_sources, "Loading sources…"); 1 -> "1 source installed"; else -> "${apis.size} sources installed" }) else "${results.count { it.value.ok }} of ${results.size} working") {
            if (results.isNotEmpty()) IconButton(onClick = ::share) { Icon(Icons.Default.Share, stringResource(R.string.share_report), tint = TextSecondary) }
        }
        if (running) LinearProgressIndicator(progress = { if (apis.isEmpty()) 0f else done / apis.size.toFloat() }, color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        LazyColumn(state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("source_health"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("run") {
                Button(onClick = { runAll() }, enabled = !running && apis.isNotEmpty(), shape = yuRound(20), modifier = Modifier.testTag("source_health_run"),
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent)) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(if (results.isEmpty()) tr(R.string.check_all_sources, "Check all sources") else tr(R.string.check_again, "Check again"))
                }
                Text(stringResource(R.string.checks_run_on_your_phone_and), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                val uri = androidx.compose.ui.platform.LocalUriHandler.current
                androidx.compose.material3.TextButton(onClick = { runCatching { uri.openUri("https://yumeiro.click/status") } }, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.see_the_public_status_of_every), color = SpotifyGreen, fontSize = 13.sp)
                }
            }
            if (apis.isEmpty() && engine.ready) item("empty") {
                dev.asfakul.yumeiro.ui.components.StateMessage(
                    icon = Icons.Default.Extension,
                    title = tr(R.string.nothing_to_check_yet, "Nothing to check yet"),
                    message = tr(R.string.install_a_yumix_source_from_videos, "Install a Yumix source from Videos, then come back to see which ones work on your network."),
                    modifier = Modifier.padding(top = 24.dp),
                    testTag = "source_status_empty",
                )
            }
            items(apis, key = { it.name }) { a ->
                val h = results[a.name]
                HubCard(a.name, h?.let { "${it.detail} · ${it.ms} ms" } ?: tr(R.string.not_checked, "Not checked"), badge = SourceHub.ecosystemOf(a).label) {
                    Box(Modifier.size(12.dp).background(when { h == null -> TextTertiary.copy(alpha = 0.4f); h.ok -> dev.asfakul.yumeiro.ui.theme.SuccessTone; else -> dev.asfakul.yumeiro.ui.theme.DangerTone }, CircleShape))
                }
            }
        }
    }
}
