package com.videoflow.pro.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.videoflow.pro.Graph
import com.videoflow.pro.LoginActivity
import com.videoflow.pro.R
import com.videoflow.pro.core.Platform

@Composable
fun AccountsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val signedIn by Graph.accounts.signedIn.collectAsState()
    var confirmOut by remember { mutableStateOf<Platform?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Text(stringResource(R.string.accounts), style = MaterialTheme.typography.headlineSmall)
        }
        Centered(720.dp) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.accounts_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Graph.accounts.sites.forEach { site ->
                        val on = site.platform.name in signedIn
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            PlatformBadge(site.platform, 32.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(site.platform.label, style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(if (on) R.string.signed_in else R.string.not_signed_in), style = MaterialTheme.typography.bodySmall,
                                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (on) OutlinedButton(onClick = { confirmOut = site.platform }) { Text(stringResource(R.string.sign_out)) }
                            else FilledTonalButton(onClick = {
                                launcher.launch(Intent(ctx, LoginActivity::class.java).putExtra(LoginActivity.EXTRA_PLATFORM, site.platform.name))
                            }) { Text(stringResource(R.string.sign_in)) }
                        }
                    }
                }
                Card(Modifier.padding(top = 16.dp, bottom = 24.dp), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.accounts_security_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.accounts_security), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                        Text(stringResource(R.string.accounts_youtube), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
    }
    confirmOut?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmOut = null },
            title = { Text(stringResource(R.string.sign_out) + " · " + p.label) },
            text = { Text(stringResource(R.string.sign_out_text)) },
            confirmButton = { TextButton(onClick = { Graph.accounts.signOut(p); confirmOut = null }) { Text(stringResource(R.string.sign_out)) } },
            dismissButton = { TextButton(onClick = { confirmOut = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
