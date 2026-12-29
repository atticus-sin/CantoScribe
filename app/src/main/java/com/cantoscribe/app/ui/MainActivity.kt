package com.cantoscribe.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.cantoscribe.app.BuildConfig
import com.cantoscribe.app.model.AsrModelSpec
import com.cantoscribe.app.ui.components.Formatters
import com.cantoscribe.app.ui.screens.HistoryScreen
import com.cantoscribe.app.ui.screens.ModelsScreen
import com.cantoscribe.app.ui.screens.SettingsScreen
import com.cantoscribe.app.ui.theme.CantoScribeTheme
import com.cantoscribe.app.update.AppReleaseInfo

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialTab = intent.getIntExtra(EXTRA_INITIAL_TAB, 0).coerceIn(0, 2)

        setContent {
            CantoScribeTheme {
                CantoScribeMainScreen(
                    viewModel = viewModel,
                    initialTab = initialTab,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CantoScribeMainScreen(
    viewModel: MainViewModel,
    initialTab: Int,
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }
    var fabMenuExpanded by remember { mutableStateOf(false) }

    val transcripts by viewModel.transcripts.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val installedIds by viewModel.installedIds.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val liveJob by viewModel.liveJob.collectAsState()
    val isRecording by viewModel.isRecording.collectAsState()
    val recordingAmplitude by viewModel.recordingAmplitude.collectAsState()
    val storageStats by viewModel.storageStats.collectAsState()
    val updateState by viewModel.updateState.collectAsState()

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "Could not open browser for update", Toast.LENGTH_SHORT).show()
        }
    }

    if (updateState.showPrompt && updateState.availableUpdate != null) {
        UpdateAvailableDialog(
            release = updateState.availableUpdate!!,
            onDownload = {
                val release = updateState.availableUpdate!!
                viewModel.dismissUpdatePrompt(skipThisVersion = false)
                openUrl(release.apkDownloadUrl ?: release.htmlUrl)
            },
            onViewReleaseNotes = {
                val release = updateState.availableUpdate!!
                viewModel.dismissUpdatePrompt(skipThisVersion = false)
                openUrl(release.htmlUrl)
            },
            onSkipVersion = { viewModel.dismissUpdatePrompt(skipThisVersion = true) },
            onDismiss = { viewModel.dismissUpdatePrompt(skipThisVersion = false) },
        )
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.transcribePickedUri(uri)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.startQuickRecording()
        } else {
            Toast.makeText(context, "Microphone permission is needed for Quick Mic Test", Toast.LENGTH_SHORT).show()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* Foreground service still runs even if notification permission is denied */ }

    fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun triggerMicToggle() {
        if (isRecording) {
            viewModel.stopQuickRecording()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.startQuickRecording()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val titles = listOf("CantoScribe", "On-Device AI", "Settings")
    val installedAsrCount = AsrModelSpec.entries.count { it.id in installedIds }
    val subtitles = listOf(
        if (transcripts.isEmpty()) {
            "${settings.selectedModel.shortName} · Offline Cantonese + English"
        } else {
            "${transcripts.size} saved · ${settings.selectedModel.shortName}"
        },
        "$installedAsrCount of ${AsrModelSpec.entries.size} models ready offline",
        "Pixel 11 Pro XL · ${settings.numThreads} CPU threads",
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(titles[selectedTab]) },
                subtitle = { Text(subtitles[selectedTab]) },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                FloatingActionButtonMenu(
                    expanded = fabMenuExpanded,
                    button = {
                        ToggleFloatingActionButton(
                            checked = fabMenuExpanded,
                            onCheckedChange = {
                                if (isRecording) {
                                    viewModel.stopQuickRecording()
                                    fabMenuExpanded = false
                                } else {
                                    fabMenuExpanded = it
                                }
                            },
                        ) {
                            Icon(
                                imageVector = when {
                                    isRecording -> Icons.Rounded.Stop
                                    fabMenuExpanded -> Icons.Rounded.Close
                                    else -> Icons.Rounded.Add
                                },
                                contentDescription = if (isRecording) "Stop recording" else "Transcribe audio",
                            )
                        }
                    },
                ) {
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenuExpanded = false
                            triggerMicToggle()
                        },
                        text = { Text("Quick Mic Test") },
                        icon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
                    )
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenuExpanded = false
                            audioPickerLauncher.launch(arrayOf("audio/*", "video/*", "application/ogg"))
                        },
                        text = { Text("Import Voice Note") },
                        icon = { Icon(Icons.Rounded.AudioFile, contentDescription = null) },
                    )
                }
            }
        },
        bottomBar = {
            ShortNavigationBar {
                ShortNavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = {
                        fabMenuExpanded = false
                        selectedTab = 0
                    },
                    icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                    label = { Text("History") },
                )
                ShortNavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = {
                        fabMenuExpanded = false
                        selectedTab = 1
                    },
                    icon = { Icon(Icons.Rounded.Memory, contentDescription = null) },
                    label = { Text("Models") },
                )
                ShortNavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = {
                        fabMenuExpanded = false
                        selectedTab = 2
                    },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("Settings") },
                )
            }
        },
    ) { innerPadding ->
        when (selectedTab) {
            0 -> HistoryScreen(
                transcripts = transcripts,
                searchQuery = searchQuery,
                installedIds = installedIds,
                liveJob = liveJob,
                isRecording = isRecording,
                recordingAmplitude = recordingAmplitude,
                showTimestampsDefault = settings.showTimestamps,
                onSearchChange = viewModel::updateSearchQuery,
                onDismissLiveJob = viewModel::dismissLiveJob,
                onStopRecording = viewModel::stopQuickRecording,
                onGoToModels = { selectedTab = 1 },
                onQuickDownloadFastModel = {
                    requestNotifPermissionIfNeeded()
                    viewModel.downloadModel(AsrModelSpec.SENSE_VOICE_YUE)
                    selectedTab = 1
                },
                onTogglePin = viewModel::togglePinned,
                onDelete = viewModel::deleteTranscript,
                onRetranscribe = viewModel::retranscribeHistoryItem,
                modifier = Modifier.padding(innerPadding),
            )

            1 -> ModelsScreen(
                selectedModel = settings.selectedModel,
                installedIds = installedIds,
                downloads = downloads,
                totalModelsBytes = storageStats.first,
                onSelectModel = viewModel::selectModel,
                onDownloadModel = { spec ->
                    requestNotifPermissionIfNeeded()
                    viewModel.downloadModel(spec)
                },
                onDeleteModel = viewModel::deleteModel,
                onDownloadPunctuation = {
                    requestNotifPermissionIfNeeded()
                    viewModel.downloadPunctuation()
                },
                onDeletePunctuation = viewModel::deletePunctuation,
                onCancelDownload = viewModel::cancelDownload,
                modifier = Modifier.padding(innerPadding),
            )

            2 -> SettingsScreen(
                settings = settings,
                audioCacheBytes = storageStats.second,
                updateState = updateState,
                onLanguageModeChange = viewModel::setLanguageMode,
                onScriptModeChange = viewModel::setScriptMode,
                onEnablePunctuationChange = viewModel::setEnablePunctuation,
                onAutoCopyChange = viewModel::setAutoCopy,
                onShowTimestampsChange = viewModel::setShowTimestamps,
                onSaveHistoryChange = viewModel::setSaveHistory,
                onNumThreadsChange = viewModel::setNumThreads,
                onAutoUnloadMinutesChange = viewModel::setAutoUnloadMinutes,
                onCheckUpdatesOnStartupChange = viewModel::setCheckUpdatesOnStartup,
                onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                onShowUpdatePrompt = viewModel::showUpdatePrompt,
                onUnloadModelsNow = viewModel::unloadModelsNow,
                onClearAudioCache = viewModel::clearAudioCacheOnly,
                onClearAllHistory = viewModel::clearAllHistory,
                modifier = Modifier.padding(innerPadding),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateAvailableDialog(
    release: AppReleaseInfo,
    onDownload: () -> Unit,
    onViewReleaseNotes: () -> Unit,
    onSkipVersion: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Surface(
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        },
        title = { Text("Update available") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} → v${release.versionName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    release.apkSizeBytes?.let { bytes ->
                        Text(
                            text = Formatters.formatBytes(bytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (release.releaseNotes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = release.releaseNotes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp),
                        )
                    }
                } else {
                    Text(
                        text = "A new GitHub release (${release.releaseTitle}) is ready to download.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onSkipVersion) {
                        Text("Skip v${release.versionName}")
                    }
                    if (release.apkDownloadUrl != null) {
                        TextButton(onClick = onViewReleaseNotes) {
                            Text("GitHub Page")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDownload) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (release.apkDownloadUrl != null) "Download APK" else "View Release")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Later")
            }
        },
    )
}
