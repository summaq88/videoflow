package com.videoflow.pro

import android.content.Context
import com.videoflow.pro.data.AppDb
import com.videoflow.pro.data.SettingsRepo
import com.videoflow.pro.engine.Accounts
import com.videoflow.pro.engine.Engine
import com.videoflow.pro.files.Publisher
import com.videoflow.pro.net.LocalProxy
import com.videoflow.pro.net.NetworkPolicy
import com.videoflow.pro.work.DownloadRepository
import com.videoflow.pro.work.Thumbs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Simple app-wide service locator (no DI framework needed for an app this size). */
object Graph {
    lateinit var app: Context
        private set

    fun init(context: Context) { if (!::app.isInitialized) { app = context.applicationContext; com.videoflow.pro.work.DiagLog.init(app) } }

    /** Tests only: pretend the phone has this much free space (simulates a full phone without filling the emulator). */
    @Volatile var freeSpaceOverride: Long? = null

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings by lazy { SettingsRepo(app) }
    val db by lazy { AppDb.get(app) }
    val dao by lazy { db.downloads() }
    val policy by lazy { NetworkPolicy(app) }
    val proxy by lazy { LocalProxy(policy) }
    val accounts by lazy { Accounts(app) }
    val engine by lazy { Engine(app, policy, proxy, accounts) }
    val publisher by lazy { Publisher(app) }
    val thumbs by lazy { Thumbs(app, proxy) }
    val preview by lazy { com.videoflow.pro.engine.Preview(proxy) }
    val repo by lazy { DownloadRepository(app) }
}
