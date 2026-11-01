package com.arabicuniversal.tvapp.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.arabicuniversal.core.R
import com.arabicuniversal.tvapp.ui.screens.TvGuideScreen
import com.arabicuniversal.tvapp.ui.screens.TvHomeScreen
import com.arabicuniversal.tvapp.ui.screens.TvLibraryScreen
import com.arabicuniversal.tvapp.ui.screens.TvSearchScreen
import com.arabicuniversal.tvapp.ui.screens.TvSettingsScreen
import com.arabicuniversal.tvapp.ui.screens.TvSportsScreen

enum class TvSection(@StringRes val label: Int, val icon: ImageVector) {
    Home(R.string.nav_home, Icons.Filled.Home),
    Guide(R.string.nav_guide, Icons.Filled.DateRange),
    Search(R.string.nav_search, Icons.Filled.Search),
    Sports(R.string.nav_sports, Icons.Filled.SportsSoccer),
    Library(R.string.nav_library, Icons.Filled.VideoLibrary),
    Settings(R.string.nav_settings, Icons.Filled.Settings),
}

@Composable
fun TvApp() {
    var section by rememberSaveable { mutableStateOf(TvSection.Home) }

    Surface(Modifier.fillMaxSize(), colors = SurfaceDefaults.colors(containerColor = Ink)) {
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.width(220.dp).fillMaxHeight().padding(vertical = 32.dp, horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "Arabic Universal",
                    color = Gold,
                    fontWeight = FontWeight.Black,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 12.dp, bottom = 24.dp),
                )
                TvSection.entries.forEach { s ->
                    RailItem(s, selected = s == section) { section = s }
                }
                Spacer(Modifier.height(16.dp))
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (section) {
                    TvSection.Home -> TvHomeScreen()
                    TvSection.Guide -> TvGuideScreen()
                    TvSection.Search -> TvSearchScreen()
                    TvSection.Sports -> TvSportsScreen()
                    TvSection.Library -> TvLibraryScreen()
                    TvSection.Settings -> TvSettingsScreen()
                }
            }
        }
    }
}

@Composable
private fun RailItem(section: TvSection, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) PanelHigh else Color.Transparent,
            contentColor = if (selected) Gold else TextMid,
            focusedContainerColor = Gold,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(section.icon, null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(section.label), style = MaterialTheme.typography.titleSmall)
        }
    }
}
