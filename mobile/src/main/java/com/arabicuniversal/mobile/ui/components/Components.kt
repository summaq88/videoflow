package com.arabicuniversal.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import coil.compose.AsyncImage
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.AccessType
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.core.presentation.UiLabels
import com.arabicuniversal.mobile.ui.theme.Gold
import com.arabicuniversal.mobile.ui.theme.LiveRed
import com.arabicuniversal.mobile.ui.theme.isArabicUi

private val TileShape = RoundedCornerShape(12.dp)

@Composable
fun ChannelTileArt(channel: Channel, modifier: Modifier = Modifier, monogramSize: Int = 28) {
    val ar = isArabicUi()
    val (start, end) = UiLabels.gradient(channel.categories)
    Box(
        modifier
            .clip(TileShape)
            .background(Brush.linearGradient(listOf(Color(start), Color(end)))),
    ) {
        if (channel.logoUrl != null) {
            AsyncImage(
                model = channel.logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(18.dp),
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
        Row(Modifier.align(Alignment.TopStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (channel.isLive && channel.isPlayableInApp) Badge(stringResource(R.string.badge_live), LiveRed, Color.White)
        }
        AccessBadge(channel.access, Modifier.align(Alignment.TopEnd).padding(6.dp))
        if (!channel.isPlayableInApp) {
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew, null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(16.dp),
            )
        }
    }
}

@Composable
fun ChannelCard(
    channel: Channel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 168.dp,
) {
    val ar = isArabicUi()
    Column(modifier.width(width).clip(TileShape).clickable(onClick = onClick)) {
        ChannelTileArt(channel, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Text(
            channel.title(ar),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
fun Badge(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = content,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(container)
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

@Composable
fun AccessBadge(access: AccessType, modifier: Modifier = Modifier) {
    if (access == AccessType.FREE) {
        Badge(stringResource(R.string.badge_free), Color.Black.copy(alpha = 0.55f), Color.White, modifier)
    } else {
        Badge(stringResource(R.string.badge_subscription), Gold, Color.Black, modifier)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp),
    )
}

@Composable
fun ChannelRow(title: String, channels: List<Channel>, onOpen: (Channel) -> Unit) {
    if (channels.isEmpty()) return
    SectionTitle(title)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(channels, key = { it.id }) { ChannelCard(it, onClick = { onOpen(it) }) }
    }
}

@Composable
fun ProviderChip(provider: Provider, onClick: () -> Unit) {
    val ar = isArabicUi()
    Column(
        Modifier
            .width(150.dp)
            .clip(TileShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(Gold),
            contentAlignment = Alignment.Center,
        ) {
            Text(provider.name.take(1), color = Color.Black, fontWeight = FontWeight.Black)
        }
        Text(
            provider.title(ar),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp),
        )
        Text(
            stringResource(if (provider.access == AccessType.FREE) R.string.free else R.string.subscription),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
