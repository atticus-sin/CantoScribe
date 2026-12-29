package com.cantoscribe.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cantoscribe.app.BuildConfig
import com.cantoscribe.app.data.UserSettings
import com.cantoscribe.app.model.LanguageMode
import com.cantoscribe.app.model.ScriptMode
import com.cantoscribe.app.ui.AppUpdateUiState
import com.cantoscribe.app.ui.components.ConnectedChoiceRow
import com.cantoscribe.app.ui.components.Formatters
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    audioCacheBytes: Long,
    updateState: AppUpdateUiState,
    onLanguageModeChange: (LanguageMode) -> Unit,
    onScriptModeChange: (ScriptMode) -> Unit,
    onEnablePunctuationChange: (Boolean) -> Unit,
    onAutoCopyChange: (Boolean) -> Unit,
    onShowTimestampsChange: (Boolean) -> Unit,
    onSaveHistoryChange: (Boolean) -> Unit,
    onNumThreadsChange: (Int) -> Unit,
    onAutoUnloadMinutesChange: (Int) -> Unit,
    onCheckUpdatesOnStartupChange: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onShowUpdatePrompt: () -> Unit,
    onUnloadModelsNow: () -> Unit,
    onClearAudioCache: () -> Unit,
    onClearAllHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showClearHistoryConfirm by remember { mutableStateOf(false) }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Delete all transcripts?") },
            text = { Text("This removes all saved transcript history and cached voice message audio files from this phone.") },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllHistory()
                        showClearHistoryConfirm = false
                        Toast.makeText(context, "History cleared", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Language Recognition — Connected Material 3 Expressive ToggleButton group
        item(key = "lang_section") {
            SectionCard(title = "Language Recognition") {
                ConnectedChoiceRow(
                    items = LanguageMode.entries,
                    selectedItem = settings.languageMode,
                    labelFor = {
                        when (it) {
                            LanguageMode.AUTO -> "Auto"
                            LanguageMode.CANTONESE -> "廣東話"
                            LanguageMode.ENGLISH -> "English"
                        }
                    },
                    onSelect = onLanguageModeChange,
                )
                Text(
                    text = settings.languageMode.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        // Output Script — Connected Material 3 Expressive ToggleButton group
        item(key = "script_section") {
            SectionCard(title = "Cantonese Output Formatting") {
                ConnectedChoiceRow(
                    items = ScriptMode.entries,
                    selectedItem = settings.scriptMode,
                    labelFor = {
                        when (it) {
                            ScriptMode.HK_TRADITIONAL -> "繁體 (香港)"
                            ScriptMode.SIMPLIFIED -> "簡體"
                        }
                    },
                    onSelect = onScriptModeChange,
                )
                Text(
                    text = settings.scriptMode.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                ToggleRow(
                    title = "Restore punctuation (SenseVoice)",
                    subtitle = "Uses local ZH/EN CT-Transformer to punctuate SenseVoice Cantonese output",
                    checked = settings.enablePunctuation,
                    onCheckedChange = onEnablePunctuationChange,
                )
            }
        }

        // Share Overlay Behavior
        item(key = "workflow_section") {
            SectionCard(title = "Share Overlay & History") {
                ToggleRow(
                    title = "Auto-copy transcript to clipboard",
                    subtitle = "Automatically copies text once a shared voice note finishes transcribing",
                    checked = settings.autoCopyClipboard,
                    onCheckedChange = onAutoCopyChange,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                ToggleRow(
                    title = "Show segment timestamps by default",
                    subtitle = "Display [00:00] timestamps on multi-segment voice messages",
                    checked = settings.showTimestamps,
                    onCheckedChange = onShowTimestampsChange,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                ToggleRow(
                    title = "Save shared voice notes to History",
                    subtitle = "Turn off for ephemeral-only overlay transcriptions",
                    checked = settings.saveHistory,
                    onCheckedChange = onSaveHistoryChange,
                )
            }
        }

        // Pixel Tensor G6 / RAM Tuning
        item(key = "hw_section") {
            SectionCard(title = "On-Device Hardware Tuning") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("ONNX CPU Threads", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${settings.numThreads} threads",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = "4 threads is optimal on Tensor G6 (Pixel 11 Pro XL) for speed without throttling.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = settings.numThreads.toFloat(),
                        onValueChange = { onNumThreadsChange(it.roundToInt()) },
                        valueRange = 1f..8f,
                        steps = 6,
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                Text("Auto-unload AI weights from RAM", style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = "Frees memory (especially for Qwen3-ASR 1.7B) when idle.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                ConnectedChoiceRow(
                    items = listOf(0, 1, 2, 5),
                    selectedItem = settings.autoUnloadMinutes,
                    labelFor = { mins -> if (mins == 0) "Off" else "${mins}m" },
                    onSelect = onAutoUnloadMinutesChange,
                    tonal = true,
                )

                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        onUnloadModelsNow()
                        Toast.makeText(context, "Unloaded AI weights from RAM", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Unload Model from RAM Now")
                }
            }
        }

        // Storage Management
        item(key = "storage_section") {
            SectionCard(title = "Privacy & Storage") {
                Text(
                    text = "Cached voice note audio: ${Formatters.formatBytes(audioCacheBytes)}. All processing happens locally on your phone; audio never leaves this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            onClearAudioCache()
                            Toast.makeText(context, "Cleared cached audio files", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Clear Audio Cache")
                    }
                    OutlinedButton(
                        onClick = { showClearHistoryConfirm = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Clear History", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // App Updates via GitHub Releases
        item(key = "updates_section") {
            SectionCard(title = "App Updates") {
                Text(
                    text = "Installed version: v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                updateState.statusMessage?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (updateState.availableUpdate != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                ToggleRow(
                    title = "Check GitHub for updates on launch",
                    subtitle = "Queries atticus-sin/CantoScribe releases when opening the app",
                    checked = settings.checkUpdatesOnStartup,
                    onCheckedChange = onCheckUpdatesOnStartupChange,
                )

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (updateState.availableUpdate != null) {
                        Button(
                            onClick = onShowUpdatePrompt,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Upgrade to ${updateState.availableUpdate.tagName}")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onCheckForUpdates,
                            enabled = !updateState.isChecking,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (updateState.isChecking) {
                                ContainedLoadingIndicator(modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Checking…")
                            } else {
                                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Check for Updates")
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    OutlinedCard(
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            thumbContent = if (checked) {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                }
            } else {
                null
            },
        )
    }
}
