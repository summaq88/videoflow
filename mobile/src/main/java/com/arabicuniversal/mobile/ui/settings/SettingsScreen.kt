package com.arabicuniversal.mobile.ui.settings

import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.arabicuniversal.core.R
import com.arabicuniversal.mobile.BuildConfig

@Composable
fun SettingsScreen(onClearHistory: () -> Unit, onRefreshCatalog: () -> Unit) {
    val context = LocalContext.current
    val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val cleared = stringResource(R.string.history_cleared)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        Text(stringResource(R.string.language), style = MaterialTheme.typography.titleLarge)
        listOf(
            "" to stringResource(R.string.lang_system),
            "ar" to stringResource(R.string.lang_ar),
            "en" to stringResource(R.string.lang_en),
        ).forEach { (tag, label) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = current.startsWith(tag) && (tag.isNotEmpty() || current.isEmpty()),
                    onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
                )
                Text(label)
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        OutlinedButton(onClick = {
            onClearHistory()
            Toast.makeText(context, cleared, Toast.LENGTH_SHORT).show()
        }) { Text(stringResource(R.string.clear_history)) }
        OutlinedButton(onClick = onRefreshCatalog, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.refresh_catalog))
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Text(stringResource(R.string.about), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.legal_notice),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            stringResource(R.string.version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
