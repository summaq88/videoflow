package com.arabicuniversal.mobile

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.arabicuniversal.core.appContainer
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.mobile.player.PlayerActivity
import com.arabicuniversal.mobile.ui.MobileApp
import com.arabicuniversal.mobile.ui.theme.AutTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { AutTheme { MobileApp() } }
    }
}

/** Single place that decides: play in-app (free/licensed) or hand off to the official provider app. */
object Navigator {
    fun openChannel(context: Context, channel: Channel) {
        if (channel.isPlayableInApp) {
            context.startActivity(
                Intent(context, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_CHANNEL_ID, channel.id),
            )
        } else {
            val container = context.appContainer
            val provider = container.catalogRepository.catalog.value.provider(channel.providerId)
            if (!container.providerLauncher.open(channel, provider, isTv = false)) {
                Toast.makeText(context, channel.externalUrl ?: provider?.webUrl ?: "", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun openProvider(context: Context, provider: Provider) {
        context.appContainer.providerLauncher.open(provider, isTv = false)
    }
}
