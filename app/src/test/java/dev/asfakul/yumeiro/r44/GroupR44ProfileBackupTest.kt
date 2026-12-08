/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.backup.Backup
import dev.asfakul.yumeiro.backup.PendingRestore
import dev.asfakul.yumeiro.backup.ProfileBackup
import dev.asfakul.yumeiro.profiles.ProfilePrefs
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.theme.AccentTone
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * r44 N3 (owner: "every profile carries their own identity, own settings, even backups"). Old code: a backup
 * from any profile carried every unlocked profile's history and settings, and restoring it wrote them back
 * into those profiles, not the open one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR44ProfileBackupTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() { Profiles.resetForTests(ctx); PendingRestore.discard(ctx) }
    @After fun tearDown() { Profiles.resetForTests(ctx); PendingRestore.discard(ctx) }

    @Test fun pureRules() {
        assertTrue(ProfileBackup.prefHidden("mt_appearance@p7", "3"))
        assertFalse(ProfileBackup.prefHidden("mt_appearance@p3", "3"))
        assertTrue("the main profile's theme is not in profile 3's backup", ProfileBackup.prefHidden("mt_appearance", "3"))
        assertFalse(ProfileBackup.prefHidden("mt_appearance", Profiles.DEFAULT))
        assertTrue("the profile list never travels", ProfileBackup.prefHidden(Profiles.PREFS, Profiles.DEFAULT))
        assertTrue(ProfileBackup.fileHidden("profiles/7/online_history.json", "3"))
        assertTrue(ProfileBackup.fileHidden("online_history.json", "3"))
        assertFalse(ProfileBackup.fileHidden("online_history.json", Profiles.DEFAULT))
        assertTrue(ProfileBackup.fileHidden(ProfileBackup.SCOPE_FILE, Profiles.DEFAULT))
        assertEquals("mt_appearance@p5", ProfileBackup.mapPref("mt_appearance", Profiles.DEFAULT, "5"))
        assertEquals("mt_appearance", ProfileBackup.mapPref("mt_appearance@p5", "5", Profiles.DEFAULT))
        assertEquals("yt_history@p9", ProfileBackup.mapPref("yt_history@p5", "5", "9"))
        assertEquals("a shared file stays", "mt_network", ProfileBackup.mapPref("mt_network", Profiles.DEFAULT, "5"))
        assertEquals("profiles/5/online_history.json", ProfileBackup.mapFile("online_history.json", Profiles.DEFAULT, "5"))
        assertEquals("manga/library.json", ProfileBackup.mapFile("profiles/5/manga/library.json", "5", Profiles.DEFAULT))
        assertEquals("extensions/state.json", ProfileBackup.mapFile("extensions/state.json", "5", Profiles.DEFAULT))
    }

    @Test fun aBackupHoldsOnlyTheOpenProfile() {
        val kid = Profiles.add(ctx, "Kid", AccentTone.MATCHA) // not locked
        File(ctx.filesDir, "online_history.json").writeText("[\"main\"]")
        ProfilePrefs.raw(ctx, "mt_appearance").edit().putString("theme", "main-theme").commit()
        Profiles.select(ctx, kid.id)
        Profiles.file(ctx, "online_history.json").writeText("[\"kid\"]")
        ProfilePrefs.raw(ctx, "mt_appearance@p${kid.id}").edit().putString("theme", "kid-theme").commit()

        val kidNames = Backup.collect(ctx, Backup.Section.entries.toSet()).map { it.first }
        assertTrue("files/profiles/${kid.id}/online_history.json" in kidNames)
        assertFalse("the main profile's history is in the kid's backup", "files/online_history.json" in kidNames)
        val kidPrefs = Backup.prefsSnapshot(ctx, Backup.Section.entries.toSet())
        assertTrue(kidPrefs.has("mt_appearance@p${kid.id}"))
        assertFalse("the main profile's theme is in the kid's backup", kidPrefs.has("mt_appearance"))
        assertFalse(kidPrefs.has(Profiles.PREFS))

        Profiles.select(ctx, Profiles.DEFAULT)
        val mainNames = Backup.collect(ctx, Backup.Section.entries.toSet()).map { it.first }
        assertTrue("files/online_history.json" in mainNames)
        assertFalse("an unlocked kid's history is in the main backup", mainNames.any { it.startsWith("files/profiles/${kid.id}/") && it.endsWith("online_history.json") })
        assertFalse(Backup.prefsSnapshot(ctx, Backup.Section.entries.toSet()).has("mt_appearance@p${kid.id}"))
    }

    @Test fun restoringGoesIntoTheOpenProfile() {
        File(ctx.filesDir, "online_history.json").writeText("[\"main\"]")
        ProfilePrefs.raw(ctx, "mt_appearance").edit().putString("theme", "main-theme").commit()
        val out = ByteArrayOutputStream()
        runBlocking { Backup.export(ctx, out, setOf(Backup.Section.SETTINGS, Backup.Section.LIBRARY)) }
        val bytes = out.toByteArray()

        val other = Profiles.add(ctx, "Other", AccentTone.FUJI)
        Profiles.select(ctx, other.id)
        File(ctx.filesDir, "online_history.json").writeText("[\"main-untouched\"]")
        ProfilePrefs.raw(ctx, "mt_appearance").edit().putString("theme", "main-untouched").commit()
        runBlocking { Backup.stage(ctx, { bytes.inputStream() }, setOf(Backup.Section.SETTINGS, Backup.Section.LIBRARY)) }
        assertTrue(PendingRestore.applyIfAny(ctx))

        assertEquals("[\"main\"]", File(File(File(ctx.filesDir, "profiles"), other.id), "online_history.json").readText())
        assertEquals("main-theme", ProfilePrefs.raw(ctx, "mt_appearance@p${other.id}").getString("theme", null))
        assertEquals("the main profile was overwritten", "[\"main-untouched\"]", File(ctx.filesDir, "online_history.json").readText())
        assertEquals("main-untouched", ProfilePrefs.raw(ctx, "mt_appearance").getString("theme", null))
    }
}
