package com.videoflow.pro.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import android.webkit.CookieManager
import com.videoflow.pro.core.Platform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A site the user can sign in to through its own official sign-in page. */
data class LoginSite(
    val platform: Platform,
    val loginUrl: String,
    val homeUrl: String,
    val sessionCookie: String,
    val domain: String,
)

/**
 * Sign-ins for videos that a site only shows to the signed-in owner or to people with permission.
 * - The user signs in on the site's own page (LoginActivity); VideoFlow never sees the password.
 * - The resulting session cookies are encrypted with an AES-256-GCM key kept in the Android Keystore
 *   (hardware-backed where available) and stored in the no-backup folder.
 * - The WebView's own copy is wiped right after sign-in, so the session exists only in encrypted form.
 * - For each yt-dlp run a short-lived decrypted cookie file is written to the private no-backup folder and
 *   deleted when the run ends.
 * This does not bypass DRM, paywalls or privacy settings: yt-dlp only sees what the signed-in account may see.
 */
class Accounts(private val context: Context) {
    val sites = listOf(
        LoginSite(Platform.INSTAGRAM, "https://www.instagram.com/accounts/login/", "https://www.instagram.com/", "sessionid", ".instagram.com"),
        LoginSite(Platform.FACEBOOK, "https://m.facebook.com/login/", "https://www.facebook.com/", "c_user", ".facebook.com"),
        LoginSite(Platform.X, "https://x.com/i/flow/login", "https://x.com/", "auth_token", ".x.com"),
        LoginSite(Platform.TIKTOK, "https://www.tiktok.com/login", "https://www.tiktok.com/", "sessionid", ".tiktok.com"),
        LoginSite(Platform.VIMEO, "https://vimeo.com/log_in", "https://vimeo.com/", "vimeo", ".vimeo.com"),
    )

    private val store = File(context.noBackupFilesDir, "accounts.enc")
    private val _signedIn = MutableStateFlow(load().keys)
    val signedIn: StateFlow<Set<String>> = _signedIn

    fun site(p: Platform) = sites.firstOrNull { it.platform == p }

    // ---------- Keystore ----------
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val iv = c.iv
        return byteArrayOf(iv.size.toByte()) + iv + c.doFinal(plain)
    }

    private fun decrypt(data: ByteArray): ByteArray {
        val n = data[0].toInt()
        val iv = data.copyOfRange(1, 1 + n)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return c.doFinal(data.copyOfRange(1 + n, data.size))
    }

    /** platform name → raw cookie header string ("a=1; b=2") */
    @Synchronized
    private fun load(): Map<String, String> {
        if (!store.exists()) return emptyMap()
        return try {
            val o = JSONObject(String(decrypt(store.readBytes()), Charsets.UTF_8))
            o.keys().asSequence().associateWith { o.getString(it) }
        } catch (e: Exception) {
            Log.w(TAG, "account store unreadable, clearing", e); store.delete(); emptyMap()
        }
    }

    @Synchronized
    private fun save(m: Map<String, String>) {
        if (m.isEmpty()) { store.delete() } else {
            val o = JSONObject(); m.forEach { (k, v) -> o.put(k, v) }
            val tmp = File(store.parentFile, store.name + ".tmp")
            tmp.writeBytes(encrypt(o.toString().toByteArray(Charsets.UTF_8)))
            tmp.renameTo(store)
        }
        _signedIn.value = m.keys
    }

    fun isSignedIn(p: Platform) = p.name in _signedIn.value

    private fun hasSession(all: String?, name: String) = all?.split(';')?.any {
        val kv = it.trim(); kv.startsWith("$name=") && kv.length > name.length + 1 && !kv.endsWith("=\"\"")
    } == true

    /** Called by LoginActivity after the site's page loads: captures the session if signed in. */
    fun captureFromWebView(site: LoginSite): Boolean {
        val cm = CookieManager.getInstance()
        val all = try { cm.getCookie(site.homeUrl) } catch (e: Exception) { null }
        if (!hasSession(all, site.sessionCookie)) return false
        val m = load().toMutableMap(); m[site.platform.name] = all!!; save(m)
        return true
    }

    /** Remove every WebView cookie so the session is kept only in the encrypted store. */
    fun wipeWebView() {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null); cm.flush()
    }

    fun signOut(p: Platform) {
        val m = load().toMutableMap(); m.remove(p.name); save(m)
    }

    fun signOutAll() { save(emptyMap()) }

    /** Cookie header for a host (for the short-link resolver), or null. */
    fun cookieHeaderFor(p: Platform): String? = load()[p.name]

    /**
     * Writes a temporary Netscape cookie file for one yt-dlp run (only for the site being downloaded),
     * or returns null when not signed in. Caller must delete it.
     */
    fun tempCookieFile(p: Platform, runId: String): File? {
        val site = site(p) ?: return null
        val all = load()[p.name] ?: return null
        val exp = System.currentTimeMillis() / 1000 + 30L * 86400
        val sb = StringBuilder("# Netscape HTTP Cookie File\n")
        val domains = buildList {
            add(site.domain)
            if (p == Platform.X) add(".twitter.com")
        }
        for (d in domains) for (part in all.split(';')) {
            val kv = part.trim(); val eq = kv.indexOf('=')
            if (eq <= 0) continue
            sb.append(d).append("\tTRUE\t/\tTRUE\t").append(exp).append('\t').append(kv.substring(0, eq)).append('\t').append(kv.substring(eq + 1)).append('\n')
        }
        val dir = File(context.noBackupFilesDir, "run").apply { mkdirs() }
        return File(dir, "c_$runId.txt").apply { writeText(sb.toString()) }
    }

    companion object {
        private const val TAG = "VFAccounts"
        private const val ALIAS = "videoflow_accounts_v1"
    }
}
