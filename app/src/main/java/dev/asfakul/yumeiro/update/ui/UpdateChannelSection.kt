/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.update.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.backup.Backup
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.theme.DarkOutlineVariant
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceVariant
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.yuRound
import dev.asfakul.yumeiro.update.LegacyBetaMigration
import dev.asfakul.yumeiro.update.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * R28 item 36: the "Beta updates" switch (off by default), "Return to Stable" on a Beta build with the guided
 * reinstall when Android blocks the downgrade, and the move from the old separate Beta app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpdateChannelSection(manager: UpdateManager) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val beta by manager.betaUpdates.collectAsStateWithLifecycle()
    val rollback by manager.rollback.collectAsStateWithLifecycle()

    if (BuildConfig.LEGACY_BETA_BRIDGE) {
        // The last update of the old separate Beta app: point to the one app; no switch here.
        Notice(tag = "legacy_bridge_notice",
            text = tr(R.string.this_is_the_last_version_of, "This is the last version of the separate Yumeiro Beta app. Install Yumeiro, open it and choose \"Bring my data over\". Beta updates continue there.")) {
            OutlinedButton(onClick = { open(context, manager.releasesPageUrl) }, modifier = Modifier.testTag("legacy_bridge_get_app")) {
                Text(tr(R.string.get_yumeiro, "Get Yumeiro"))
            }
        }
        return
    }

    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(0.5.dp).background(DarkOutlineVariant))
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr(R.string.beta_updates, "Beta updates"), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(
                if (beta) tr(R.string.you_get_stable_and_beta_versions, "You get Stable and Beta versions. Turn this off to get only Stable versions again.")
                else tr(R.string.also_get_beta_versions_new_features, "Also get Beta versions: new features earlier, but they may have bugs. Your data stays as it is."),
                style = MaterialTheme.typography.bodySmall, color = TextSecondary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = beta,
            onCheckedChange = { manager.setBetaUpdates(it) },
            colors = dev.asfakul.yumeiro.ui.theme.yumeSwitchColors(),
            modifier = Modifier.testTag("toggle_beta_updates"),
        )
    }

    if (manager.isBetaBuild) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.return_to_stable, "Return to Stable"), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(tr(R.string.youre_on_a_beta_version_stop, "You're on a Beta version. Stop Beta updates and go back to the newest Stable version."),
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = { manager.returnToStable() }, modifier = Modifier.testTag("return_to_stable")) {
                Text(tr(R.string.go_back, "Go back"))
            }
        }
    }

    rollback?.let { rb ->
        var saved by remember { mutableStateOf<String?>(null) }
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
            if (uri != null) scope.launch {
                saved = runCatching { withContext(Dispatchers.IO) { Backup.export(context, uri, includeExtensions = true) }; tr(R.string.backup_saved_now_remove_this_beta, "Backup saved. Now remove this Beta and install the Stable version.") }
                    .getOrElse { tr(R.string.couldnt_save_the_backup, "Couldn't save the backup.") }
            }
        }
        Notice(tag = "rollback_guide",
            text = tr(R.string.the_newest_stable_version_is_older, "The newest Stable version is older than this Beta, and Android can't install an older version over a newer one. To go back now: 1. Save a backup. 2. Download the Stable version. 3. Remove this Beta. 4. Install the Stable version and restore the backup in Settings → Backup. Or keep this Beta: with Beta updates off, the next Stable version replaces it by itself, with all your data.")) {
            Text("Stable ${rb.stable.versionName} · Beta ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            saved?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SpotifyGreen, modifier = Modifier.testTag("rollback_saved")) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { save.launch(Backup.suggestedName()) }, modifier = Modifier.testTag("rollback_backup")) { Text(tr(R.string.save_a_backup, "Save a backup")) }
                OutlinedButton(onClick = { open(context, rb.stable.htmlUrl.ifBlank { manager.releasesPageUrl }) }, modifier = Modifier.testTag("rollback_download")) { Text(tr(R.string.download_stable, "Download Stable")) }
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, modifier = Modifier.testTag("rollback_uninstall")) { Text(tr(R.string.remove_this_beta, "Remove this Beta")) }
                TextButton(onClick = { manager.dismissRollback() }, modifier = Modifier.testTag("rollback_keep")) { Text(tr(R.string.keep_this_beta, "Keep this Beta")) }
            }
        }
    }

    MigrationBlock()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MigrationBlock() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    val stage by androidx.compose.runtime.produceState(LegacyBetaMigration.Stage.NONE, tick) {
        value = withContext(Dispatchers.IO) { LegacyBetaMigration.stage(context) }
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    when (stage) {
        LegacyBetaMigration.Stage.NONE -> Unit
        LegacyBetaMigration.Stage.NEEDS_BRIDGE -> Notice(tag = "migrate_needs_bridge",
            text = tr(R.string.the_old_yumeiro_beta_app_is, "The old Yumeiro Beta app is still installed. Update it to its last version first (open it and check for updates), then come back here to bring its data over.")) {
            TextButton(onClick = { LegacyBetaMigration.decline(context); tick++ }, modifier = Modifier.testTag("migrate_decline")) { Text(tr(R.string.not_now, "Not now")) }
        }
        LegacyBetaMigration.Stage.READY -> Notice(tag = "migrate_card",
            text = tr(R.string.bring_the_old_yumeiro_beta_apps, "The old Yumeiro Beta app is still installed. Bring its profiles, watch history, library, settings and sources over to this app; it replaces what is here now. Keys and sign-ins stay behind for your safety, so sign in again afterwards.")) {
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = dev.asfakul.yumeiro.ui.theme.DangerTone) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, onClick = {
                    busy = true; error = null
                    scope.launch {
                        runCatching { LegacyBetaMigration.migrate(context) }
                            .onSuccess { Backup.restartApp(context) }
                            .onFailure { error = tr(R.string.couldnt_bring_the_data_over_try, "Couldn't bring the data over. Try again."); busy = false }
                    }
                }, modifier = Modifier.testTag("migrate_btn")) {
                    Text(if (busy) tr(R.string.moving_your_data, "Moving your data…") else tr(R.string.bring_my_data_over, "Bring my data over"))
                }
                TextButton(enabled = !busy, onClick = { LegacyBetaMigration.decline(context); tick++ }, modifier = Modifier.testTag("migrate_decline")) { Text(tr(R.string.not_now, "Not now")) }
            }
        }
        LegacyBetaMigration.Stage.DONE_REMOVE_OLD -> Notice(tag = "migrate_done",
            text = tr(R.string.your_data_is_here_you_can, "Your data is here. You can remove the old Yumeiro Beta app now. Files downloaded inside it are removed with it.")) {
            OutlinedButton(onClick = { runCatching { context.startActivity(LegacyBetaMigration.uninstallIntent()) } }, modifier = Modifier.testTag("migrate_remove_old")) {
                Text(tr(R.string.remove_the_old_beta_app, "Remove the old Beta app"))
            }
        }
    }
}

@Composable
private fun Notice(tag: String, text: String, actions: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(yuRound(10)).background(DarkSurfaceVariant).padding(12.dp).testTag(tag),
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontWeight = FontWeight.Normal)
        Spacer(Modifier.height(8.dp))
        actions()
    }
}

private fun open(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
