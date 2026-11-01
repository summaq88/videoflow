package com.arabicuniversal.tvapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import com.arabicuniversal.core.appContainer
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.tvapp.player.TvPlayerActivity
import com.arabicuniversal.tvapp.ui.TvApp
import com.arabicuniversal.tvapp.ui.TvTheme

class TvMainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TvTheme { TvApp() } }
    }
}

object TvNavigator {
    fun openChannel(context: Context, channel: Channel) {
        if (channel.isPlayableInApp) {
            context.startActivity(
                Intent(context, TvPlayerActivity::class.java).putExtra(TvPlayerActivity.EXTRA_CHANNEL_ID, channel.id),
            )
            return
        }
        val container = context.appContainer
        val provider = container.catalogRepository.catalog.value.provider(channel.providerId)
        if (!container.providerLauncher.open(channel, provider, isTv = true)) {
            // Many TVs have no browser: show where to watch instead of failing silently.
            Toast.makeText(context, channel.externalUrl ?: provider?.webUrl ?: channel.name, Toast.LENGTH_LONG).show()
        }
    }

    fun openProvider(context: Context, provider: Provider) {
        if (!context.appContainer.providerLauncher.open(provider, isTv = true)) {
            Toast.makeText(context, provider.webUrl, Toast.LENGTH_LONG).show()
        }
    }
}
