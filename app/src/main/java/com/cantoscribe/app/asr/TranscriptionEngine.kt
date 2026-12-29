package com.cantoscribe.app.asr

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.cantoscribe.app.audio.AudioDecoder
import com.cantoscribe.app.audio.DecodedAudio
import com.cantoscribe.app.model.AsrArchitecture
import com.cantoscribe.app.model.AsrModelSpec
import com.cantoscribe.app.model.LanguageMode
import com.cantoscribe.app.model.ModelManager
import com.cantoscribe.app.model.ScriptMode
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflinePunctuation
import com.k2fsa.sherpa.onnx.OfflinePunctuationConfig
import com.k2fsa.sherpa.onnx.OfflinePunctuationModelConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.min

data class TranscriptSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val detectedLang: String = "",
)

data class TranscriptionResult(
    val text: String,
    val rawText: String,
    val segments: List<TranscriptSegment>,
    val durationMs: Long,
    val processingTimeMs: Long,
    val modelSpec: AsrModelSpec,
    val detectedLanguage: String,
    val punctuationApplied: Boolean,
)

sealed interface TranscriptionProgress {
    data object DecodingAudio : TranscriptionProgress
    data class LoadingModel(val modelName: String) : TranscriptionProgress
    data object SegmentingSpeech : TranscriptionProgress
    data class Transcribing(val currentSegment: Int, val totalSegments: Int, val partialText: String) : TranscriptionProgress
    data object FormattingText : TranscriptionProgress
}

data class TranscriptionOptions(
    val modelSpec: AsrModelSpec,
    val languageMode: LanguageMode,
    val scriptMode: ScriptMode,
    val enablePunctuation: Boolean,
    val numThreads: Int,
    val autoUnloadMinutes: Int,
)

/**
 * Thread-safe, 100% on-device Sherpa-ONNX transcription engine tailored for
 * Hong Kong Cantonese + English code-switching voice messages.
 */
