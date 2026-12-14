package com.videoflow.pro

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.videoflow.pro.core.Links
import com.videoflow.pro.ui.AppRoot
import com.videoflow.pro.ui.DlTab
import com.videoflow.pro.ui.MainViewModel
import com.videoflow.pro.ui.NavRequest
import com.videoflow.pro.ui.Screen
import com.videoflow.pro.ui.theme.VideoFlowTheme

@OptIn(ExperimentalComposeUiApi::class)
class MainActivity : AppCompatActivity() {
    private val vm: MainViewModel by viewModels()
    private val nav = mutableStateOf<NavRequest?>(null)
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Graph.init(this)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val s by vm.settings.collectAsState()
            VideoFlowTheme(s.theme, s.accent) {
                // Test tags double as resource ids so UI tests and shell scripts (uiautomator) can find controls.
                Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }, color = MaterialTheme.colorScheme.background) {
                    AppRoot(vm, nav.value)
                }
            }
        }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    /** "Share → VideoFlow" from YouTube, Instagram, TikTok…, links opened with VideoFlow, and notification taps. */
    private fun handle(intent: Intent?) {
        intent ?: return
        val shared = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        val link = Links.extract(shared)
        if (link != null) {
            nav.value = NavRequest(Screen.HOME)
            vm.setInput(link)
            vm.submit(link, fromShare = true)
            return
        }
        when (intent.getStringExtra(EXTRA_TAB)) {
            "downloads" -> nav.value = NavRequest(Screen.DOWNLOADS, DlTab.ACTIVE)
            "completed" -> nav.value = NavRequest(Screen.DOWNLOADS, DlTab.COMPLETED)
            "failed" -> nav.value = NavRequest(Screen.DOWNLOADS, DlTab.FAILED)
        }
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val EXTRA_ITEM = "item"
    }
}
