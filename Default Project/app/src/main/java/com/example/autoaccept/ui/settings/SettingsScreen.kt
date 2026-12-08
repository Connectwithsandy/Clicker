package com.example.autoaccept.ui.settings

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.autoaccept.data.AppSettings
import com.example.autoaccept.ui.MainViewModel
import kotlin.math.roundToLong

/**
 * Settings screen:
 * - Custom keyword list (one per line). Default: "Accept".
 * - Cooldown time slider.
 * - Whitelisted apps (empty = allow all). Add from installed apps or manually.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    // Local editable copies of settings fields.
    var keywordsText by remember { mutableStateOf(settings.keywords.joinToString("\n")) }
    var cooldownMs by remember { mutableFloatStateOf(settings.cooldownMs.toFloat()) }
    var manualPackage by remember { mutableStateOf("") }
    var showAppPicker by remember { mutableStateOf(false) }

    // When settings load/change from DataStore, sync the local fields.
    LaunchedEffect(settings.keywords) {
        keywordsText = settings.keywords.joinToString("\n")
    }
    LaunchedEffect(settings.cooldownMs) {
        cooldownMs = settings.cooldownMs.toFloat()
    }

    // Build a list of launchable apps for the picker dialog.
    val installedApps = remember {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_DEFAULT_ONLY)
        resolveInfos
            .map { info ->
                val label = info.loadLabel(pm).toString()
                val pkg = info.activityInfo.packageName
                AppInfo(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // --- Keywords ---
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Keywords (buttons to click)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "One keyword per line. Matching is exact and case-insensitive. " +
                            "Default is \"Accept\". Buttons containing Reject/Decline/Cancel/Deny/Ignore are never clicked.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = keywordsText,
                        onValueChange = { keywordsText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Keywords") },
                        minLines = 3,
                        maxLines = 6
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = { viewModel.saveKeywords(keywordsText) }) {
                        Text("Save keywords")
                    }
                }
            }

            // --- Cooldown ---
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Cooldown between clicks",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Prevents repeated or accidental taps. Current: ${cooldownMs.roundToLong()} ms",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Slider(
                        value = cooldownMs,
                        onValueChange = { cooldownMs = it },
                        valueRange = AppSettings.MIN_COOLDOWN_MS.toFloat()..AppSettings.MAX_COOLDOWN_MS.toFloat(),
                        steps = 19 // 0.5s increments across 0..10000ms
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("0 ms", style = MaterialTheme.typography.labelSmall)
                        Text("10000 ms", style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = { viewModel.saveCooldownMs(cooldownMs.roundToLong()) }) {
                        Text("Save cooldown")
                    }
                }
            }

            // --- Whitelist ---
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Allowed apps (whitelist)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (settings.whitelistedPackages.isEmpty())
                            "Whitelist is empty: AutoAccept is allowed to act in ALL apps. " +
                                "Add apps below to restrict it."
                        else
                            "AutoAccept will only act in the apps listed below.",
                        style = MaterialTheme.typography.bodySmall
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Manual package entry
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = manualPackage,
                            onValueChange = { manualPackage = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("Package name") },
                            singleLine = true,
                            placeholder = { Text("com.example.app") }
                        )
                        IconButton(
                            onClick = {
                                if (manualPackage.isNotBlank()) {
                                    viewModel.addWhitelistPackage(manualPackage)
                                    manualPackage = ""
                                }
                            }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add package")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(onClick = { showAppPicker = true }) {
                        Text("Pick from installed apps")
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(8.dp))

                    if (settings.whitelistedPackages.isEmpty()) {
                        Text(
                            text = "No apps whitelisted (all apps allowed).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        settings.whitelistedPackages.sorted().forEach { pkg ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = pkg,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                IconButton(onClick = { viewModel.removeWhitelistPackage(pkg) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Remove $pkg",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // App picker dialog
    if (showAppPicker) {
        AppPickerDialog(
            apps = installedApps,
            alreadyWhitelisted = settings.whitelistedPackages,
            onDismiss = { showAppPicker = false },
            onAppSelected = { pkg ->
                viewModel.addWhitelistPackage(pkg)
                showAppPicker = false
            }
        )
    }
}

/** Simple holder for an installed app entry. */
private data class AppInfo(val label: String, val packageName: String)

/**
 * Dialog that lists launchable installed apps so the user can add one to the whitelist.
 */
@Composable
private fun AppPickerDialog(
    apps: List<AppInfo>,
    alreadyWhitelisted: Set<String>,
    onDismiss: () -> Unit,
    onAppSelected: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select an app") },
        text = {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                items(apps) { app ->
                    val isAdded = app.packageName in alreadyWhitelisted
                    TextButton(
                        onClick = { if (!isAdded) onAppSelected(app.packageName) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isAdded
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (isAdded) "${app.label} (added)" else app.label,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
