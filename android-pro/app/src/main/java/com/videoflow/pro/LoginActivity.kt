package com.videoflow.pro

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.videoflow.pro.core.Platform
import com.videoflow.pro.ui.theme.VideoFlowTheme

/**
 * Shows the site's own official sign-in page. The user types the password into the website itself;
 * VideoFlow never sees or stores it. Once the site sets its session cookie, the session is moved into the
 * Keystore-encrypted store and the WebView's cookies are wiped.
 */
class LoginActivity : AppCompatActivity() {
    private var web: WebView? = null
    private var done = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Graph.init(this)
        enableEdgeToEdge()
        val platform = Platform.of(intent.getStringExtra(EXTRA_PLATFORM))
        val site = Graph.accounts.site(platform) ?: run { finish(); return }
        // Start from a clean browser state for this sign-in.
        Graph.accounts.wipeWebView()
        CookieManager.getInstance().setAcceptCookie(true)

        setContent {
            val s by Graph.settings.flow.collectAsState(initial = com.videoflow.pro.data.AppSettings())
            VideoFlowTheme(s.theme, s.accent) {
                Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.sign_in_to, platform.label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { finishLogin(site) }) { Text(stringResource(R.string.done)) }
                        }
                        AndroidView(factory = { c ->
                            WebView(c).also { w ->
                                web = w
                                w.settings.javaScriptEnabled = true
                                w.settings.domStorageEnabled = true
                                w.settings.userAgentString = w.settings.userAgentString.replace("; wv", "")
                                CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
                                w.webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                        // Only http(s) pages inside the sign-in window.
                                        return request.url.scheme != "https" && request.url.scheme != "http"
                                    }
                                    override fun onPageFinished(view: WebView, url: String) {
                                        if (Graph.accounts.captureFromWebView(site)) finishLogin(site)
                                    }
                                }
                                w.loadUrl(site.loginUrl)
                            }
                        }, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    private fun finishLogin(site: com.videoflow.pro.engine.LoginSite) {
        if (done) return
        done = true
        val ok = Graph.accounts.captureFromWebView(site) || Graph.accounts.isSignedIn(site.platform)
        Graph.accounts.wipeWebView()
        Toast.makeText(this, if (ok) getString(R.string.signed_in_ok, site.platform.label) else getString(R.string.not_signed_in), Toast.LENGTH_SHORT).show()
        setResult(RESULT_OK)
        finish()
    }

    override fun onDestroy() {
        web?.destroy(); web = null
        super.onDestroy()
    }

    companion object { const val EXTRA_PLATFORM = "platform" }
}
