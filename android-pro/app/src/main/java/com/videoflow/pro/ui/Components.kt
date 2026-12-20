package com.videoflow.pro.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.videoflow.pro.Graph
import com.videoflow.pro.R
import com.videoflow.pro.core.ErrorKind
import com.videoflow.pro.core.Platform
import com.videoflow.pro.ui.theme.LocalBrand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A few Material icons not in material-icons-core, drawn from their official path data. */
object VfIcons {
    private fun icon(name: String, path: String, autoMirror: Boolean = false) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror)
            .addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build()

    val Download = icon("download", "M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z")
    val Pause = icon("pause", "M6 19h4V5H6v14zm8-14v14h4V5h-4z")
    val Folder = icon("folder", "M10 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z")
    val Paste = icon("paste", "M19 2h-4.18C14.4.84 13.3 0 12 0c-1.3 0-2.4.84-2.82 2H5c-1.1 0-2 .9-2 2v16c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-7 0c.55 0 1 .45 1 1s-.45 1-1 1-1-.45-1-1 .45-1 1-1zm7 18H5V4h2v3h10V4h2v16z")
    val Link = icon("link", "M3.9 12c0-1.71 1.39-3.1 3.1-3.1h4V7H7c-2.76 0-5 2.24-5 5s2.24 5 5 5h4v-1.9H7c-1.71 0-3.1-1.39-3.1-3.1zM8 13h8v-2H8v2zm9-6h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 3.1-3.1 3.1h-4V17h4c2.76 0 5-2.24 5-5s-2.24-5-5-5z")
    val Close = icon("close", "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z")
}

@Composable
fun Logo(size: Dp = 44.dp, withName: Boolean = true) {
    val brand = LocalBrand.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(brand.brush), contentAlignment = Alignment.Center) {
            Icon(VfIcons.Download, null, tint = Color.White, modifier = Modifier.size(size * 0.56f))
        }
        if (withName) {
            Spacer(Modifier.width(10.dp))
            Text("VideoFlow", style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold))
        }
    }
}

/** Large rounded gradient button. */
@Composable
fun GradientButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false, icon: ImageVector? = null) {
    val brand = LocalBrand.current
    val alpha by animateFloatAsState(if (enabled) 1f else 0.5f, label = "a")
    Surface(
        onClick = onClick, enabled = enabled && !loading, shape = RoundedCornerShape(22.dp), color = Color.Transparent,
        modifier = modifier.height(60.dp),
    ) {
        Box(Modifier.fillMaxSize().background(brand.hBrush, alpha = alpha), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                if (loading) CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                else if (icon != null) Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
fun PlatformBadge(p: Platform, size: Dp = 22.dp) {
    val c = Color(p.color)
    Box(Modifier.size(size).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
        Text(
            when (p) { Platform.YOUTUBE -> "▶"; Platform.X -> "𝕏"; Platform.DIRECT -> "↓"; Platform.OTHER -> "◆"; else -> p.label.take(1) },
            color = if (p == Platform.TIKTOK || p == Platform.SNAPCHAT) Color.Black else Color.White,
            fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Bold, maxLines = 1,
        )
    }
}

@Composable
fun PlatformChip(p: Platform) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlatformBadge(p, 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(p.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Thumbnail from the local cache, with a gradient placeholder. */
@Composable
fun Thumb(path: String?, platform: Platform, modifier: Modifier = Modifier, audio: Boolean = false) {
    var bmp by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path) {
        bmp = withContext(Dispatchers.IO) { Graph.thumbs.decode(path)?.asImageBitmap() }
    }
    val brand = LocalBrand.current
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(brand.brush), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Text(if (audio) "♪" else "▶", color = Color.White.copy(alpha = 0.9f), fontSize = 22.sp)
        Box(Modifier.align(Alignment.BottomStart).padding(5.dp)) { PlatformBadge(platform, 18.dp) }
    }
}

@Composable
fun errorText(kind: ErrorKind, platform: Platform?): String = when (kind) {
    ErrorKind.PRIVATE -> stringResource(R.string.e_private)
    ErrorKind.MEMBERS_ONLY -> stringResource(R.string.e_members)
    ErrorKind.LOGIN_REQUIRED -> if (platform?.loginSite == true) stringResource(R.string.e_login_site, platform.label) else stringResource(R.string.e_login)
    ErrorKind.AGE_RESTRICTED -> if (platform?.loginSite == true) stringResource(R.string.e_age_site, platform.label) else stringResource(R.string.e_age)
    ErrorKind.BOT_CHECK -> stringResource(R.string.e_bot)
    ErrorKind.DRM -> stringResource(R.string.e_drm)
    ErrorKind.LIVE -> stringResource(R.string.e_live)
    ErrorKind.UNSUPPORTED -> stringResource(R.string.e_unsupported)
    ErrorKind.NOT_FOUND -> stringResource(R.string.e_not_found)
    ErrorKind.RATE_LIMITED -> stringResource(R.string.e_rate)
    ErrorKind.GEO_BLOCKED -> stringResource(R.string.e_geo)
    ErrorKind.IP_BLOCKED -> stringResource(R.string.e_ip)
    ErrorKind.FORBIDDEN_403 -> stringResource(R.string.e_403)
    ErrorKind.NETWORK -> stringResource(R.string.e_network)
    ErrorKind.NO_ALLOWED_NETWORK -> stringResource(R.string.e_no_network)
    ErrorKind.STORAGE -> stringResource(R.string.e_storage)
    ErrorKind.ENGINE -> stringResource(R.string.e_engine)
    ErrorKind.TIMEOUT -> stringResource(R.string.e_timeout)
    ErrorKind.NO_MOBILE_DATA -> stringResource(R.string.e_no_mobile)
    ErrorKind.UNKNOWN -> stringResource(R.string.e_unknown)
}

/** Keeps content readable on tablets: centered column with a max width. */
@Composable
fun Centered(maxWidth: Dp = 720.dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthInMax(maxWidth).fillMaxWidth()) { content() }
    }
}

fun Modifier.widthInMax(max: Dp) = this.widthIn(max = max)
