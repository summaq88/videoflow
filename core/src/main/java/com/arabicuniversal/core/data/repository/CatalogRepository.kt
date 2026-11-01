package com.arabicuniversal.core.data.repository

import android.content.Context
import android.util.Log
import com.arabicuniversal.core.data.remote.CatalogParser
import com.arabicuniversal.core.domain.model.Catalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

data class CatalogStatus(val loading: Boolean = true, val error: String? = null)

interface CatalogRepository {
    val catalog: StateFlow<Catalog>
    val status: StateFlow<CatalogStatus>
    suspend fun refresh(force: Boolean = false)
}

/**
 * Offline-first catalog: shows the cached (or bundled) catalog instantly, then refreshes from the
 * remote URL configured in gradle.properties (aut.catalogUrl). A broken remote file never replaces
 * a working one.
 */
class CatalogRepositoryImpl(
    private val context: Context,
    private val http: OkHttpClient,
    private val remoteUrl: String,
) : CatalogRepository {

    private val cacheFile = File(context.filesDir, "catalog_cache.json")
    private val mutex = Mutex()
    private var localLoaded = false

    private val _catalog = MutableStateFlow(Catalog.EMPTY)
    override val catalog: StateFlow<Catalog> = _catalog.asStateFlow()

    private val _status = MutableStateFlow(CatalogStatus())
    override val status: StateFlow<CatalogStatus> = _status.asStateFlow()

    override suspend fun refresh(force: Boolean) = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!localLoaded) {
                _catalog.value = loadLocal()
                localLoaded = true
            }
            if (remoteUrl.isBlank()) {
                _status.value = CatalogStatus(loading = false)
                return@withContext
            }
            val fresh = cacheFile.exists() && System.currentTimeMillis() - cacheFile.lastModified() < MAX_AGE_MS
            if (fresh && !force) {
                _status.value = CatalogStatus(loading = false)
                return@withContext
            }
            _status.value = CatalogStatus(loading = _catalog.value.channels.isEmpty())
            try {
                val body = http.newCall(Request.Builder().url(remoteUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    resp.body?.string() ?: throw IOException("Empty body")
                }
                val parsed = CatalogParser.parse(body)
                if (parsed.channels.isEmpty()) throw IOException("Remote catalog has no channels")
                cacheFile.writeText(body)
                _catalog.value = parsed
                _status.value = CatalogStatus(loading = false)
            } catch (e: Exception) {
                Log.w(TAG, "Remote catalog refresh failed", e)
                _status.value = CatalogStatus(loading = false, error = e.message)
            }
        }
    }

    private fun loadLocal(): Catalog {
        if (cacheFile.exists()) {
            runCatching { return CatalogParser.parse(cacheFile.readText()) }
                .onFailure { cacheFile.delete() }
        }
        return runCatching {
            context.assets.open(BUNDLED).bufferedReader().use { CatalogParser.parse(it.readText()) }
        }.getOrElse {
            Log.e(TAG, "Bundled catalog is invalid", it)
            Catalog.EMPTY
        }
    }

    private companion object {
        const val TAG = "CatalogRepository"
        const val BUNDLED = "catalog.json"
        const val MAX_AGE_MS = 6 * 60 * 60 * 1000L
    }
}
