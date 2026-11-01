package com.arabicuniversal.tvapp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.AccessType
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.core.presentation.UiLabels

private val CardShape = RoundedCornerShape(12.dp)
val ScreenPadding = 48.dp

@Composable
fun TvTileArt(channel: Channel, modifier: Modifier = Modifier, monogramSize: Int = 34) {
    val ar = isArabicUi()
    val (start, end) = UiLabels.gradient(channel.categories)
    Box(modifier.background(Brush.linearGradient(listOf(Color(start), Color(end))))) {
        if (channel.logoUrl != null) {
            AsyncImage(
                model = channel.logoUrl, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(22.dp),
            )
        } else {
            Text(
                channel.monogram(ar),
                fontSize = monogramSize.sp,
                fontWeight = FontWeight.Black,
                color = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (channel.isLive && channel.isPlayableInApp) {
            TvBadge(stringResource(R.string.badge_live), LiveRed, Color.White, Modifier.align(Alignment.TopStart).padding(8.dp))
        }
        TvAccessBadge(channel.access, Modifier.align(Alignment.TopEnd).padding(8.dp))
        if (!channel.isPlayableInApp) {
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew, null, tint = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(18.dp),
            )
        }
    }
}

@Composable
fun TvChannelCard(channel: Channel, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = 240.dp) {
    val ar = isArabicUi()
    Column(modifier.width(width)) {
        Card(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            shape = CardDefaults.shape(CardShape),
            scale = CardDefaults.scale(focusedScale = 1.08f),
            border = CardDefaults.border(
                focusedBorder = Border(BorderStroke(3.dp, Gold), shape = CardShape),
            ),
        ) {
            TvTileArt(channel, Modifier.fillMaxSize())
        }
        Text(
            channel.title(ar),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp, start = 2.dp),
        )
    }
}

@Composable
fun TvChannelRow(title: String, channels: List<Channel>, onOpen: (Channel) -> Unit) {
    if (channels.isEmpty()) return
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 18.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(channels, key = { it.id }) { TvChannelCard(it, onClick = { onOpen(it) }) }
        }
    }
}

@Composable
fun TvProviderCard(provider: Provider, onClick: () -> Unit) {
    val ar = isArabicUi()
    Surface(
        onClick = onClick,
        modifier = Modifier.width(220.dp).height(110.dp),
        shape = ClickableSurfaceDefaults.shape(CardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = PanelHigh,
            focusedContainerColor = Gold,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(provider.title(ar), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(if (provider.access == AccessType.FREE) R.string.free else R.string.subscription),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
fun TvBadge(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = content,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(4.dp)).background(container).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun TvAccessBadge(access: AccessType, modifier: Modifier = Modifier) {
    if (access == AccessType.FREE) {
        TvBadge(stringResource(R.string.badge_free), Color.Black.copy(alpha = 0.55f), Color.White, modifier)
    } else {
        TvBadge(stringResource(R.string.badge_subscription), Gold, Color.Black, modifier)
    }
}

/** Focusable pill-style button used for filters and actions. */
@Composable
fun TvPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false, leading: (@Composable () -> Unit)? = null) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Gold.copy(alpha = 0.25f) else PanelHigh,
            contentColor = TextHigh,
            focusedContainerColor = Gold,
            focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                leading()
                Box(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
