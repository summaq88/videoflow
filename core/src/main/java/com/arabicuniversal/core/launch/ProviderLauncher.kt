package com.arabicuniversal.core.launch

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Provider

/**
 * Hands subscription content to the provider's official app (which handles sign-in, entitlement and
 * DRM). Order: installed official app -> official web/app link -> Play Store listing.
 */
class ProviderLauncher(private val context: Context) {

    fun open(provider: Provider?, url: String? = null, isTv: Boolean = false): Boolean {
        val packages = listOfNotNull(
            if (isTv) provider?.tvPackage else null,
            provider?.androidPackage,
        )
        for (pkg in packages) {
            val pm = context.packageManager
            val launch = if (isTv) pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            else pm.getLaunchIntentForPackage(pkg)
            if (launch != null && start(launch)) return true
        }
        val target = url ?: provider?.webUrl
        if (target != null && start(Intent(Intent.ACTION_VIEW, Uri.parse(target)))) return true
        packages.firstOrNull()?.let { pkg ->
            if (start(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))) return true
        }
        return false
    }

    fun open(channel: Channel, provider: Provider?, isTv: Boolean = false): Boolean =
        open(provider, channel.externalUrl, isTv)

    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
