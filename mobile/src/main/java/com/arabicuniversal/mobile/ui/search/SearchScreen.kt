package com.arabicuniversal.mobile.ui.search

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.AccessType
import com.arabicuniversal.core.domain.model.Category
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.core.presentation.SearchViewModel
import com.arabicuniversal.core.presentation.UiLabels
import com.arabicuniversal.mobile.ui.components.ChannelCard
import com.arabicuniversal.mobile.ui.components.ProviderChip
import com.arabicuniversal.mobile.ui.theme.isArabicUi
import java.util.Locale

@Composable
fun SearchScreen(vm: SearchViewModel, onOpen: (Channel) -> Unit, onOpenProvider: (Provider) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ar = isArabicUi()
    val locale = Locale.getDefault()
    val f = state.filter

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(vm::setQuery)
        }
    }
    val voicePrompt = stringResource(R.string.voice_prompt)
    val voiceUnavailable = stringResource(R.string.voice_unavailable)

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(
                value = f.query,
                onValueChange = vm::setQuery,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (f.query.isNotEmpty()) {
                        IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Filled.Clear, null) }
                    } else {
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                // Arabic first; recognisers fall back to the device language if unsupported.
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (ar) "ar-SA" else locale.toLanguageTag())
                                .putExtra(RecognizerIntent.EXTRA_PROMPT, voicePrompt)
                            try {
                                voice.launch(intent)
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, voiceUnavailable, Toast.LENGTH_SHORT).show()
                            }
                        }) { Icon(Icons.Filled.Mic, stringResource(R.string.voice_search)) }
                    }
                },
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FacetChip(
                        stringResource(R.string.filter_category), f.category,
                        Category.entries.map { it to stringResource(UiLabels.category(it)) }, vm::setCategory,
                    )
                }
                item {
                    FacetChip(
                        stringResource(R.string.filter_country), f.country,
                        state.countries.map { it to UiLabels.country(it, locale) }, vm::setCountry,
                    )
                }
                item {
                    FacetChip(
                        stringResource(R.string.filter_language), f.language,
                        state.languages.map { it to UiLabels.language(it, locale) }, vm::setLanguage,
                    )
                }
                item {
                    FacetChip(
                        stringResource(R.string.filter_provider), f.providerId,
                        state.allProviders.map { it.id to it.title(ar) }, vm::setProvider,
                    )
                }
                item {
                    FacetChip(
                        stringResource(R.string.filter_access), f.access,
                        listOf(AccessType.FREE to stringResource(R.string.free), AccessType.SUBSCRIPTION to stringResource(R.string.subscription)),
                        vm::setAccess,
                    )
                }
            }
        }
        if (state.providers.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.providers, key = { it.id }) { ProviderChip(it) { onOpenProvider(it) } }
                }
            }
        }
        if (state.results.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.padding(vertical = 40.dp)) {
                    Text(stringResource(R.string.no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(state.results, key = { it.id }) { ChannelCard(it, onClick = { onOpen(it) }, modifier = Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun <T> FacetChip(label: String, value: T?, options: List<Pair<T, String>>, onSelect: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == value }?.second
    Column {
        FilterChip(
            selected = value != null,
            onClick = { open = true },
            label = { Text(selectedLabel ?: label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.filter_all)) }, onClick = { onSelect(null); open = false })
            options.forEach { (key, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { onSelect(key); open = false })
            }
        }
    }
}
