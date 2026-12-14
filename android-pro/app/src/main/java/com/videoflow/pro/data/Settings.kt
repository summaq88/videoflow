package com.videoflow.pro.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class NetMode { WIFI_ONLY, MOBILE_ONLY, ANY }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class Accent { PURPLE, BLUE, TURQUOISE, PINK }
enum class SaveLocation { DOWNLOADS, MOVIES, CUSTOM }

data class AppSettings(
    val quality: String = "best",
    val format: String = "mp4",
    val location: SaveLocation = SaveLocation.DOWNLOADS,
    val customTreeUri: String? = null,
    val maxConcurrent: Int = 2,
    val speedLimitKb: Int = 0,          // 0 = unlimited
    val autoRetry: Boolean = true,
    val askBeforeDownload: Boolean = true,
    val skipDuplicates: Boolean = true,
    val subtitles: Boolean = false,
    val netMode: NetMode = NetMode.WIFI_ONLY,
    val allowRoaming: Boolean = false,
    val background: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.PURPLE,
    val notifyComplete: Boolean = true,
    val notifyFailed: Boolean = true,
    val clipboardHint: Boolean = true,
)

private val Context.store by preferencesDataStore(name = "settings")

class SettingsRepo(private val context: Context) {
    private object K {
        val quality = stringPreferencesKey("quality")
        val format = stringPreferencesKey("format")
        val location = stringPreferencesKey("location")
        val tree = stringPreferencesKey("tree")
        val maxConcurrent = intPreferencesKey("maxConcurrent")
        val speed = intPreferencesKey("speedLimitKb")
        val retry = booleanPreferencesKey("autoRetry")
        val ask = booleanPreferencesKey("ask")
        val skipDup = booleanPreferencesKey("skipDuplicates")
        val subs = booleanPreferencesKey("subtitles")
        val net = stringPreferencesKey("netMode")
        val roaming = booleanPreferencesKey("roaming")
        val bg = booleanPreferencesKey("background")
        val theme = stringPreferencesKey("theme")
        val accent = stringPreferencesKey("accent")
        val nComplete = booleanPreferencesKey("notifyComplete")
        val nFailed = booleanPreferencesKey("notifyFailed")
        val clip = booleanPreferencesKey("clipboardHint")
    }

    private inline fun <reified E : Enum<E>> Preferences.enumOr(key: Preferences.Key<String>, def: E): E =
        this[key]?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: def

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            quality = p[K.quality] ?: d.quality,
            format = p[K.format] ?: d.format,
            location = p.enumOr(K.location, d.location),
            customTreeUri = p[K.tree],
            maxConcurrent = (p[K.maxConcurrent] ?: d.maxConcurrent).coerceIn(1, 5),
            speedLimitKb = p[K.speed] ?: d.speedLimitKb,
            autoRetry = p[K.retry] ?: d.autoRetry,
            askBeforeDownload = p[K.ask] ?: d.askBeforeDownload,
            skipDuplicates = p[K.skipDup] ?: d.skipDuplicates,
            subtitles = p[K.subs] ?: d.subtitles,
            netMode = p.enumOr(K.net, d.netMode),
            allowRoaming = p[K.roaming] ?: d.allowRoaming,
            background = p[K.bg] ?: d.background,
            theme = p.enumOr(K.theme, d.theme),
            accent = p.enumOr(K.accent, d.accent),
            notifyComplete = p[K.nComplete] ?: d.notifyComplete,
            notifyFailed = p[K.nFailed] ?: d.notifyFailed,
            clipboardHint = p[K.clip] ?: d.clipboardHint,
        )
    }

    val flow: Flow<AppSettings> = context.store.data.map { read(it) }

    suspend fun get(): AppSettings = flow.first()

    suspend fun update(f: (AppSettings) -> AppSettings) {
        context.store.edit { p ->
            val cur = read(p)
            val n = f(cur)
            p[K.quality] = n.quality; p[K.format] = n.format; p[K.location] = n.location.name
            if (n.customTreeUri != null) p[K.tree] = n.customTreeUri else p.remove(K.tree)
            p[K.maxConcurrent] = n.maxConcurrent.coerceIn(1, 5); p[K.speed] = n.speedLimitKb.coerceAtLeast(0)
            p[K.retry] = n.autoRetry; p[K.ask] = n.askBeforeDownload; p[K.skipDup] = n.skipDuplicates
            p[K.subs] = n.subtitles; p[K.net] = n.netMode.name; p[K.roaming] = n.allowRoaming
            p[K.bg] = n.background; p[K.theme] = n.theme.name; p[K.accent] = n.accent.name
            p[K.nComplete] = n.notifyComplete; p[K.nFailed] = n.notifyFailed; p[K.clip] = n.clipboardHint
        }
    }
}
