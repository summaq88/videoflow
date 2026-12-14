package com.videoflow.pro

import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.videoflow.pro.data.DlState
import com.videoflow.pro.data.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Drives the real UI in English and Arabic, light and dark, and saves screenshots. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class UiTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun setLang(tag: String) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
        }
    }

    private fun flow(lang: String, theme: ThemeMode) = runBlocking {
        val device = if ((T.ctx.resources.configuration.smallestScreenWidthDp) >= 600) "tablet" else "phone"
        val p = "${device}_${lang}_${theme.name.lowercase()}"
        T.baseline()
        T.settings { it.copy(askBeforeDownload = true, theme = theme, speedLimitKb = 250) }
        setLang(lang)
        ActivityScenario.launch<MainActivity>(Intent(T.ctx, MainActivity::class.java)).use {
            compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag("downloadBtn")).fetchSemanticsNodes().isNotEmpty() }
            T.screenshot("${p}_1_home")
            compose.onNodeWithTag("urlField").performTextReplacement(T.MEDIUM)
            compose.onNodeWithTag("downloadBtn").performClick()
            compose.waitUntil(120_000) { compose.onAllNodes(hasTestTag("sheetDownload"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            T.screenshot("${p}_2_choose_quality")
            compose.onNodeWithTag("sheetDownload", useUnmergedTree = true).performClick()
            compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag("activeCard")).fetchSemanticsNodes().isNotEmpty() }
            T.waitUntil(30_000) { Graph.dao.all().any { it.state == DlState.DOWNLOADING && it.progress > 0.05f } }
            T.screenshot("${p}_3_home_progress")
            compose.onNodeWithTag("nav_downloads").performClick()
            compose.waitForIdle()
            T.screenshot("${p}_4_downloads_active")
            val id = Graph.dao.all().first { it.state.isActive }.id
            assertTrue(T.waitUntil(240_000) { Graph.dao.get(id)?.state == DlState.COMPLETED })
            compose.onNodeWithTag("tab_COMPLETED").performClick()
            compose.waitForIdle()
            T.screenshot("${p}_5_downloads_completed")
            compose.onNodeWithTag("play_$id").performClick()
            T.waitUntil(5_000) { false }
            T.screenshot("${p}_6_player")
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            compose.onNodeWithTag("nav_settings").performClick()
            compose.waitForIdle()
            T.screenshot("${p}_7_settings")
            T.shell("input swipe 500 1500 500 300 300")
            T.screenshot("${p}_8_settings_more")
            T.report("ui_$p", "PASS", "home → quality sheet → download → downloads tabs → player → settings")
        }
    }

    @Test fun u1_englishLight() = flow("en", ThemeMode.LIGHT)
    @Test fun u2_arabicDark() = flow("ar", ThemeMode.DARK)
    @Test fun u3_arabicLight() = flow("ar", ThemeMode.LIGHT)
    @Test fun u4_englishDark() = flow("en", ThemeMode.DARK)

    @Test fun u5_shareIntentStartsDownload() = runBlocking {
        T.baseline()
        T.settings { it.copy(askBeforeDownload = false, speedLimitKb = 0) }
        setLang("en")
        val before = Graph.dao.all().map { it.id }.toSet()
        val share = Intent(T.ctx, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Watch this ${T.SMALL} shared from an app")
        ActivityScenario.launch<MainActivity>(share).use {
            val ok = T.waitUntil(120_000) { Graph.dao.all().any { it.id !in before } }
            T.screenshot("phone_en_share_started")
            assertTrue("share did not create a download", ok)
            val id = Graph.dao.all().first { it.id !in before }.id
            assertTrue(T.waitUntil(180_000) { Graph.dao.get(id)?.state == DlState.COMPLETED })
            T.report("share_intent", "PASS", "ACTION_SEND text with a link → download completed without copying the URL")
        }
    }
}
