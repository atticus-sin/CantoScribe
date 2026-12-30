package com.cantoscribe.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cantoscribe.app.model.AsrModelSpec
import com.cantoscribe.app.model.DownloadPhase
import com.cantoscribe.app.model.ModelDownloadState
import com.cantoscribe.app.ui.components.AudioPlayerBar
import com.cantoscribe.app.ui.components.ConnectedChoiceRow
import com.cantoscribe.app.ui.components.Formatters
import com.cantoscribe.app.ui.theme.CantoScribeTheme

/**
 * Translucent Material 3 Expressive bottom-sheet Activity launched directly over
 * WhatsApp, Signal, Telegram, or Files when sharing one or more voice messages.
 */
class ShareTranscribeActivity : ComponentActivity() {

    private val viewModel: ShareTranscribeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            processIntent(intent)
        }

        setContent {
            CantoScribeTheme {
                val uiState by viewModel.uiState.collectAsState()
                val installedIds by viewModel.installedIds.collectAsState()
                val downloads by viewModel.downloads.collectAsState()

                ShareOverlaySheet(
                    state = uiState,
                    installedIds = installedIds,
                    downloads = downloads,
                    onSelectItem = viewModel::selectItem,
                    onToggleTimestamps = viewModel::toggleTimestamps,
                    onQuickDownload = viewModel::quickDownloadRecommendedModel,
                    onCancelDownload = viewModel::cancelDownload,
                    onRetranscribe = viewModel::retranscribeActiveWith,
                    onOpenMainApp = { openMainApp(openModels = uiState.needsModelDownload) },
                    onDismiss = { finish() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        processIntent(intent)
    }

    private fun processIntent(intent: Intent?) {
        if (intent == null) {
            finish()
            return
        }
        val uris = extractUris(intent)
        val referrerPkg = referrer?.host
        viewModel.handleIncomingUris(
            uris = uris,
            intentMimeType = intent.type,
            referrerPackage = referrerPkg,
        )
    }

    @Suppress("DEPRECATION")
    private fun extractUris(intent: Intent): List<Uri> {
        val result = linkedSetOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (streamUri != null) result.add(streamUri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                list?.let { result.addAll(it) }
            }
            Intent.ACTION_VIEW -> {
                intent.data?.let { result.add(it) }
            }
        }

        val clip = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { result.add(it) }
            }
        }
        return result.toList()
    }

    private fun openMainApp(openModels: Boolean) {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_INITIAL_TAB, if (openModels) 1 else 0)
        }
        startActivity(mainIntent)
        finish()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShareOverlaySheet(
    state: ShareOverlayUiState,
    installedIds: Set<String>,
    downloads: Map<String, ModelDownloadState>,
    onSelectItem: (Int) -> Unit,
    onToggleTimestamps: () -> Unit,
    onQuickDownload: (AsrModelSpec) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRetranscribe: (AsrModelSpec) -> Unit,
    onOpenMainApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var copiedManually by remember(state.activeIndex, state.activeItem?.text) { mutableStateOf(false) }
    var splitMenuOpen by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Expressive header with scalloped MaterialShapes badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = state.activeItem?.imported?.sourceApp ?: "CantoScribe",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = buildString {
                            append("Local AI")
                            val item = state.activeItem
                            if (item != null && !item.isTranscribing && item.processingTimeMs > 0L) {
                                append(" · ${item.modelSpec.shortName} · ")
                                append(Formatters.formatProcessingBadge(item.processingTimeMs, item.durationMs))
                            }
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                FilledTonalIconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            // Connected toggle group for multi-message shares
            if (state.items.size > 1) {
                ConnectedChoiceRow(
                    items = state.items.indices.toList(),
                    selectedItem = state.activeIndex,
                    labelFor = { idx ->
                        if (state.items[idx].isTranscribing) "Msg ${idx + 1}…" else "Msg ${idx + 1}"
                    },
                    onSelect = onSelectItem,
                    tonal = true,
                )
            }

            // Global error
            state.globalError?.let { error ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            // First-run inline model download prompt with LinearWavyProgressIndicator
            if (state.needsModelDownload) {
                FirstRunDownloadCard(
                    downloads = downloads,
                    onQuickDownload = onQuickDownload,
                    onCancelDownload = onCancelDownload,
                    onOpenModelManager = onOpenMainApp,
                )
            }

            val item = state.activeItem
            if (item != null && !state.needsModelDownload) {
                AudioPlayerBar(
                    audioFilePath = item.imported.file.absolutePath,
                    fallbackDurationMs = item.durationMs,
                )

                // Transcript display surface with expressive ContainedLoadingIndicator
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 330.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (item.isTranscribing) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                ContainedLoadingIndicator(
                                    modifier = Modifier.size(44.dp),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = item.statusMessage.ifBlank { "Transcribing locally…" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Running on-device · 100% offline",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (item.partialText.isNotBlank()) {
                                Text(
                                    text = item.partialText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                )
                            }
                        } else if (item.errorMessage != null) {
                            Text(
                                text = "Error: ${item.errorMessage}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else if (state.showTimestamps && item.segments.size > 1) {
                            SelectionContainer {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item.segments.forEach { seg ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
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
                                    text = item.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                    }
                }

                // Connected shape-morphing model switcher for instant re-transcription
                val installedModels = AsrModelSpec.entries.filter { it.id in installedIds }
                if (!item.isTranscribing && installedModels.size > 1) {
                    ConnectedChoiceRow(
                        items = installedModels,
                        selectedItem = item.modelSpec,
                        labelFor = { it.shortName },
                        onSelect = { spec ->
                            if (spec != item.modelSpec) onRetranscribe(spec)
                        },
                        tonal = true,
                    )
                }

                // Expressive Action Row: SplitButtonLayout (Copy + menu) + Timestamps toggle + Open App
                if (!item.isTranscribing && item.text.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val copyPlain = {
                            val textToCopy = if (state.showTimestamps && item.segments.size > 1) {
                                item.segments.joinToString("\n") {
                                    "[${Formatters.formatDurationMs(it.startMs)}] ${it.text}"
                                }
                            } else {
                                item.text
                            }
                            Formatters.copyToClipboard(context, textToCopy)
                            copiedManually = true
                            Toast.makeText(context, "Copied transcript", Toast.LENGTH_SHORT).show()
                        }

                        SplitButtonLayout(
                            modifier = Modifier.weight(1f),
                            leadingButton = {
                                SplitButtonDefaults.LeadingButton(
                                    onClick = copyPlain,
                                ) {
                                    Icon(
                                        imageVector = if (copiedManually || state.autoCopied) {
                                            Icons.Rounded.Check
                                        } else {
                                            Icons.Rounded.ContentCopy
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (copiedManually || state.autoCopied) "Copied" else "Copy")
                                }
                            },
                            trailingButton = {
                                val chevronRotation by animateFloatAsState(
                                    targetValue = if (splitMenuOpen) 180f else 0f,
                                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                    label = "splitChevronRotation",
                                )
                                Box {
                                    SplitButtonDefaults.TrailingButton(
                                        checked = splitMenuOpen,
                                        onCheckedChange = { splitMenuOpen = it },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ExpandMore,
                                            contentDescription = "More copy and share options",
                                            modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                                        )
                                    }
                                    DropdownMenuPopup(
                                        expanded = splitMenuOpen,
                                        onDismissRequest = { splitMenuOpen = false },
                                    ) {
                                        val hasTimestamps = item.segments.size > 1
                                        DropdownMenuGroup(
                                            shapes = MenuDefaults.groupShape(index = 0, count = 2),
                                        ) {
                                            DropdownMenuItem(
                                                onClick = {
                                                    splitMenuOpen = false
                                                    Formatters.shareText(context, item.text)
                                                },
                                                text = { Text("Share transcript") },
                                                shape = if (hasTimestamps) {
                                                    MenuDefaults.leadingItemShape
                                                } else {
                                                    MenuDefaults.standaloneItemShape
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Rounded.Share,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                                    )
                                                },
                                            )
                                            if (hasTimestamps) {
                                                DropdownMenuItem(
                                                    onClick = {
                                                        splitMenuOpen = false
                                                        val stamped = item.segments.joinToString("\n") {
                                                            "[${Formatters.formatDurationMs(it.startMs)}] ${it.text}"
                                                        }
                                                        Formatters.copyToClipboard(context, stamped)
                                                        copiedManually = true
                                                        Toast.makeText(context, "Copied with timestamps", Toast.LENGTH_SHORT).show()
                                                    },
                                                    text = { Text("Copy with timestamps") },
                                                    shape = MenuDefaults.trailingItemShape,
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Rounded.Schedule,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                                        DropdownMenuGroup(
                                            shapes = MenuDefaults.groupShape(index = 1, count = 2),
                                        ) {
                                            DropdownMenuItem(
                                                onClick = {
                                                    splitMenuOpen = false
                                                    onOpenMainApp()
                                                },
                                                text = { Text("Open in CantoScribe") },
                                                shape = MenuDefaults.standaloneItemShape,
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.AutoMirrored.Rounded.OpenInNew,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }
                            },
                        )

                        if (item.segments.size > 1) {
                            FilledTonalToggleButton(
                                checked = state.showTimestamps,
                                onCheckedChange = { onToggleTimestamps() },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = "Toggle timestamps",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        FilledTonalIconButton(onClick = onOpenMainApp) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "Open CantoScribe",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FirstRunDownloadCard(
    downloads: Map<String, ModelDownloadState>,
    onQuickDownload: (AsrModelSpec) -> Unit,
    onCancelDownload: (String) -> Unit,
    onOpenModelManager: () -> Unit,
) {
    val activeDownload = downloads.values.firstOrNull {
        it.phase == DownloadPhase.DOWNLOADING ||
            it.phase == DownloadPhase.EXTRACTING ||
            it.phase == DownloadPhase.VERIFYING
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Download an on-device AI model once",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "CantoScribe runs 100% locally on your device with zero cloud upload. Download once and this voice note transcribes automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )

            if (activeDownload != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${activeDownload.title} · ${activeDownload.detail}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (activeDownload.phase == DownloadPhase.DOWNLOADING && activeDownload.totalBytes > 0L) {
                        LinearWavyProgressIndicator(
                            progress = { activeDownload.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { onCancelDownload(activeDownload.modelId) }) {
                        Text("Cancel")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onQuickDownload(AsrModelSpec.SENSE_VOICE_YUE) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Fast (${AsrModelSpec.SENSE_VOICE_YUE.downloadSizeMb} MB)")
                    }
                    OutlinedButton(onClick = onOpenModelManager) {
                        Text("All Models")
                    }
                }
            }
        }
    }
}
