package com.arabicuniversal.tvapp.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.AccessType
import com.arabicuniversal.core.domain.model.Category
import com.arabicuniversal.core.presentation.AppViewModels
import com.arabicuniversal.core.presentation.SearchViewModel
import com.arabicuniversal.core.presentation.UiLabels
import com.arabicuniversal.tvapp.TvNavigator
import com.arabicuniversal.tvapp.ui.Gold
import com.arabicuniversal.tvapp.ui.PanelHigh
import com.arabicuniversal.tvapp.ui.ScreenPadding
import com.arabicuniversal.tvapp.ui.TextHigh
import com.arabicuniversal.tvapp.ui.TextMid
import com.arabicuniversal.tvapp.ui.TvChannelCard
import com.arabicuniversal.tvapp.ui.TvPill
import com.arabicuniversal.tvapp.ui.TvProviderCard
import com.arabicuniversal.tvapp.ui.isArabicUi
import java.util.Locale

/** Cycles null -> first -> … -> last -> null; D-pad friendly alternative to dropdowns. */
private fun <T> cycle(options: List<T>, current: T?): T? {
    val all = listOf<T?>(null) + options
    return all[(all.indexOf(current) + 1) % all.size]
}

@Composable
fun TvSearchScreen() {
    val vm: SearchViewModel = viewModel(factory = AppViewModels.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ar = isArabicUi()
    val locale = Locale.getDefault()
    val f = state.filter
    var fieldFocused by remember { mutableStateOf(false) }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(vm::setQuery)
        }
    }
    val voicePrompt = stringResource(R.string.voice_prompt)
    val voiceUnavailable = stringResource(R.string.voice_unavailable)
    val all = stringResource(R.string.filter_all)

    Column(Modifier.fillMaxSize().padding(top = 32.dp)) {
        Row(Modifier.padding(horizontal = ScreenPadding), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .background(PanelHigh, RoundedCornerShape(28.dp))
                    .border(2.dp, if (fieldFocused) Gold else PanelHigh, RoundedCornerShape(28.dp))
                    .padding(horizontal = 22.dp, vertical = 14.dp),
            ) {
                if (f.query.isEmpty()) Text(stringResource(R.string.search_hint), color = TextMid, fontSize = 18.sp)
                BasicTextField(
                    value = f.query,
                    onValueChange = vm::setQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = TextHigh, fontSize = 18.sp),
                    cursorBrush = SolidColor(Gold),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.onFocusChanged { fieldFocused = it.isFocused },
                )
            }
            Box(Modifier.width(12.dp))
            TvPill(
                stringResource(R.string.voice_search),
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (ar) "ar-SA" else locale.toLanguageTag())
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, voicePrompt)
                    try {
                        voice.launch(intent)
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, voiceUnavailable, Toast.LENGTH_SHORT).show()
                    }
                },
                leading = { Icon(Icons.Filled.Mic, null) },
            )
        }

        val categoryLabel = f.category?.let { stringResource(UiLabels.category(it)) } ?: all
        val accessLabel = when (f.access) {
            AccessType.FREE -> stringResource(R.string.free)
            AccessType.SUBSCRIPTION -> stringResource(R.string.subscription)
            null -> all
        }
        val providerLabel = state.allProviders.firstOrNull { it.id == f.providerId }?.title(ar) ?: all
        val filterCategory = stringResource(R.string.filter_category)
        val filterCountry = stringResource(R.string.filter_country)
        val filterLanguage = stringResource(R.string.filter_language)
        val filterProvider = stringResource(R.string.filter_provider)
        val filterAccess = stringResource(R.string.filter_access)
        val clear = stringResource(R.string.clear_filters)

        LazyRow(
            contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                TvPill("$filterCategory: $categoryLabel", { vm.setCategory(cycle(Category.entries, f.category)) }, selected = f.category != null)
            }
            item {
                TvPill(
                    "$filterCountry: ${f.country?.let { UiLabels.country(it, locale) } ?: all}",
                    { vm.setCountry(cycle(state.countries, f.country)) }, selected = f.country != null,
                )
            }
            item {
                TvPill(
                    "$filterLanguage: ${f.language?.let { UiLabels.language(it, locale) } ?: all}",
                    { vm.setLanguage(cycle(state.languages, f.language)) }, selected = f.language != null,
                )
            }
            item {
                TvPill(
                    "$filterProvider: $providerLabel",
                    { vm.setProvider(cycle(state.allProviders.map { it.id }, f.providerId)) }, selected = f.providerId != null,
                )
            }
            item {
                TvPill("$filterAccess: $accessLabel", { vm.setAccess(cycle(AccessType.entries, f.access)) }, selected = f.access != null)
            }
            item { TvPill(clear, { vm.clear() }) }
        }

        if (state.providers.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(state.providers.size) { i ->
                    val p = state.providers[i]
                    TvProviderCard(p) { TvNavigator.openProvider(context, p) }
                }
            }
        }

        if (state.results.isEmpty()) {
            Text(stringResource(R.string.no_results), color = TextMid, modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 24.dp))
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(240.dp),
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 12.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            items(state.results, key = { it.id }) { ch -> TvChannelCard(ch, onClick = { TvNavigator.openChannel(context, ch) }) }
        }
    }
}
