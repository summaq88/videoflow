package com.arabicuniversal.core

import android.app.Application
import android.content.Context
import com.arabicuniversal.core.crash.CrashReporter
import com.arabicuniversal.core.crash.LocalCrashReporter
import com.arabicuniversal.core.data.epg.EpgRepository
import com.arabicuniversal.core.data.epg.EpgRepositoryImpl
import com.arabicuniversal.core.data.local.LibraryDatabase
import com.arabicuniversal.core.data.repository.CatalogRepository
import com.arabicuniversal.core.data.repository.CatalogRepositoryImpl
import com.arabicuniversal.core.data.repository.LibraryRepository
import com.arabicuniversal.core.data.repository.LibraryRepositoryImpl
import com.arabicuniversal.core.launch.ProviderLauncher
import com.arabicuniversal.core.player.PlayerFactory
import com.arabicuniversal.core.reminders.ReminderScheduler
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Lightweight manual DI. Everything is lazy so cold start only pays for what the first screen needs. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val crashReporter: CrashReporter = LocalCrashReporter

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cache(Cache(File(appContext.cacheDir, "http"), 30L * 1024 * 1024))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val database by lazy { LibraryDatabase.build(appContext) }

    val catalogRepository: CatalogRepository by lazy {
        CatalogRepositoryImpl(appContext, http, BuildConfig.CATALOG_URL)
    }
    val libraryRepository: LibraryRepository by lazy { LibraryRepositoryImpl(database.dao()) }
    val epgRepository: EpgRepository by lazy { EpgRepositoryImpl(http, BuildConfig.EPG_URL) }
    val playerFactory by lazy { PlayerFactory(appContext, http) }
    val reminderScheduler by lazy { ReminderScheduler(appContext) }
    val providerLauncher by lazy { ProviderLauncher(appContext) }
}

open class ArabicUniversalApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.crashReporter.install(this)
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as ArabicUniversalApp).container
