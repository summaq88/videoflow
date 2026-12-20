package com.videoflow.pro.work

import android.content.Context
import android.os.Build
import java.io.File

/**
 * App-wide diagnostic log (Settings → Diagnostic log): download steps, YouTube methods tried, network changes and
 * errors, with timestamps. Passwords, cookies, tokens and the local proxy key are removed before anything is written.
 */
object DiagLog {
    private val fmt = ThreadLocal.withInitial { java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US) }
    @Volatile private var dir: File? = null

    fun init(ctx: Context) { if (dir == null) dir = File(ctx.filesDir, "logs").apply { mkdirs() } }

    private fun file(): File? = dir?.let { File(it, "diagnostic.txt") }

    private val secrets = listOf(
        Regex("""(://)[^/\s:@]+:[^/\s@]+@""") to "$1***@",                                  // user:password@ in URLs (local proxy key)
        Regex("""(?i)(cookie|set-cookie|authorization|proxy-authorization)\s*[:=]\s*[^\n]+""") to "$1: ***",
        Regex("""(?i)\b(sessionid|auth_token|c_user|xs|ct0|sid|ssid|hsid|apisid|sapisid|__Secure-[\w-]+|LOGIN_INFO|token|access_token|password|passwd|pwd|sig|signature|key)=([^&\s;"]+)""") to "$1=***",
        Regex("""(?i)bearer\s+[A-Za-z0-9._~+/=-]+""") to "Bearer ***",
    )

    fun redact(s: String): String = secrets.fold(s) { acc, (re, rep) -> re.replace(acc, rep) }

    @Synchronized fun log(tag: String, text: String) {
        val f = file() ?: return
        try {
            if (f.length() > 400_000) f.writeText(f.readText().takeLast(200_000))
            f.appendText(fmt.get()!!.format(java.util.Date()) + " [" + tag + "] " + redact(text.trim()).take(600) + "\n")
        } catch (_: Exception) { }
    }

    fun read(ctx: Context): String {
        init(ctx)
        val head = "VideoFlow Pro ${com.videoflow.pro.BuildConfig.VERSION_NAME} (${com.videoflow.pro.BuildConfig.VERSION_CODE}) · " +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\n\n"
        return head + (file()?.takeIf { it.exists() }?.readText()?.takeLast(60_000) ?: "")
    }

    @Synchronized fun clear() { file()?.delete() }
}
