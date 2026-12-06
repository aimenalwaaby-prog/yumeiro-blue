package dev.asfakul.yumeiro.r36

import dev.asfakul.yumeiro.player.ExternalPlayers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r36 N3 (owner: "in settings, in player there should be an option to select default external player"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DefaultExternalPlayerTest {
    @Test fun everyInstalledVideoPlayerIsOfferedTableAppsFirst() {
        val found = listOf(
            "org.videolan.vlc" to "VLC for Android", "com.nova.player" to "Nova", "dev.asfakul.yumeiro.debug" to "Yumeiro",
            "com.kmplayer" to "KMPlayer", "com.nova.player" to "Nova", "blank.app" to " ",
        )
        val list = ExternalPlayers.merge(listOf(ExternalPlayers.App.VLC), found, "dev.asfakul.yumeiro")
        assertEquals(listOf("org.videolan.vlc", "com.kmplayer", "com.nova.player"), list.map { it.pkg })
        assertEquals(ExternalPlayers.App.VLC, list[0].app)
        assertNull(list[1].app)
    }

    @Test fun anOtherAppGetsItsPackageOnTheIntent() {
        val i = ExternalPlayers.toIntent(null, android.net.Uri.parse("https://x/v.mp4"), "video/*", emptyMap(), "com.nova.player")
        assertEquals("com.nova.player", i.`package`)
        val chooser = ExternalPlayers.toIntent(null, android.net.Uri.parse("https://x/v.mp4"), "video/*", emptyMap())
        assertNull(chooser.`package`)
    }

    @Test fun manifestCanSeeEveryVideoPlayer() {
        // Android 11+: without a VIEW video/* intent in <queries>, other players are invisible.
        val f = listOf(java.io.File("src/main/AndroidManifest.xml"), java.io.File("app/src/main/AndroidManifest.xml")).first { it.exists() }
        val q = f.readText().substringAfter("<queries>").substringBefore("</queries>")
        assert(Regex("""<intent>\s*<action android:name="android.intent.action.VIEW" />\s*<data android:scheme="https" android:mimeType="video/\*" />""").containsMatchIn(q)) { "no video VIEW query" }
    }
}
