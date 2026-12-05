/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import dev.asfakul.yumeiro.notify.FcmPush
import dev.asfakul.yumeiro.notify.Inbox
import dev.asfakul.yumeiro.notify.NotifySettings
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r34 item 23: a pushed notice, from receive to tap, with the app open and with the app in the background.
 * The message goes in through the messaging service's own entry (FcmPush.handle; the CI emulators have no
 * Firebase project). The tap is a real tap on the notification in the system shade (SystemUI sends the intent).
 * Open + link "downloads" must land on Downloads; background + no link must land on the Inbox with the
 * item read. Real FCM delivery to a real phone: MANUAL_TESTS. Log tag YuR34Push; R34PUSH_RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR34NotifyTapDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = ins.targetContext.applicationContext
    private val device get() = UiDevice.getInstance(ins)
    private fun log(s: String) = Log.i("YuR34Push", s)

    @Before fun setUp() {
        if (Build.VERSION.SDK_INT >= 33) ins.uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        NotifySettings.init(ctx)
        NotifySettings.set(ctx, NotifySettings.Key.NEWS, true)
        ctx.getSharedPreferences("notify_pacer", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    private fun push(id: String, title: String, link: String?) {
        val data = buildMap {
            put("y", "1"); put("kind", "announcement"); put("id", id); put("title", title); put("body", "Yumeiro test notice")
            put("sent", (System.currentTimeMillis() / 1000).toString())
            if (link != null) put("link", link)
        }
        FcmPush.handle(ctx, data, null, null, System.currentTimeMillis())
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val want = ("fcm-$id").hashCode()
        val until = System.currentTimeMillis() + 10_000
        while (nm.activeNotifications.none { it.id == want } && System.currentTimeMillis() < until) Thread.sleep(200)
        assertTrue("notice $id never reached the shade", nm.activeNotifications.any { it.id == want })
    }

    /** Opens the shade and taps the notice with [title], as a person does. */
    private fun tapInShade(title: String) {
        device.openNotification()
        val n = device.wait(Until.findObject(By.text(title)), 10_000)
        assertTrue("notice \"$title\" not visible in the shade", n != null)
        n!!.click()
        device.waitForIdle()
    }

    private fun waitFor(tag: String, ms: Long = 10_000): Boolean =
        runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)

    @Test fun tapOpensTheRightPageInForegroundAndBackground() {
        assumeFalse("TV has no notification shade", Edition.isTv)
        FirstRun.toTabs(rule)
        val stamp = System.currentTimeMillis().toString(36)

        // A: app open, notice links to Downloads.
        val titleA = "R34 open $stamp"
        push("r34a$stamp", titleA, "downloads")
        tapInShade(titleA)
        val a = waitFor("downloads_screen")
        log("R34PUSH case=foreground link=downloads landed=$a"); FirstRun.shot("r34push_a")
        assertTrue("tapping the notice with the app open did not open Downloads", a)
        androidx.test.espresso.Espresso.pressBackUnconditionally(); rule.waitForIdle()

        // B: app in the background (Home), notice without a link → Inbox, item read.
        device.pressHome(); Thread.sleep(1_500)
        val titleB = "R34 background $stamp"
        val idB = "r34b$stamp"
        push(idB, titleB, null)
        tapInShade(titleB)
        val b = waitFor("inbox_screen", 15_000)
        val read = Inbox.items.value.firstOrNull { it.id == "fcm-$idB" }?.read
        log("R34PUSH case=background link=none landed=$b read=$read"); FirstRun.shot("r34push_b")
        assertTrue("tapping the notice from the background did not open the Inbox", b)
        assertTrue("the tapped notice was not marked read ($read)", read == true)
        log("R34PUSH_RESULT PASS")
    }
}
