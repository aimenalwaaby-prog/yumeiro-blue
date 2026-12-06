/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import dev.asfakul.yumeiro.youtube.YtAccount
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import java.io.IOException

/**
 * r36 A1 (issue #74-1): "log in to access" even after signing in. YouTube writes the refusal reason in the
 * phone's language; the extractor only recognises the English "a bot" / "inappropriate" wording, so a
 * translated sign-in wall arrives as a plain `Got error LOGIN_REQUIRED: "…"` and the saved account was never
 * tried. Any LOGIN_REQUIRED (except a private video) is a sign-in wall the account can get past.
 */
class YouTubeLoginWallTest {
    @Test fun aTranslatedSignInWallUsesTheAccount() {
        assertTrue(YtAccount.accountCanHelp(ContentNotAvailableException("Got error LOGIN_REQUIRED: \"আপনি যে বট নন তা নিশ্চিত করতে সাইন-ইন করুন\"")))
        assertTrue(YtAccount.accountCanHelp(IOException("wrap", ContentNotAvailableException("Got error LOGIN_REQUIRED: \"साइन इन करें\""))))
        assertTrue(YtAccount.accountCanHelp(ContentNotAvailableException("Got error LOGIN_REQUIRED: \"null\"")))
    }

    @Test fun otherRefusalsDoNot() {
        assertFalse(YtAccount.accountCanHelp(PrivateContentException("This video is private")))
        assertFalse(YtAccount.accountCanHelp(ContentNotAvailableException("Got error UNPLAYABLE: \"This content isn't available.\"")))
        assertFalse(YtAccount.accountCanHelp(ContentNotAvailableException("Video unavailable")))
    }
}