class TranscriptionEngine(
    private val context: Context,
    private val modelManager: ModelManager,
) {
    private val mutex = Mutex()
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var loadedRecognizer: OfflineRecognizer? = null
    private var loadedKey: LoadedModelKey? = null
    private var loadedPunctuation: OfflinePunctuation? = null
    private var unloadJob: Job? = null

    private data class LoadedModelKey(
        val modelId: String,
        val languageModeId: String,
        val numThreads: Int,
    )

    private data class AudioChunk(
        val startMs: Long,
        val endMs: Long,
        val samples: FloatArray,
    )

    suspend fun transcribeFile(
        audioFile: File,
        options: TranscriptionOptions,
        onProgress: (TranscriptionProgress) -> Unit = {},
    ): TranscriptionResult = withContext(Dispatchers.IO) {
        val totalStart = SystemClock.elapsedRealtime()

        onProgress(TranscriptionProgress.DecodingAudio)
        val decoded = AudioDecoder.decodeTo16kMono(audioFile)
        coroutineContext.ensureActive()

        if (decoded.samples.isEmpty()) {
            throw IllegalArgumentException("Audio clip contains no decodable audio samples.")
        }

        val modelDir = modelManager.getModelDir(options.modelSpec)
        require(modelManager.isModelInstalled(options.modelSpec)) {
            "${options.modelSpec.displayName} is not downloaded yet."
        }

        mutex.withLock {
            unloadJob?.cancel()

            onProgress(TranscriptionProgress.LoadingModel(options.modelSpec.shortName))
            val recognizer = ensureRecognizerLocked(
                spec = options.modelSpec,
                modelDir = modelDir,
                languageMode = options.languageMode,
                numThreads = options.numThreads.coerceIn(1, 8),
            )
            coroutineContext.ensureActive()

            onProgress(TranscriptionProgress.SegmentingSpeech)
            val chunks = segmentAudioWithVad(
                samples = decoded.samples,
                sampleRate = decoded.sampleRate,
                maxChunkSec = options.modelSpec.recommendedMaxChunkSec,
            )
            coroutineContext.ensureActive()

            val needsPunctuation = !options.modelSpec.nativePunctuation &&
                options.enablePunctuation &&
                modelManager.isPunctuationInstalled()

            val punctuator = if (needsPunctuation) {
                ensurePunctuationLocked()
            } else {
                null
            }

            val rawParts = mutableListOf<String>()
            val formattedSegments = mutableListOf<TranscriptSegment>()
            var detectedLang = ""

            for ((index, chunk) in chunks.withIndex()) {
                coroutineContext.ensureActive()
                val stream = recognizer.createStream()
                val result = try {
                    stream.acceptWaveform(chunk.samples, decoded.sampleRate)
                    recognizer.decode(stream)
                    recognizer.getResult(stream)
                } finally {
                    stream.release()
                }

                val rawPiece = TextPostProcessor.stripModelTags(result.text)
                val chunkLang = result.lang.replace("<|", "").replace("|>", "").ifBlank {
                    TextPostProcessor.extractModelLanguage(result.text)
                }
                if (detectedLang.isBlank() && chunkLang.isNotBlank()) {
                    detectedLang = chunkLang
                }

                if (rawPiece.isNotBlank()) {
                    rawParts.add(rawPiece)
                    val formattedPiece = TextPostProcessor.formatTranscript(
                        rawText = rawPiece,
                        scriptMode = options.scriptMode,
                        punctuationRestorer = punctuator?.let { p -> { s -> p.addPunctuation(s) } },
                    )
                    formattedSegments.add(
                        TranscriptSegment(
                            startMs = chunk.startMs,
                            endMs = chunk.endMs,
                            text = formattedPiece,
                            detectedLang = chunkLang,
                        )
                    )
                }

                onProgress(
                    TranscriptionProgress.Transcribing(
                        currentSegment = index + 1,
                        totalSegments = chunks.size,
                        partialText = formattedSegments.joinToString("\n") { it.text },
                    )
                )
            }

            onProgress(TranscriptionProgress.FormattingText)
            val joinedRaw = rawParts.joinToString(" ").trim()
            val fullText = if (formattedSegments.size <= 1) {
                formattedSegments.firstOrNull()?.text.orEmpty()
            } else {
                joinSegmentsNaturally(formattedSegments.map { it.text })
            }

            scheduleAutoUnloadLocked(options.autoUnloadMinutes)

            val elapsedMs = (SystemClock.elapsedRealtime() - totalStart).coerceAtLeast(1L)
            TranscriptionResult(
                text = fullText,
                rawText = joinedRaw,
                segments = formattedSegments,
                durationMs = decoded.durationMs,
                processingTimeMs = elapsedMs,
                modelSpec = options.modelSpec,
                detectedLanguage = detectedLang.ifBlank {
                    when (options.languageMode) {
                        LanguageMode.ENGLISH -> "en"
                        else -> "yue"
                    }
                },
                punctuationApplied = options.modelSpec.nativePunctuation || punctuator != null,
            )
        }
    }

    fun unloadModelsAsync() {
        engineScope.launch {
            mutex.withLock {
                releaseAllLocked()
            }
        }
    }

    private fun ensureRecognizerLocked(
        spec: AsrModelSpec,
        modelDir: File,
        languageMode: LanguageMode,
        numThreads: Int,
    ): OfflineRecognizer {
        val desiredKey = LoadedModelKey(
            modelId = spec.id,
            languageModeId = if (spec.architecture == AsrArchitecture.SENSE_VOICE) languageMode.id else "auto",
            numThreads = numThreads,
        )
        val existing = loadedRecognizer
        if (existing != null && loadedKey == desiredKey) {
            return existing
        }

        releaseRecognizerLocked()

        val modelConfig = when (spec.architecture) {
            AsrArchitecture.SENSE_VOICE -> {
                val senseVoiceConfig = OfflineSenseVoiceModelConfig(
                    model = File(modelDir, "model.int8.onnx").absolutePath,
                    language = languageMode.senseVoiceCode,
                    useInverseTextNormalization = true,
                )
                OfflineModelConfig(
                    senseVoice = senseVoiceConfig,
                    tokens = File(modelDir, "tokens.txt").absolutePath,
                    numThreads = numThreads,
                    provider = "cpu",
                    debug = false,
                )
            }

            AsrArchitecture.QWEN3_ASR -> {
                val qwenConfig = OfflineQwen3AsrModelConfig(
                    convFrontend = File(modelDir, "conv_frontend.onnx").absolutePath,
                    encoder = File(modelDir, "encoder.int8.onnx").absolutePath,
                    decoder = File(modelDir, "decoder.int8.onnx").absolutePath,
                    tokenizer = File(modelDir, "tokenizer").absolutePath,
                    maxTotalLen = 512,
                    maxNewTokens = 220,
                    temperature = 1e-6f,
                    topP = 0.8f,
                    seed = 42,
                    hotwords = "",
                )
                OfflineModelConfig(
                    qwen3Asr = qwenConfig,
                    tokens = "",
                    numThreads = numThreads,
                    provider = "cpu",
                    debug = false,
                )
            }
        }

        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = DecodedAudio.TARGET_SAMPLE_RATE, featureDim = 80),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search",
        )

        val created = OfflineRecognizer(assetManager = null, config = config)
        loadedRecognizer = created
        loadedKey = desiredKey
        return created
    }

    private fun ensurePunctuationLocked(): OfflinePunctuation? {
        loadedPunctuation?.let { return it }
        val punctFile = modelManager.getPunctuationModelFile()
        if (!punctFile.exists()) return null

        return runCatching {
            val config = OfflinePunctuationConfig(
                model = OfflinePunctuationModelConfig(
                    ctTransformer = punctFile.absolutePath,
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                )
            )
            OfflinePunctuation(assetManager = null, config = config).also {
                loadedPunctuation = it
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to initialize CT-Transformer punctuation model: ${err.message}")
        }.getOrNull()
    }

    /**
     * Uses bundled Silero VAD to locate speech regions and merge adjacent utterances
     * into natural chunks capped at [maxChunkSec] seconds.
     * Short clips (< maxChunkSec) run directly as a single chunk to preserve sentence context.
     */
    private fun segmentAudioWithVad(
        samples: FloatArray,
        sampleRate: Int,
        maxChunkSec: Float,
    ): List<AudioChunk> {
        val totalDurationSec = samples.size.toFloat() / sampleRate.toFloat()
        if (totalDurationSec <= maxChunkSec) {
            return listOf(
                AudioChunk(
                    startMs = 0L,
                    endMs = (totalDurationSec * 1000f).toLong(),
                    samples = samples,
                )
            )
        }

        val vadSegments = runSileroVad(samples, sampleRate, maxChunkSec)
        if (vadSegments.isEmpty()) {
            // Fallback for very quiet speech: clean fixed-size slices with 0.5s overlap
            return fixedWindowChunks(samples, sampleRate, maxChunkSec)
        }

        // Merge consecutive speech segments up to maxChunkSec so sentences stay natural
        val merged = mutableListOf<AudioChunk>()
        val maxSamples = (maxChunkSec * sampleRate).toInt()
        var currentStartMs = vadSegments.first().startMs
        var currentEndMs = vadSegments.first().endMs
        val buffer = ArrayList<FloatArray>()
        var bufferSamples = 0

        fun flushBuffer() {
            if (bufferSamples == 0) return
            val combined = FloatArray(bufferSamples)
            var offset = 0
            for (arr in buffer) {
                arr.copyInto(combined, destinationOffset = offset)
                offset += arr.size
            }
            merged.add(AudioChunk(currentStartMs, currentEndMs, combined))
            buffer.clear()
            bufferSamples = 0
        }

        for (seg in vadSegments) {
            val pauseMs = seg.startMs - currentEndMs
            if (bufferSamples > 0 && (bufferSamples + seg.samples.size > maxSamples || pauseMs > 3_000L)) {
                flushBuffer()
                currentStartMs = seg.startMs
            }
            if (bufferSamples == 0) {
                currentStartMs = seg.startMs
            }
            buffer.add(seg.samples)
            bufferSamples += seg.samples.size
            currentEndMs = seg.endMs
        }
        flushBuffer()

        return if (merged.isEmpty()) fixedWindowChunks(samples, sampleRate, maxChunkSec) else merged
    }

    private fun runSileroVad(
        samples: FloatArray,
        sampleRate: Int,
        maxSpeechSec: Float,
    ): List<AudioChunk> {
        val windowSize = 512
        val vadConfig = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = VAD_ASSET_NAME,
                threshold = 0.45f,
                minSilenceDuration = 0.35f,
                minSpeechDuration = 0.20f,
                windowSize = windowSize,
                maxSpeechDuration = maxSpeechSec,
            ),
            sampleRate = sampleRate,
            numThreads = 1,
            provider = "cpu",
            debug = false,
        )

        val vad = runCatching { Vad(assetManager = context.assets, config = vadConfig) }
            .onFailure { Log.w(TAG, "Silero VAD init failed, falling back to fixed windows", it) }
            .getOrNull() ?: return emptyList()

        val chunks = mutableListOf<AudioChunk>()
        try {
            var offset = 0
            val frame = FloatArray(windowSize)
            while (offset < samples.size) {
                val count = min(windowSize, samples.size - offset)
                if (count == windowSize) {
                    samples.copyInto(frame, 0, offset, offset + windowSize)
                } else {
                    frame.fill(0f)
                    samples.copyInto(frame, 0, offset, offset + count)
                }
                vad.acceptWaveform(frame)
                drainVad(vad, sampleRate, chunks)
                offset += windowSize
            }
            vad.flush()
            drainVad(vad, sampleRate, chunks)
        } finally {
            vad.release()
        }
        return chunks
    }

    private fun drainVad(vad: Vad, sampleRate: Int, out: MutableList<AudioChunk>) {
        while (!vad.empty()) {
            val seg = vad.front()
            vad.pop()
            if (seg.samples.isNotEmpty()) {
                val startMs = (seg.start * 1000L) / sampleRate
                val endMs = startMs + ((seg.samples.size * 1000L) / sampleRate)
                out.add(AudioChunk(startMs, endMs, seg.samples))
            }
        }
    }

    private fun fixedWindowChunks(
        samples: FloatArray,
        sampleRate: Int,
        maxChunkSec: Float,
    ): List<AudioChunk> {
        val chunkSamples = (maxChunkSec * sampleRate).toInt().coerceAtLeast(sampleRate * 5)
        val overlapSamples = (0.4f * sampleRate).toInt()
        val step = (chunkSamples - overlapSamples).coerceAtLeast(sampleRate)
        val result = mutableListOf<AudioChunk>()
        var start = 0
        while (start < samples.size) {
            val end = min(samples.size, start + chunkSamples)
            result.add(
                AudioChunk(
                    startMs = (start * 1000L) / sampleRate,
                    endMs = (end * 1000L) / sampleRate,
                    samples = samples.copyOfRange(start, end),
                )
            )
            if (end >= samples.size) break
            start += step
        }
        return result
    }

    private fun joinSegmentsNaturally(parts: List<String>): String {
        val sb = StringBuilder()
        for (part in parts) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            if (sb.isNotEmpty()) {
                val last = sb.last()
                val first = trimmed.first()
                if (TextPostProcessor.isCjkChar(last) && TextPostProcessor.isCjkChar(first)) {
                    sb.append('，')
                } else if (last !in "，。！？；：.!?,;:\n") {
                    sb.append(' ')
                }
            }
            sb.append(trimmed)
        }
        return sb.toString()
    }

    private fun scheduleAutoUnloadLocked(autoUnloadMinutes: Int) {
        unloadJob?.cancel()
        if (autoUnloadMinutes <= 0) return
        unloadJob = engineScope.launch {
            delay(autoUnloadMinutes * 60_000L)
            mutex.withLock {
                releaseAllLocked()
            }
        }
    }

    private fun releaseRecognizerLocked() {
        runCatching { loadedRecognizer?.release() }
        loadedRecognizer = null
        loadedKey = null
    }

    private fun releaseAllLocked() {
        releaseRecognizerLocked()
        runCatching { loadedPunctuation?.release() }
        loadedPunctuation = null
    }

    companion object {
        private const val TAG = "TranscriptionEngine"
        private const val VAD_ASSET_NAME = "silero_vad.int8.onnx"
    }
}
