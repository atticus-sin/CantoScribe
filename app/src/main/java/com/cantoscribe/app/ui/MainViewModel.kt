package com.cantoscribe.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cantoscribe.app.CantoScribeApp
import com.cantoscribe.app.asr.TranscriptionOptions
import com.cantoscribe.app.asr.TranscriptionProgress
import com.cantoscribe.app.audio.AudioRecorderHelper
import com.cantoscribe.app.data.TranscriptEntity
import com.cantoscribe.app.data.UserSettings
import com.cantoscribe.app.model.AsrModelSpec
import com.cantoscribe.app.model.LanguageMode
import com.cantoscribe.app.model.ModelDownloadState
import com.cantoscribe.app.model.ScriptMode
import com.cantoscribe.app.ui.components.Formatters
import com.cantoscribe.app.update.AppReleaseInfo
import com.cantoscribe.app.update.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class LiveJobBanner(
    val title: String,
    val status: String,
    val partialText: String = "",
    val error: String? = null,
)

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val availableUpdate: AppReleaseInfo? = null,
    val showPrompt: Boolean = false,
    val statusMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as CantoScribeApp).container
    private val dao = container.transcriptDao
    val modelManager = container.modelManager
    private val engine = container.transcriptionEngine
    private val importer = container.audioImporter
    private val prefs = container.preferences
    private val updateChecker = container.updateChecker
    private val recorder = AudioRecorderHelper()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val transcripts: StateFlow<List<TranscriptEntity>> = _searchQuery
        .flatMapLatest { q ->
            if (q.isBlank()) dao.observeAll() else dao.search(q.trim())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<UserSettings> = prefs.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())

    val installedIds: StateFlow<Set<String>> = modelManager.installedIds
    val downloads: StateFlow<Map<String, ModelDownloadState>> = modelManager.downloads

    private val _liveJob = MutableStateFlow<LiveJobBanner?>(null)
    val liveJob: StateFlow<LiveJobBanner?> = _liveJob.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingAmplitude = MutableStateFlow(0f)
    val recordingAmplitude: StateFlow<Float> = _recordingAmplitude.asStateFlow()

    private val _storageStats = MutableStateFlow(0L to 0L) // modelsBytes to audioCacheBytes
    val storageStats: StateFlow<Pair<Long, Long>> = _storageStats.asStateFlow()

    private val _updateState = MutableStateFlow(AppUpdateUiState())
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    private var recordJob: Job? = null
    private var transcribeJob: Job? = null
    private var updateCheckJob: Job? = null

    init {
        refreshStorageStats()
        viewModelScope.launch {
            installedIds.collect { refreshStorageStats() }
        }
        viewModelScope.launch {
            if (prefs.settings.first().checkUpdatesOnStartup) {
                checkForUpdates(manual = false)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun dismissLiveJob() {
        _liveJob.value = null
    }

    fun transcribePickedUri(uri: Uri) {
        transcribeJob?.cancel()
        transcribeJob = viewModelScope.launch {
            val currentSettings = prefs.settings.first()
            val model = resolveModel(currentSettings.selectedModel)
            if (model == null) {
                _liveJob.value = LiveJobBanner(
                    title = "No AI model installed",
                    status = "",
                    error = "Download SenseVoice or Qwen3-ASR in the Models tab first.",
                )
                return@launch
            }

            _liveJob.value = LiveJobBanner(title = "Importing audio…", status = "Reading file…")
            val imported = withContext(Dispatchers.IO) {
                runCatching { importer.importUri(uri) }.getOrNull()
            }
            if (imported == null) {
                _liveJob.value = LiveJobBanner(
                    title = "Import failed",
                    status = "",
                    error = "Could not open the selected audio file.",
                )
                return@launch
            }

            runTranscriptionIntoHistory(
                audioFile = imported.file,
                displayName = imported.displayName,
                sourceApp = imported.sourceApp,
                existingEntityId = null,
                model = model,
                currentSettings = currentSettings,
            )
        }
    }

    fun startQuickRecording() {
        if (_isRecording.value) return
        val outFile = importer.createRecordingFile()
        _isRecording.value = true
        _recordingAmplitude.value = 0f

        recordJob = viewModelScope.launch {
            val recorded = recorder.recordToWav(
                outputFile = outFile,
                onAmplitude = { amp -> _recordingAmplitude.value = amp },
            )
            _isRecording.value = false
            _recordingAmplitude.value = 0f

            if (recorded != null) {
                val currentSettings = prefs.settings.first()
                val model = resolveModel(currentSettings.selectedModel)
                if (model == null) {
                    recorded.delete()
                    _liveJob.value = LiveJobBanner(
                        title = "No AI model installed",
                        status = "",
                        error = "Download SenseVoice or Qwen3-ASR in the Models tab first.",
                    )
                    return@launch
                }
                runTranscriptionIntoHistory(
                    audioFile = recorded,
                    displayName = "Quick Voice Test",
                    sourceApp = "Microphone",
                    existingEntityId = null,
                    model = model,
                    currentSettings = currentSettings,
                )
            }
        }
    }

    fun stopQuickRecording() {
        recorder.stop()
    }

    fun retranscribeHistoryItem(entity: TranscriptEntity, newModel: AsrModelSpec) {
        val path = entity.audioFilePath ?: return
        val file = File(path)
        if (!file.exists() || !modelManager.isModelInstalled(newModel)) return

        transcribeJob?.cancel()
        transcribeJob = viewModelScope.launch {
            val currentSettings = prefs.settings.first()
            runTranscriptionIntoHistory(
                audioFile = file,
                displayName = entity.displayName,
                sourceApp = entity.sourceApp,
                existingEntityId = entity.id,
                model = newModel,
                currentSettings = currentSettings,
            )
        }
    }

    private suspend fun runTranscriptionIntoHistory(
        audioFile: File,
        displayName: String,
        sourceApp: String,
        existingEntityId: Long?,
        model: AsrModelSpec,
        currentSettings: UserSettings,
    ) {
        _liveJob.value = LiveJobBanner(title = displayName, status = "Decoding audio…")
        val options = TranscriptionOptions(
            modelSpec = model,
            languageMode = currentSettings.languageMode,
            scriptMode = currentSettings.scriptMode,
            enablePunctuation = currentSettings.enablePunctuation,
            numThreads = currentSettings.numThreads,
            autoUnloadMinutes = currentSettings.autoUnloadMinutes,
        )

        runCatching {
            engine.transcribeFile(
                audioFile = audioFile,
                options = options,
                onProgress = { progress ->
                    val status = when (progress) {
                        TranscriptionProgress.DecodingAudio -> "Decoding audio…"
                        is TranscriptionProgress.LoadingModel -> "Loading ${progress.modelName} on-device…"
                        TranscriptionProgress.SegmentingSpeech -> "Detecting speech segments…"
                        is TranscriptionProgress.Transcribing -> {
                            if (progress.totalSegments > 1) {
                                "Transcribing segment ${progress.currentSegment}/${progress.totalSegments}…"
                            } else {
                                "Transcribing with ${model.shortName}…"
                            }
                        }
                        TranscriptionProgress.FormattingText -> "Formatting HK Cantonese…"
                    }
                    val partial = (progress as? TranscriptionProgress.Transcribing)?.partialText.orEmpty()
                    _liveJob.update { cur ->
                        (cur ?: LiveJobBanner(displayName, status)).copy(
                            status = status,
                            partialText = if (partial.isNotBlank()) partial else cur?.partialText.orEmpty(),
                        )
                    }
                },
            )
        }.onSuccess { result ->
            val segJson = TranscriptEntity.encodeSegments(result.segments)
            if (existingEntityId != null) {
                dao.updateTranscription(
                    id = existingEntityId,
                    text = result.text.ifBlank { "(No speech detected)" },
                    rawText = result.rawText,
                    segmentsJson = segJson,
                    modelId = result.modelSpec.id,
                    detectedLanguage = result.detectedLanguage,
                    processingTimeMs = result.processingTimeMs,
                )
            } else {
                dao.insert(
                    TranscriptEntity(
                        displayName = displayName,
                        sourceApp = sourceApp,
                        audioFilePath = audioFile.absolutePath,
                        transcriptText = result.text.ifBlank { "(No speech detected)" },
                        rawText = result.rawText,
                        segmentsJson = segJson,
                        modelId = result.modelSpec.id,
                        detectedLanguage = result.detectedLanguage,
                        durationMs = result.durationMs,
                        processingTimeMs = result.processingTimeMs,
                        createdAtMs = System.currentTimeMillis(),
                    )
                )
            }

            if (currentSettings.autoCopyClipboard && result.text.isNotBlank()) {
                Formatters.copyToClipboard(getApplication(), result.text)
            }
            _liveJob.value = null
            refreshStorageStats()
        }.onFailure { err ->
            _liveJob.value = LiveJobBanner(
                title = displayName,
                status = "",
                error = err.message ?: "Transcription failed",
            )
        }
    }

    fun togglePinned(entity: TranscriptEntity) {
        viewModelScope.launch {
            dao.setPinned(entity.id, !entity.isPinned)
        }
    }

    fun deleteTranscript(entity: TranscriptEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteById(entity.id)
            importer.deleteFile(entity.audioFilePath)
            refreshStorageStats()
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteAll()
            importer.clearAllAudioCache()
            refreshStorageStats()
        }
    }

    fun clearAudioCacheOnly() {
        viewModelScope.launch(Dispatchers.IO) {
            importer.clearAllAudioCache()
            refreshStorageStats()
        }
    }

    fun selectModel(spec: AsrModelSpec) {
        viewModelScope.launch {
            prefs.setSelectedModel(spec)
        }
    }

    fun downloadModel(spec: AsrModelSpec) {
        modelManager.startAsrModelDownload(spec, alsoDownloadPunctuation = !spec.nativePunctuation)
    }

    fun downloadPunctuation() {
        modelManager.startPunctuationDownload()
    }

    fun cancelDownload(modelId: String) {
        modelManager.cancelDownload(modelId)
    }

    fun deleteModel(spec: AsrModelSpec) {
        viewModelScope.launch(Dispatchers.IO) {
            engine.unloadModelsAsync()
            modelManager.deleteAsrModel(spec)
            refreshStorageStats()
        }
    }

    fun deletePunctuation() {
        viewModelScope.launch(Dispatchers.IO) {
            engine.unloadModelsAsync()
            modelManager.deletePunctuationModel()
            refreshStorageStats()
        }
    }

    fun setLanguageMode(mode: LanguageMode) = viewModelScope.launch { prefs.setLanguageMode(mode) }
    fun setScriptMode(mode: ScriptMode) = viewModelScope.launch { prefs.setScriptMode(mode) }
    fun setEnablePunctuation(enabled: Boolean) = viewModelScope.launch { prefs.setEnablePunctuation(enabled) }
    fun setAutoCopy(enabled: Boolean) = viewModelScope.launch { prefs.setAutoCopyClipboard(enabled) }
    fun setShowTimestamps(enabled: Boolean) = viewModelScope.launch { prefs.setShowTimestamps(enabled) }
    fun setSaveHistory(enabled: Boolean) = viewModelScope.launch { prefs.setSaveHistory(enabled) }
    fun setNumThreads(threads: Int) = viewModelScope.launch { prefs.setNumThreads(threads) }
    fun setAutoUnloadMinutes(minutes: Int) = viewModelScope.launch { prefs.setAutoUnloadMinutes(minutes) }
    fun setCheckUpdatesOnStartup(enabled: Boolean) = viewModelScope.launch { prefs.setCheckUpdatesOnStartup(enabled) }
    fun unloadModelsNow() = engine.unloadModelsAsync()

    fun checkForUpdates(manual: Boolean = true) {
        if (_updateState.value.isChecking) return
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            _updateState.update {
                it.copy(
                    isChecking = true,
                    statusMessage = if (manual) "Checking GitHub Releases…" else it.statusMessage,
                )
            }
            val currentSettings = prefs.settings.first()
            when (val result = updateChecker.checkLatestRelease()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val shouldPrompt = manual || result.release.tagName != currentSettings.dismissedUpdateTag
                    _updateState.value = AppUpdateUiState(
                        isChecking = false,
                        availableUpdate = result.release,
                        showPrompt = shouldPrompt,
                        statusMessage = "Update available: ${result.release.tagName}",
                    )
                }

                is UpdateCheckResult.UpToDate -> {
                    _updateState.value = AppUpdateUiState(
                        isChecking = false,
                        availableUpdate = null,
                        showPrompt = false,
                        statusMessage = if (manual) "You're up to date (v${result.currentVersion})" else null,
                    )
                }

                is UpdateCheckResult.Error -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            statusMessage = if (manual) result.message else it.statusMessage,
                        )
                    }
                }
            }
        }
    }

    fun showUpdatePrompt() {
        if (_updateState.value.availableUpdate != null) {
            _updateState.update { it.copy(showPrompt = true) }
        }
    }

    fun dismissUpdatePrompt(skipThisVersion: Boolean = false) {
        val tag = _updateState.value.availableUpdate?.tagName
        _updateState.update { it.copy(showPrompt = false) }
        if (skipThisVersion && !tag.isNullOrBlank()) {
            viewModelScope.launch {
                prefs.setDismissedUpdateTag(tag)
            }
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch(Dispatchers.IO) {
            _storageStats.value = modelManager.totalModelsDiskBytes() to importer.totalCacheSizeBytes()
        }
    }

    private fun resolveModel(preferred: AsrModelSpec): AsrModelSpec? {
        if (modelManager.isModelInstalled(preferred)) return preferred
        return modelManager.firstInstalledAsrModel()
    }
}
