package com.cantoscribe.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cantoscribe.app.model.AsrModelSpec
import com.cantoscribe.app.model.DownloadPhase
import com.cantoscribe.app.model.ModelDownloadState
import com.cantoscribe.app.model.PunctuationModelSpec
import com.cantoscribe.app.ui.components.Formatters

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModelsScreen(
    selectedModel: AsrModelSpec,
    installedIds: Set<String>,
    downloads: Map<String, ModelDownloadState>,
    totalModelsBytes: Long,
    onSelectModel: (AsrModelSpec) -> Unit,
    onDownloadModel: (AsrModelSpec) -> Unit,
    onDeleteModel: (AsrModelSpec) -> Unit,
    onDownloadPunctuation: () -> Unit,
    onDeletePunctuation: () -> Unit,
    onCancelDownload: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Overview hero card with scalloped MaterialShapes.Cookie9Sided badge
        item(key = "overview") {
            ElevatedCard(
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(50.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "100% On-Device AI (arm64-v8a)",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Storage used: ${Formatters.formatBytes(totalModelsBytes)} · Silero VAD bundled for long voice notes",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        item(key = "asr_header") {
            Text(
                text = "Speech Recognition Models",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 6.dp, start = 4.dp),
            )
        }

        items(AsrModelSpec.entries, key = { it.id }) { spec ->
            val isInstalled = spec.id in installedIds
            val isSelected = spec == selectedModel
            val dlState = downloads[spec.id]

            ModelCard(
                title = spec.displayName,
                badge = spec.badge,
                description = spec.description,
                sizeLabel = if (isInstalled) "${spec.diskSizeMb} MB on device" else "${spec.downloadSizeMb} MB download",
                isInstalled = isInstalled,
                isActive = isInstalled && isSelected,
                downloadState = dlState,
                onSelect = { onSelectModel(spec) },
                onDownload = { onDownloadModel(spec) },
                onCancel = { onCancelDownload(spec.id) },
                onDelete = { onDeleteModel(spec) },
                selectable = true,
            )
        }

        item(key = "helper_header") {
            Text(
                text = "Punctuation Helper",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
        }

        item(key = "punct_card") {
            val isInstalled = PunctuationModelSpec.ID in installedIds
            ModelCard(
                title = PunctuationModelSpec.DISPLAY_NAME,
                badge = "For SenseVoice · ZH/EN",
                description = "CT-Transformer punctuation model that automatically adds commas, periods, and question marks to SenseVoice Cantonese transcripts. (Qwen3-ASR already punctuates natively.)",
                sizeLabel = if (isInstalled) "${PunctuationModelSpec.DISK_SIZE_MB} MB on device" else "${PunctuationModelSpec.DOWNLOAD_SIZE_MB} MB download",
                isInstalled = isInstalled,
                isActive = false,
                downloadState = downloads[PunctuationModelSpec.ID],
                onSelect = {},
                onDownload = onDownloadPunctuation,
                onCancel = { onCancelDownload(PunctuationModelSpec.ID) },
                onDelete = onDeletePunctuation,
                selectable = false,
            )
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ModelCard(
    title: String,
    badge: String,
    description: String,
    sizeLabel: String,
    isInstalled: Boolean,
    isActive: Boolean,
    downloadState: ModelDownloadState?,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    selectable: Boolean,
) {
    val activeState = downloadState?.takeIf {
        it.phase == DownloadPhase.DOWNLOADING ||
            it.phase == DownloadPhase.VERIFYING ||
            it.phase == DownloadPhase.EXTRACTING
    }

    OutlinedCard(
        shape = RoundedCornerShape(24.dp),
        colors = if (isActive) {
            CardDefaults.outlinedCardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
            )
        } else {
            CardDefaults.outlinedCardColors()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                        Text(
                            text = sizeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                }

                if (isInstalled && selectable) {
                    Icon(
                        imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = if (isActive) "Active model" else "Installed",
                        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Expressive LinearWavyProgressIndicator during download / verification / extraction
            if (activeState != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = activeState.detail.ifBlank { "Working…" },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        FilledTonalIconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel download", modifier = Modifier.size(18.dp))
                        }
                    }
                    if (activeState.phase == DownloadPhase.DOWNLOADING && activeState.totalBytes > 0L) {
                        LinearWavyProgressIndicator(
                            progress = { activeState.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            } else if (downloadState?.phase == DownloadPhase.FAILED) {
                Text(
                    text = "Download error: ${downloadState.errorMessage}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (activeState == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isInstalled) {
                        if (selectable) {
                            if (isActive) {
                                FilledTonalButton(
                                    onClick = {},
                                    enabled = false,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Active Default")
                                }
                            } else {
                                Button(
                                    onClick = onSelect,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Set as Default")
                                }
                            }
                        } else {
                            Text(
                                text = "Installed · Ready offline",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        TextButton(onClick = onDelete) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Remove")
                        }
                    } else {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (downloadState?.phase == DownloadPhase.FAILED) "Retry Download" else "Download")
                        }
                    }
                }
            }
        }
    }
}
