package com.arabicuniversal.tvapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.Program
import com.arabicuniversal.core.presentation.AppViewModels
import com.arabicuniversal.core.presentation.GuideViewModel
import com.arabicuniversal.tvapp.TvNavigator
import com.arabicuniversal.tvapp.ui.Gold
import com.arabicuniversal.tvapp.ui.Panel
import com.arabicuniversal.tvapp.ui.PanelHigh
import com.arabicuniversal.tvapp.ui.ScreenPadding
import com.arabicuniversal.tvapp.ui.TextMid
import com.arabicuniversal.tvapp.ui.TvTileArt
import com.arabicuniversal.tvapp.ui.isArabicUi
import java.text.DateFormat
import java.util.Date

private const val DP_PER_MINUTE = 5

@Composable
fun TvGuideScreen() {
    val vm: GuideViewModel = viewModel(factory = AppViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ar = isArabicUi()
    val now = System.currentTimeMillis()
    val timeFormat = DateFormat.getTimeInstance(DateFormat.SHORT)

    Column(Modifier.fillMaxSize().padding(top = 32.dp)) {
        Text(
            stringResource(R.string.nav_guide),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = ScreenPadding),
        )
        LazyColumn(
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 16.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(state.rows, key = { it.channel.id }) { row ->
                Row(Modifier.height(84.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = { TvNavigator.openChannel(context, row.channel) },
                        modifier = Modifier.width(220.dp).fillMaxHeight(),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(containerColor = PanelHigh, focusedContainerColor = Gold, focusedContentColor = Color.Black),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TvTileArt(row.channel, Modifier.width(84.dp).fillMaxHeight(), monogramSize = 20)
                            Text(
                                row.channel.title(ar),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp),
                            )
                        }
                    }
                    LazyRow(
                        contentPadding = PaddingValues(start = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        items(row.programs, key = { it.startMillis }) { program ->
                            ProgramCell(program, now, timeFormat) { TvNavigator.openChannel(context, row.channel) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgramCell(program: Program, now: Long, format: DateFormat, onClick: () -> Unit) {
    val minutes = ((program.endMillis - program.startMillis) / 60_000L).toInt()
    val onAir = program.isOnAt(now)
    Surface(
        onClick = onClick,
        modifier = Modifier.width((minutes * DP_PER_MINUTE).coerceAtLeast(150).dp).fillMaxHeight(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (onAir) Gold.copy(alpha = 0.22f) else Panel,
            focusedContainerColor = Gold,
            focusedContentColor = Color.Black,
        ),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "${format.format(Date(program.startMillis))} – ${format.format(Date(program.endMillis))}",
                style = MaterialTheme.typography.labelSmall,
                color = if (onAir) Gold else TextMid,
            )
            Text(program.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onAir) {
            Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth(program.progress(now)).height(3.dp).background(Gold),
            )
        }
    }
}
