/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.update.GitHubReleaseClient
import dev.asfakul.yumeiro.update.LegacyBetaMigration
import dev.asfakul.yumeiro.update.UpdateConfig
import dev.asfakul.yumeiro.update.UpdateManager
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * R28 item 36 (one app, Beta as an update channel), on the real app and the real GitHub releases:
 * a) Settings → App updates has "Beta updates", off on a fresh install; the real Stable check offers a `v…` release
 *    with a file for this app (never the old Beta app's `Yumeiro-Beta-…` files);
 * b) tapping the switch turns Beta updates on (saved, the endpoint becomes the release list) and the pick over the real
 *    list never takes a file of the old separate Beta app; tapping again turns it off and only Stable is asked for;
 * c) the old separate Beta app (bridge build installed next to it by scripts/device-check.sh, with a probe file) is
 *    found, the card offers the move, the shell (another uid) is refused by its export provider, and the move brings
 *    the probe file into this app, turns Beta updates on and then offers to remove the old app.
 * Log tag YuUpdChannel.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class GroupR28UpdateChannelDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuUpdChannel", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { runCatching(cond).getOrDefault(false) }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("gr28upd_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun switchOn(tag: String): Boolean? = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.ToggleableState)?.let { it == ToggleableState.On }
    private fun shell(cmd: String): String = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        .let { pfd -> android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().decodeToString() } }

    private fun openUpdates() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_layer_home") }
        FirstRun.scrollTo(rule, "settings_cat_updates")
        FirstRun.tapVisible(rule, "settings_cat_updates")
        wait("App updates page") { has("settings_page_updates") }
        FirstRun.scrollTo(rule, "toggle_beta_updates")
        wait("Beta updates switch") { has("toggle_beta_updates") }
    }

    /** The real release list from the public API (the app's own token, if any, is not needed to read it). */
    private fun realList(): String {
        val c = URL("https://api.github.com/repos/${UpdateConfig.owner}/${UpdateConfig.repo}/releases?per_page=40").openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json"); c.connectTimeout = 20_000; c.readTimeout = 20_000
        return try { assumeTrue("GitHub answered ${c.responseCode}", c.responseCode == 200); c.inputStream.readBytes().decodeToString() } finally { c.disconnect() }
    }

    @Test fun a_betaUpdatesStartOffAndOnlyStableIsOffered() {
        val prefs = ctx.getSharedPreferences("mt_updater", Context.MODE_PRIVATE)
        log("fresh prefs has beta_updates=${prefs.contains("beta_updates")}")
        assertFalse("Beta updates on before anyone turned it on", prefs.getBoolean("beta_updates", false))
        openUpdates()
        FirstRun.shot("gr28upd_a_off")
        assertEquals("switch shows off", false, switchOn("toggle_beta_updates"))
        assertFalse(UpdateConfig.isBeta)
        val stable = runCatching { runBlocking { GitHubReleaseClient().fetchLatestRelease() } }
        log("stable check: ${stable.getOrNull()?.tagName} ${stable.getOrNull()?.asset?.name} err=${stable.exceptionOrNull()?.message}")
        assumeTrue("real Stable check reachable: ${stable.exceptionOrNull()?.message}", stable.isSuccess)
        val r = stable.getOrThrow()
        assertTrue("Stable check gave ${r.tagName}", r.tagName.startsWith("v") && !r.tagName.startsWith("beta-"))
        assertFalse("old Beta app file offered: ${r.asset.name}", r.asset.name.lowercase().removePrefix("release-").startsWith("yumeiro-beta-"))
        log("GR28_UPD_RESULT_a PASS ${r.tagName} ${r.asset.name}")
    }

    @Test fun b_theSwitchTurnsBetaOnAndOffAgain() {
        openUpdates()
        FirstRun.tapVisible(rule, "toggle_beta_updates")
        wait("switch on") { switchOn("toggle_beta_updates") == true }
        FirstRun.shot("gr28upd_b_on")
        assertTrue("saved", ctx.getSharedPreferences("mt_updater", Context.MODE_PRIVATE).getBoolean("beta_updates", false))
        assertTrue(UpdateConfig.isBeta)
        assertTrue(UpdateConfig.latestReleaseApi, UpdateConfig.latestReleaseApi.contains("/releases?per_page="))
        // The real list holds the old separate Beta app's pre-releases (Yumeiro-Beta-… files): never offered here.
        val list = realList()
        val tags = JSONArray(list).let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("tag_name") } }
        log("real list ${tags.take(8)}")
        val picked = org.json.JSONObject(GitHubReleaseClient.pickRelease(list, includeBeta = true, tv = Edition.isTv))
        val info = GitHubReleaseClient.parseRelease(picked.toString(), dev.asfakul.yumeiro.update.UpdateSource.PUBLIC, tv = Edition.isTv)
        log("beta pick ${info.tagName} ${info.asset.name} code=${info.versionCode}")
        assertFalse("old Beta app file offered: ${info.asset.name}", info.asset.name.lowercase().removePrefix("release-").startsWith("yumeiro-beta-"))
        // Off again: only Stable.
        FirstRun.tapVisible(rule, "toggle_beta_updates")
        wait("switch off") { switchOn("toggle_beta_updates") == false }
        assertFalse(ctx.getSharedPreferences("mt_updater", Context.MODE_PRIVATE).getBoolean("beta_updates", true))
        assertTrue(UpdateConfig.latestReleaseApi, UpdateConfig.latestReleaseApi.endsWith("/releases/latest"))
        FirstRun.shot("gr28upd_b_off")
        log("GR28_UPD_RESULT_b PASS")
    }

    @Test fun c_theOldBetaAppsDataMovesIntoTheOneApp() {
        val installed = LegacyBetaMigration.isLegacyInstalled(ctx)
        log("legacy ${LegacyBetaMigration.legacyPackage} installed=$installed")
        assumeTrue("the bridge build is installed by scripts/device-check.sh for this class", installed)
        assertEquals(LegacyBetaMigration.Stage.READY, LegacyBetaMigration.stage(ctx))
        openUpdates()
        FirstRun.scrollTo(rule, "migrate_card")
        wait("move card") { has("migrate_card") && has("migrate_btn") }
        FirstRun.shot("gr28upd_c_card")
        // Another uid (the shell) is refused by the old app's export provider.
        val other = shell("content read --uri ${LegacyBetaMigration.exportUri}")
        log("shell read: ${other.take(200).replace('\n', ' ')}")
        assertTrue("shell could read the export: ${other.take(120)}", other.contains("SecurityException") || other.contains("Not a Yumeiro") || other.isBlank())
        UpdateManager.get(ctx).setBetaUpdates(false, check = false)
        val n = runBlocking { LegacyBetaMigration.migrate(ctx) }
        log("staged $n entries")
        val staged = File(dev.asfakul.yumeiro.backup.PendingRestore.dir(ctx), "files/yu_migration_probe.json")
        assertTrue("probe staged", staged.isFile && staged.readText().trim() == "283601")
        assertTrue("applied", dev.asfakul.yumeiro.backup.PendingRestore.applyIfAny(ctx))
        val here = File(ctx.filesDir, "yu_migration_probe.json")
        assertEquals("283601", here.readText().trim())
        assertTrue("Beta updates on after the move", ctx.getSharedPreferences("mt_updater", Context.MODE_PRIVATE).getBoolean("beta_updates", false))
        assertEquals(LegacyBetaMigration.Stage.DONE_REMOVE_OLD, LegacyBetaMigration.stage(ctx))
        log("GR28_UPD_RESULT_c PASS entries=$n")
    }
}
