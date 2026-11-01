package com.arabicuniversal.mobile.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.presentation.LibraryViewModel
import com.arabicuniversal.mobile.ui.components.ChannelCard

@Composable
fun LibraryScreen(vm: LibraryViewModel, onOpen: (Channel) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val favoritesTitle = stringResource(R.string.favorites)
    val recentsTitle = stringResource(R.string.recently_watched)
    val emptyFavorites = stringResource(R.string.empty_favorites)
    val emptyRecents = stringResource(R.string.empty_recents)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        header(favoritesTitle)
        if (state.favorites.isEmpty()) empty(emptyFavorites)
        items(state.favorites, key = { "fav-${it.id}" }) { ChannelCard(it, { onOpen(it) }, Modifier.fillMaxWidth()) }

        header(recentsTitle)
        if (state.recents.isEmpty()) empty(emptyRecents)
        items(state.recents, key = { "rec-${it.id}" }) { ChannelCard(it, { onOpen(it) }, Modifier.fillMaxWidth()) }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.header(text: String) =
    item(span = { GridItemSpan(maxLineSpan) }) {
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
    }

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.empty(text: String) =
    item(span = { GridItemSpan(maxLineSpan) }) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
