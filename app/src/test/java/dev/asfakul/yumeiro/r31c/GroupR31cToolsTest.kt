/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.online.web.SavedSites
import dev.asfakul.yumeiro.online.web.SiteHistory
import dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * r31c group T.
 *  Item 11 "Yumeiro AI — with a key: model dropdown moves behind the History icon as "Model"; consistent modal
 *  backgrounds": a no model row on the chat page; the History sheet starts with "Model", whose list opens inside the
 *  same sheet (one modal, one background), not in a separate dialog.
 *  Item 12 "Website — top options (Search, Add...) move into a Tools icon modal": b the header has one Tools icon and its
 *  sheet holds every option, each still working; c Library and Websites share the one Tools sheet.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h1400dp")
class GroupR31cToolsTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onNodeWithTag(tag, true).performClick(); rule.waitForIdle() }
    private fun src(path: String) = File("src/main/java/dev/asfakul/yumeiro/$path").readText()

    @Before fun setUp() {
        SavedSites.resetForTest(); SiteHistory.resetForTest()
        ctx.getSharedPreferences("yu_sites", 0).edit().clear().commit()
        ctx.getSharedPreferences("yu_sites_recent", 0).edit().clear().commit()
        SavedSites.init(ctx); SiteHistory.init(ctx)
        SavedSites.add(ctx, "archive.org")
    }

    @Test fun a_aiModelIsBehindHistory() {
        val s = src("ui/screens/intel/AssistantScreen.kt")
        val page = s.substring(s.indexOf("Column(Modifier.fillMaxSize().imePadding().testTag(\"assistant\"))"), s.indexOf("if (historyOpen)"))
        assertFalse("the chat page still shows the model row", "AssistantModelRow" in page || "assistant_model" in page || "AssistantModelEntry" in page)
        val sheet = s.substring(s.indexOf("if (historyOpen)"), s.indexOf("private fun SetupCard"))
        assertTrue("History's sheet starts with Model (with a key)", "if (cfg.ready && cfg.forAssistant) AssistantModelEntry(cfg)" in sheet &&
            sheet.indexOf("AssistantModelEntry") < sheet.indexOf("R.string.as_past_chats"))
        assertTrue("the model list opens in the same sheet", "AssistantModelPage(" in sheet)
        assertTrue("the entry reads Model", "stringResource(R.string.model)" in s)
        assertFalse("no separate model dialog over the chat", "ModelPickerDialog(" in s)
        assertTrue("the page uses the shared grouped list", "settings.ModelPickerList(" in s)
        assertFalse("the sheet keeps the one modal background", Regex("YuSheet\\(onDismissRequest = \\{ historyOpen = false[^)]*containerColor").containsMatchIn(sheet))
    }

    @Test fun b_websiteOptionsAreBehindOneToolsIcon() {
        rule.setContent { MTPlayerTheme { WebSitesScreen(onBack = {}, only = SavedSites.Kind.WEBSITE) } }
        rule.waitForIdle()
        val options = listOf("site_search_toggle", "site_add_open", "site_history", "site_vault", "site_settings", "site_help")
        assertTrue("the header has the Tools icon", has("site_tools"))
        for (t in options) assertFalse("$t is still in the header", has(t))
        click("site_tools")
        assertTrue("the Tools sheet opened", has("site_tools_sheet") && has(dev.asfakul.yumeiro.ui.components.YU_SHEET_TAG))
        for (t in options) assertTrue("tools has $t", has(t))
        click("site_add_open")
        assertFalse("a tap closes the sheet", has("site_tools_sheet"))
        assertTrue("then Add opens", has("site_add_field"))
        click("site_tools"); click("site_search_toggle")
        assertTrue("Search opens", has("site_search"))
        click("site_tools"); click("site_settings")
        assertTrue("Settings opens", has("site_settings_sheet"))
    }

    @Test fun c_oneToolsSheetForLibraryAndWebsites() {
        val lib = src("ui/screens/library/LibraryShortcuts.kt")
        assertTrue("Library's sheet is the shared one", "ToolsSheet(tr(R.string.library_tools" in lib && "internal fun ToolsSheet(" in lib)
        assertTrue("Websites use it with the Tools icon", "library.ToolsSheet(tr(R.string.website_tools" in src("ui/screens/sites/WebSitesScreen.kt") &&
            "HugeIcons.Tools" in src("ui/screens/sites/WebSitesScreen.kt"))
    }
}
