package com.cantoscribe.app.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cantoscribe.app.data.TranscriptEntity
import com.cantoscribe.app.model.AsrModelSpec
import com.cantoscribe.app.ui.LiveJobBanner
import com.cantoscribe.app.ui.components.AudioPlayerBar
import com.cantoscribe.app.ui.components.ConnectedChoiceRow
import com.cantoscribe.app.ui.components.Formatters
import java.io.File

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HistoryScreen(
    transcripts: List<TranscriptEntity>,
    searchQuery: String,
    installedIds: Set<String>,
    liveJob: LiveJobBanner?,
    isRecording: Boolean,
    recordingAmplitude: Float,
    showTimestampsDefault: Boolean,
    onSearchChange: (String) -> Unit,
    onDismissLiveJob: () -> Unit,
    onStopRecording: () -> Unit,
    onGoToModels: () -> Unit,
    onQuickDownloadFastModel: () -> Unit,
    onTogglePin: (TranscriptEntity) -> Unit,
    onDelete: (TranscriptEntity) -> Unit,
    onRetranscribe: (TranscriptEntity, AsrModelSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasAnyAsrModel = AsrModelSpec.entries.any { it.id in installedIds }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Active Recording Banner with Material 3 Expressive LinearWavyProgressIndicator
        if (isRecording) {
            item(key = "recording_banner") {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Column {
                                    Text(
                                        text = "Listening…",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text(
                                        text = "Speak HK Cantonese or English",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                                    )
                                }
                            }
                            Button(
                                onClick = onStopRecording,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }
                        LinearWavyProgressIndicator(
                            progress = { (recordingAmplitude * 2.5f).coerceIn(0.12f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.error,
                            trackColor = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.2f),
                        )
                    }
                }
            }
        }

        // First-run onboarding hero card
        if (!hasAnyAsrModel) {
            item(key = "setup_banner") {
                ElevatedCard(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = MaterialShapes.SoftBurst.toShape(),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Download,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Text(
                                text = "Set up your local Cantonese AI",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Text(
                            text = "Download SenseVoice Cantonese (~166 MB, instant) or Qwen3-ASR 1.7B (~2.3 GB, top HK Kongish accuracy). Runs 100% locally on your device.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onQuickDownloadFastModel) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Get Fast Model")
                            }
                            TextButton(onClick = onGoToModels) {
                                Text("Compare Models")
                            }
                        }
                    }
                }
            }
        }

        // Active transcription progress banner with ContainedLoadingIndicator
        if (liveJob != null) {
            item(key = "live_job") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (liveJob.error != null) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                if (liveJob.error == null) {
                                    ContainedLoadingIndicator(modifier = Modifier.size(42.dp))
                                }
                                Column {
                                    Text(
                                        text = liveJob.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = liveJob.error ?: liveJob.status,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                            if (liveJob.error != null) {
                                IconButton(onClick = onDismissLiveJob) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                                }
                            }
                        }
                        if (liveJob.partialText.isNotBlank()) {
                            Text(
                                text = liveJob.partialText,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Expressive filled pill search bar
        if (transcripts.isNotEmpty() || searchQuery.isNotBlank()) {
            item(key = "search_bar") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search Cantonese or English transcripts…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Empty state with MaterialShapes.SoftBurst emblem
        if (transcripts.isEmpty()) {
            item(key = "empty_state") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp, horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = MaterialShapes.SoftBurst.toShape(),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(72.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    modifier = Modifier.size(34.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                        Text(
                            text = if (searchQuery.isBlank()) "Share any voice message to start" else "No matching transcripts",
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = if (searchQuery.isBlank()) {
                                "Long-press a voice note in WhatsApp, Signal, or Telegram → Share → Transcribe with CantoScribe, or tap + below to test with your mic."
                            } else {
                                "Try another Cantonese or English keyword."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        // Transcript cards
        items(transcripts, key = { it.id }) { entity ->
            TranscriptHistoryCard(
                entity = entity,
                installedIds = installedIds,
                showTimestampsDefault = showTimestampsDefault,
                onTogglePin = { onTogglePin(entity) },
                onDelete = { onDelete(entity) },
                onRetranscribe = { spec -> onRetranscribe(entity, spec) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TranscriptHistoryCard(
    entity: TranscriptEntity,
    installedIds: Set<String>,
    showTimestampsDefault: Boolean,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onRetranscribe: (AsrModelSpec) -> Unit,
) {
    val context = LocalContext.current
    var expanded by remember(entity.id) { mutableStateOf(false) }
    var showTimestamps by remember(entity.id, showTimestampsDefault) { mutableStateOf(showTimestampsDefault) }
    val segments = remember(entity.segmentsJson) { entity.parsedSegments() }
    val hasAudioFile = remember(entity.audioFilePath) {
        entity.audioFilePath?.let { File(it).exists() } == true
    }
    val usedModel = remember(entity.modelId) { AsrModelSpec.fromId(entity.modelId) }
    val installedModels = remember(installedIds) { AsrModelSpec.entries.filter { it.id in installedIds } }
    val expandChevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "historyExpandChevron",
    )

    OutlinedCard(
        shape = RoundedCornerShape(24.dp),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = entity.sourceApp,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                        Text(
                            text = Formatters.formatTimestamp(entity.createdAtMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (entity.durationMs > 0L) {
                            Text(
                                text = "· ${Formatters.formatDurationMs(entity.durationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${usedModel.shortName} · ${Formatters.formatProcessingBadge(entity.processingTimeMs, entity.durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilledTonalIconToggleButton(
                        checked = entity.isPinned,
                        onCheckedChange = { onTogglePin() },
                        shapes = IconButtonDefaults.toggleableShapes(),
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = if (entity.isPinned) "Unpin" else "Pin",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "Collapse" else "Expand details",
                            modifier = Modifier.graphicsLayer { rotationZ = expandChevronRotation },
                        )
                    }
                }
            }

            if (expanded && showTimestamps && segments.size > 1) {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        segments.forEach { seg ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = Formatters.formatDurationMs(seg.startMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                                Text(
                                    text = seg.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                    }
                }
            } else {
                SelectionContainer {
                    Text(
                        text = entity.transcriptText,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = if (expanded) Int.MAX_VALUE else 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hasAudioFile && entity.audioFilePath != null) {
                        AudioPlayerBar(
                            audioFilePath = entity.audioFilePath,
                            fallbackDurationMs = entity.durationMs,
                        )
                    }

                    if (hasAudioFile && installedModels.size > 1) {
                        ConnectedChoiceRow(
                            items = installedModels,
                            selectedItem = usedModel,
                            labelFor = { it.shortName },
                            onSelect = { spec ->
                                if (spec != usedModel) onRetranscribe(spec)
                            },
                            tonal = true,
                        )
                    }

                    if (segments.size > 1) {
                        FilledTonalToggleButton(
                            checked = showTimestamps,
                            onCheckedChange = { showTimestamps = it },
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Timestamps")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        Formatters.copyToClipboard(context, entity.transcriptText)
                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy", fontWeight = FontWeight.SemiBold)
                }
                TextButton(
                    onClick = { Formatters.shareText(context, entity.transcriptText) },
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete transcript",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
