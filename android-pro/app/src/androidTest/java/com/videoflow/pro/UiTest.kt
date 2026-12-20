package com.videoflow.pro

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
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

    /** Per-app language through Android's own setting (what the in-app language picker uses). */
    private fun setLang(tag: String) {
        T.shell("cmd locale set-app-locales ${T.ctx.packageName} --user 0 --locales $tag")
        Thread.sleep(800)
    }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(tag: String, ms: Long) = compose.waitUntil(ms) { has(tag) }

    /** Lets Compose draw (the test clock only advances while Compose is waited on), then saves a screenshot. */
    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        T.shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
        T.screenshot(name)
    }

    private fun waitDb(ms: Long, cond: suspend () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (runBlocking { cond() }) return true
            compose.waitForIdle(); compose.mainClock.advanceTimeBy(500); Thread.sleep(400)
        }
        return false
    }

    private fun flow(lang: String, theme: ThemeMode) {
        val device = if (T.ctx.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "phone"
        val p = "${device}_${lang}_${theme.name.lowercase()}"
        runBlocking {
            T.baseline()
            Graph.engine.awaitReady()
            T.settings { it.copy(askBeforeDownload = true, theme = theme, speedLimitKb = 250) }
        }
        setLang(lang)
        ActivityScenario.launch<MainActivity>(Intent(T.ctx, MainActivity::class.java)).use {
            waitTag("downloadBtn", 20_000)
            shot("${p}_1_home")
            compose.onNodeWithTag("urlField").performTextReplacement(T.MEDIUM)
            compose.onNodeWithTag("downloadBtn").performClick()
            waitTag("sheetDownload", 240_000)
            shot("${p}_2_choose_quality")
            compose.onNodeWithTag("sheetDownload", useUnmergedTree = true).performClick()
            waitTag("activeCard", 30_000)
            assertTrue(waitDb(60_000) { Graph.dao.all().any { it.state == DlState.DOWNLOADING && it.progress > 0.08f } })
            shot("${p}_3_home_progress")
            compose.onNodeWithTag("nav_downloads").performClick()
            waitTag("tab_ACTIVE", 10_000)
            shot("${p}_4_downloads_active")
            val id = runBlocking { Graph.dao.all().first { it.state.isActive }.id }
            assertTrue("download did not finish", waitDb(240_000) { Graph.dao.get(id)?.state == DlState.COMPLETED })
            compose.onNodeWithTag("tab_COMPLETED").performClick()
            waitTag("play_$id", 10_000)
            shot("${p}_5_downloads_completed")
            compose.onNodeWithTag("play_$id").performClick()
            waitTag("player", 10_000)
            compose.mainClock.advanceTimeBy(1500); Thread.sleep(2500)
            shot("${p}_6_player")
            compose.onNodeWithTag("playerBack").performClick()
            waitTag("nav_settings", 10_000)
            compose.onNodeWithTag("nav_settings").performClick()
            waitTag("settingsScroll", 10_000)
            shot("${p}_7_settings")
            compose.onNodeWithTag("settingsScroll").performScrollToNode(hasTestTag("net_WIFI_ONLY"))
            shot("${p}_8_settings_network")
            compose.onNodeWithTag("settingsScroll").performScrollToNode(hasTestTag("accounts"))
            shot("${p}_9_settings_more")
            compose.onNodeWithTag("accounts").performClick()
            compose.waitForIdle()
            shot("${p}_10_accounts")
            T.report("ui_$p", "PASS", "home → quality sheet → download → downloads tabs → player → settings → accounts")
        }
    }

    @Test fun u1_englishLight() = flow("en", ThemeMode.LIGHT)
    @Test fun u2_arabicDark() = flow("ar", ThemeMode.DARK)
    @Test fun u3_arabicLight() = flow("ar", ThemeMode.LIGHT)
    @Test fun u4_englishDark() = flow("en", ThemeMode.DARK)

    @Test fun u5_shareIntentStartsDownload() {
        runBlocking { T.baseline(); T.settings { it.copy(askBeforeDownload = false, speedLimitKb = 0) } }
        setLang("en")
        val before = runBlocking { Graph.dao.all().map { it.id }.toSet() }
        val share = Intent(T.ctx, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Watch this ${T.SMALL} shared from an app")
        ActivityScenario.launch<MainActivity>(share).use {
            val ok = waitDb(120_000) { Graph.dao.all().any { it.id !in before } }
            shot("phone_en_share_started")
            assertTrue("share did not create a download", ok)
            val id = runBlocking { Graph.dao.all().first { it.id !in before }.id }
            assertTrue(waitDb(180_000) { Graph.dao.get(id)?.state == DlState.COMPLETED })
            T.report("share_intent", "PASS", "ACTION_SEND text with a link → download completed without copying the URL")
        }
    }

    /** Real UI, YouTube link, Download pressed as soon as the sheet opens (default quality). */
    @Test fun u7_youtubeThroughUi() {
        runBlocking { T.baseline(); Graph.engine.awaitReady(); T.settings { it.copy(askBeforeDownload = true, speedLimitKb = 0, quality = "best", format = "mp4") } }
        setLang("en")
        val before = runBlocking { Graph.dao.all().map { it.id }.toSet() }
        ActivityScenario.launch<MainActivity>(Intent(T.ctx, MainActivity::class.java)).use {
            waitTag("downloadBtn", 20_000)
            compose.onNodeWithTag("urlField").performTextReplacement("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
            val t0 = System.currentTimeMillis()
            compose.onNodeWithTag("downloadBtn").performClick()
            waitTag("sheetDownload", 60_000)
            val tSheet = System.currentTimeMillis() - t0
            shot("phone_youtube_sheet")
            compose.onNodeWithTag("sheetDownload", useUnmergedTree = true).performClick()
            assertTrue("no download created", waitDb(30_000) { Graph.dao.all().any { it.id !in before } })
            val id = runBlocking { Graph.dao.all().first { it.id !in before }.id }
            val moving = waitDb(120_000) { (Graph.dao.get(id)?.progress ?: 0f) > 0.02f || Graph.dao.get(id)?.state == DlState.COMPLETED }
            shot("phone_youtube_progress")
            assertTrue("stuck at 0%: " + com.videoflow.pro.work.DownloadLog.read(T.ctx, id).takeLast(600), moving)
            assertTrue("did not finish", waitDb(600_000) { Graph.dao.get(id)?.state == DlState.COMPLETED })
            val d = runBlocking { Graph.dao.get(id)!! }
            T.report("ui_youtube_best", "PASS", "sheet after ${tSheet} ms; downloaded ${d.width}x${d.height} ${d.fileSize / 1048576} MB")
        }
    }

    /**
     * YouTube blocked the Wi-Fi ("confirm you're not a bot"): the failed card offers "Use mobile data", and tapping it
     * downloads the video over the mobile network while Wi-Fi stays connected and the app stays in Wi-Fi only mode.
     */
    @Test fun u8_botBlockUseMobileData() {
        runBlocking {
            T.baseline(); Graph.engine.awaitReady()
            T.settings { it.copy(netMode = com.videoflow.pro.data.NetMode.WIFI_ONLY, askBeforeDownload = false) }
        }
        setLang("en")
        val id = java.util.UUID.randomUUID().toString()
        runBlocking {
            Graph.dao.insert(com.videoflow.pro.data.DownloadItem(id = id, url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ", platform = "YOUTUBE",
                title = "Bot-check test", format = "mp4", quality = "360", state = DlState.FAILED, error = "BOT_CHECK", infoMode = "asl@4"))
        }
        val cell0 = Graph.proxy.cellularBytes.get()
        ActivityScenario.launch<MainActivity>(Intent(T.ctx, MainActivity::class.java)).use {
            waitTag("nav_downloads", 20_000)
            compose.onNodeWithTag("nav_downloads").performClick()
            waitTag("tab_FAILED", 10_000)
            compose.onNodeWithTag("tab_FAILED").performClick()
            waitTag("mobile_$id", 10_000)
            shot("phone_bot_block_card")
            compose.onNodeWithTag("mobile_$id").performClick()
            assertTrue("tap did not restart the download", waitDb(15_000) { Graph.dao.get(id)?.let { it.state != DlState.FAILED && it.infoMode == "asl@4c" } == true })
            val ok = waitDb(600_000) { Graph.dao.get(id)?.state.let { it == DlState.COMPLETED || it == DlState.FAILED } }
            val d = runBlocking { Graph.dao.get(id) }
            val cell = Graph.proxy.cellularBytes.get() - cell0
            val wifiStillOn = Graph.policy.allowed.value?.transport == com.videoflow.pro.net.Transport.WIFI
            if (!ok || d?.state != DlState.COMPLETED) {
                T.report("bot_block_use_mobile_data", "FAIL", "${d?.state} ${d?.error} ${d?.errorDetail} | " + com.videoflow.pro.work.DownloadLog.read(T.ctx, id).takeLast(500))
                throw AssertionError("mobile-data download did not finish")
            }
            T.report("bot_block_use_mobile_data", if (cell > 1_000_000) "PASS" else "FAIL",
                "tapped Use mobile data → ${d.width}x${d.height} ${d.fileSize / 1048576} MB over mobile data (cellularBytes +${cell / 1048576} MB), Wi-Fi still connected=$wifiStillOn, mode stays Wi-Fi only")
            assertTrue("download did not use mobile data (cellular bytes +$cell)", cell > 1_000_000)
        }
        runBlocking { T.settings { it.copy(netMode = com.videoflow.pro.data.NetMode.ANY) } }
    }

    @Test fun u6_languageSwitchInApp() {
        runBlocking { T.baseline() }
        setLang("en")
        ActivityScenario.launch<MainActivity>(Intent(T.ctx, MainActivity::class.java)).use { sc ->
            waitTag("downloadBtn", 20_000)
            // The same call the Settings → Language picker makes.
            sc.onActivity { androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags("ar")) }
            Thread.sleep(2500)
            waitTag("downloadBtn", 20_000)
            var rtl = false
            sc.onActivity { a -> rtl = a.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL }
            shot("phone_language_switched_ar")
            sc.onActivity { androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags("en")) }
            Thread.sleep(1500)
            assertTrue("layout not RTL after switching to Arabic", rtl)
            T.report("language_switch_rtl", "PASS", "in-app switch to Arabic → RTL layout, back to English")
        }
    }
}
