package com.cantoscribe.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cantoscribe.app.CantoScribeApp
import com.cantoscribe.app.asr.TranscriptSegment
import com.cantoscribe.app.asr.TranscriptionOptions
import com.cantoscribe.app.asr.TranscriptionProgress
import com.cantoscribe.app.audio.ImportedAudio
import com.cantoscribe.app.data.TranscriptEntity
import com.cantoscribe.app.data.UserSettings
import com.cantoscribe.app.model.AsrModelSpec
import com.cantoscribe.app.model.ModelDownloadState
import com.cantoscribe.app.ui.components.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SharedItemResult(
    val imported: ImportedAudio,
    val entityId: Long? = null,
    val text: String = "",
    val segments: List<TranscriptSegment> = emptyList(),
    val durationMs: Long = 0L,
    val processingTimeMs: Long = 0L,
    val modelSpec: AsrModelSpec = AsrModelSpec.DEFAULT,
    val detectedLanguage: String = "",
    val isTranscribing: Boolean = false,
    val statusMessage: String = "",
    val partialText: String = "",
    val errorMessage: String? = null,
)

data class ShareOverlayUiState(
    val items: List<SharedItemResult> = emptyList(),
    val activeIndex: Int = 0,
    val needsModelDownload: Boolean = false,
    val autoCopied: Boolean = false,
    val showTimestamps: Boolean = false,
    val globalError: String? = null,
) {
    val activeItem: SharedItemResult?
        get() = items.getOrNull(activeIndex)
}

class ShareTranscribeViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as CantoScribeApp).container
    private val modelManager = container.modelManager
    private val engine = container.transcriptionEngine
    private val importer = container.audioImporter
    private val dao = container.transcriptDao
    private val prefs = container.preferences

    val installedIds: StateFlow<Set<String>> = modelManager.installedIds
    val downloads: StateFlow<Map<String, ModelDownloadState>> = modelManager.downloads
    val settings: StateFlow<UserSettings> = prefs.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserSettings(),
    )

    private val _uiState = MutableStateFlow(ShareOverlayUiState())
    val uiState: StateFlow<ShareOverlayUiState> = _uiState.asStateFlow()

    private var transcribeJob: Job? = null
    private var pendingAutoTranscribeModel: AsrModelSpec? = null

    init {
        // If user triggered an inline quick-download from the overlay, auto-transcribe as soon as it finishes!
        viewModelScope.launch {
            installedIds.collect { ids ->
                val waitingModel = pendingAutoTranscribeModel
                if (waitingModel != null && waitingModel.id in ids) {
                    pendingAutoTranscribeModel = null
                    _uiState.update { it.copy(needsModelDownload = false) }
                    runTranscriptionForAllItems(overrideModel = waitingModel)
                }
            }
        }
    }

    fun handleIncomingUris(
        uris: List<Uri>,
        intentMimeType: String?,
        referrerPackage: String?,
    ) {
        if (uris.isEmpty()) {
            _uiState.update { it.copy(globalError = "No audio file received.") }
            return
        }

        transcribeJob?.cancel()
        transcribeJob = viewModelScope.launch {
            val currentSettings = prefs.settings.first()
            _uiState.value = ShareOverlayUiState(
                showTimestamps = currentSettings.showTimestamps,
            )

            // 1. Copy all shared Content URIs into app storage immediately before temporary URI grants expire
            val importedList = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching { importer.importUri(uri, intentMimeType, referrerPackage) }.getOrNull()
                }
            }

            if (importedList.isEmpty()) {
                _uiState.update {
                    it.copy(globalError = "Could not read the shared voice message. Please try sharing again.")
                }
                return@launch
            }

            val initialItems = importedList.map { imported ->
                SharedItemResult(
                    imported = imported,
                    isTranscribing = false,
                    statusMessage = "Queued…",
                )
            }
            _uiState.update { it.copy(items = initialItems, activeIndex = 0, globalError = null) }

            // 2. Choose active installed model or prompt inline download
            val chosenModel = resolveModel(currentSettings.selectedModel)
            if (chosenModel == null) {
                _uiState.update { it.copy(needsModelDownload = true) }
                return@launch
            }

            runTranscriptionForAllItems(overrideModel = chosenModel)
        }
    }

    fun quickDownloadRecommendedModel(spec: AsrModelSpec = AsrModelSpec.SENSE_VOICE_YUE) {
        pendingAutoTranscribeModel = spec
        modelManager.startAsrModelDownload(spec, alsoDownloadPunctuation = !spec.nativePunctuation)
    }

    fun cancelDownload(modelId: String) {
        pendingAutoTranscribeModel = null
        modelManager.cancelDownload(modelId)
    }

    fun selectItem(index: Int) {
        _uiState.update { it.copy(activeIndex = index.coerceIn(0, (it.items.size - 1).coerceAtLeast(0))) }
    }

    fun toggleTimestamps() {
        _uiState.update { it.copy(showTimestamps = !it.showTimestamps) }
    }

    fun retranscribeActiveWith(spec: AsrModelSpec) {
        val index = _uiState.value.activeIndex
        val item = _uiState.value.items.getOrNull(index) ?: return
        if (!modelManager.isModelInstalled(spec)) return

        transcribeJob?.cancel()
        transcribeJob = viewModelScope.launch {
            val currentSettings = prefs.settings.first()
            transcribeSingleItem(index, item, spec, currentSettings)
        }
    }

    private fun resolveModel(preferred: AsrModelSpec): AsrModelSpec? {
        if (modelManager.isModelInstalled(preferred)) return preferred
        return modelManager.firstInstalledAsrModel()
    }

    private fun runTranscriptionForAllItems(overrideModel: AsrModelSpec? = null) {
        transcribeJob?.cancel()
        transcribeJob = viewModelScope.launch {
            val currentSettings = prefs.settings.first()
            val model = overrideModel ?: resolveModel(currentSettings.selectedModel)
            if (model == null) {
                _uiState.update { it.copy(needsModelDownload = true) }
                return@launch
            }

            val snapshot = _uiState.value.items
            for (index in snapshot.indices) {
                val currentItem = _uiState.value.items.getOrNull(index) ?: continue
                transcribeSingleItem(index, currentItem, model, currentSettings)
            }

            // Auto-copy combined or single transcript if enabled
            val finishedItems = _uiState.value.items.filter { it.text.isNotBlank() }
            if (currentSettings.autoCopyClipboard && finishedItems.isNotEmpty()) {
                val copyPayload = if (finishedItems.size == 1) {
                    finishedItems.first().text
                } else {
                    finishedItems.mapIndexed { i, it -> "[${i + 1}] ${it.text}" }.joinToString("\n\n")
                }
                Formatters.copyToClipboard(getApplication(), copyPayload)
                _uiState.update { it.copy(autoCopied = true) }
            }
        }
    }

    private suspend fun transcribeSingleItem(
        index: Int,
        item: SharedItemResult,
        model: AsrModelSpec,
        currentSettings: UserSettings,
    ) {
        updateItem(index) {
            it.copy(
                isTranscribing = true,
                errorMessage = null,
                partialText = "",
                modelSpec = model,
                statusMessage = "Decoding audio…",
            )
        }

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
                audioFile = item.imported.file,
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
                    updateItem(index) { cur ->
                        cur.copy(
                            statusMessage = status,
                            partialText = if (partial.isNotBlank()) partial else cur.partialText,
                        )
                    }
                },
            )
        }.onSuccess { result ->
            var savedEntityId = item.entityId
            if (currentSettings.saveHistory) {
                val segJson = TranscriptEntity.encodeSegments(result.segments)
                if (savedEntityId != null) {
                    dao.updateTranscription(
                        id = savedEntityId,
                        text = result.text,
                        rawText = result.rawText,
                        segmentsJson = segJson,
                        modelId = result.modelSpec.id,
                        detectedLanguage = result.detectedLanguage,
                        processingTimeMs = result.processingTimeMs,
                    )
                } else {
                    savedEntityId = dao.insert(
                        TranscriptEntity(
                            displayName = item.imported.displayName,
                            sourceApp = item.imported.sourceApp,
                            audioFilePath = item.imported.file.absolutePath,
                            transcriptText = result.text,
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
            }

            updateItem(index) {
                it.copy(
                    entityId = savedEntityId,
                    text = result.text.ifBlank { "(No speech detected)" },
                    segments = result.segments,
                    durationMs = result.durationMs,
                    processingTimeMs = result.processingTimeMs,
                    modelSpec = result.modelSpec,
                    detectedLanguage = result.detectedLanguage,
                    isTranscribing = false,
                    statusMessage = "",
                    partialText = "",
                    errorMessage = null,
                )
            }
        }.onFailure { err ->
            updateItem(index) {
                it.copy(
                    isTranscribing = false,
                    statusMessage = "",
                    errorMessage = err.message ?: "Transcription failed",
                )
            }
        }
    }

    private fun updateItem(index: Int, transform: (SharedItemResult) -> SharedItemResult) {
        _uiState.update { state ->
            if (index !in state.items.indices) return@update state
            val updated = state.items.toMutableList()
            updated[index] = transform(updated[index])
            state.copy(items = updated)
        }
    }
}
