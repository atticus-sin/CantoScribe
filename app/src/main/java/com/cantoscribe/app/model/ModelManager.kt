package com.cantoscribe.app.model

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

enum class DownloadPhase {
    DOWNLOADING,
    VERIFYING,
    EXTRACTING,
    COMPLETED,
    FAILED,
}

data class ModelDownloadState(
    val modelId: String,
    val title: String,
    val phase: DownloadPhase,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val detail: String = "",
    val errorMessage: String? = null,
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Manages on-device AI model downloads, HTTP Range resume, SHA-256 verification,
 * .tar.bz2 extraction, storage auditing, and clean deletion.
 */
class ModelManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val modelsRoot: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private val tempRoot: File
        get() = File(context.filesDir, "model_downloads").apply { mkdirs() }

    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _downloads = MutableStateFlow<Map<String, ModelDownloadState>>(emptyMap())
    val downloads: StateFlow<Map<String, ModelDownloadState>> = _downloads.asStateFlow()

    private val _installedIds = MutableStateFlow<Set<String>>(emptySet())
    val installedIds: StateFlow<Set<String>> = _installedIds.asStateFlow()

    init {
        refreshInstalledModels()
    }

    fun getModelDir(spec: AsrModelSpec): File = File(modelsRoot, spec.dirName)

    fun getPunctuationDir(): File = File(modelsRoot, PunctuationModelSpec.DIR_NAME)

    fun getPunctuationModelFile(): File = File(getPunctuationDir(), PunctuationModelSpec.MODEL_FILE)

    fun isModelInstalled(spec: AsrModelSpec): Boolean {
        val dir = getModelDir(spec)
        if (!dir.isDirectory) return false
        return spec.requiredFiles.all { rel ->
            val file = File(dir, rel)
            file.isFile && file.length() > 0L
        }
    }

    fun isPunctuationInstalled(): Boolean {
        val f = getPunctuationModelFile()
        return f.isFile && f.length() > 0L
    }

    fun firstInstalledAsrModel(): AsrModelSpec? {
        return AsrModelSpec.entries.firstOrNull { isModelInstalled(it) }
    }

    fun refreshInstalledModels() {
        val found = mutableSetOf<String>()
        for (spec in AsrModelSpec.entries) {
            if (isModelInstalled(spec)) found.add(spec.id)
        }
        if (isPunctuationInstalled()) {
            found.add(PunctuationModelSpec.ID)
        }
        _installedIds.value = found
    }

    fun getInstalledSizeBytes(spec: AsrModelSpec): Long {
        val dir = getModelDir(spec)
        return if (dir.exists()) directorySize(dir) else 0L
    }

    fun totalModelsDiskBytes(): Long {
        return directorySize(modelsRoot)
    }

    fun startAsrModelDownload(spec: AsrModelSpec, alsoDownloadPunctuation: Boolean = !spec.nativePunctuation) {
        if (activeJobs[spec.id]?.isActive == true) return

        val job = scope.launch {
            startDownloadServiceIfPossible()
            try {
                when (val source = spec.downloadSource) {
                    is ModelDownloadSource.TarBz2Archive -> {
                        downloadAndExtractTarBz2(
                            id = spec.id,
                            title = spec.displayName,
                            url = source.url,
                            expectedBytes = source.downloadSizeBytes,
                            targetDir = getModelDir(spec),
                            requiredFiles = spec.requiredFiles,
                        )
                    }
                    is ModelDownloadSource.DirectFiles -> {
                        downloadDirectFiles(
                            id = spec.id,
                            title = spec.displayName,
                            files = source.files,
                            targetDir = getModelDir(spec),
                        )
                    }
                }
                refreshInstalledModels()
                updateDownloadState(
                    ModelDownloadState(
                        modelId = spec.id,
                        title = spec.displayName,
                        phase = DownloadPhase.COMPLETED,
                        bytesDownloaded = 1L,
                        totalBytes = 1L,
                        detail = "Ready offline",
                    )
                )

                if (alsoDownloadPunctuation && !isPunctuationInstalled()) {
                    downloadPunctuationInternal()
                }
            } catch (_: CancellationException) {
                removeDownloadState(spec.id)
            } catch (e: Exception) {
                updateDownloadState(
                    ModelDownloadState(
                        modelId = spec.id,
                        title = spec.displayName,
                        phase = DownloadPhase.FAILED,
                        errorMessage = e.message ?: "Download failed",
                    )
                )
            } finally {
                activeJobs.remove(spec.id)
                refreshInstalledModels()
                stopDownloadServiceIfIdle()
            }
        }
        activeJobs[spec.id] = job
    }

    fun startPunctuationDownload() {
        if (activeJobs[PunctuationModelSpec.ID]?.isActive == true) return
        val job = scope.launch {
            startDownloadServiceIfPossible()
            try {
                downloadPunctuationInternal()
            } catch (_: CancellationException) {
                removeDownloadState(PunctuationModelSpec.ID)
            } catch (e: Exception) {
                updateDownloadState(
                    ModelDownloadState(
                        modelId = PunctuationModelSpec.ID,
                        title = PunctuationModelSpec.DISPLAY_NAME,
                        phase = DownloadPhase.FAILED,
                        errorMessage = e.message ?: "Download failed",
                    )
                )
            } finally {
                activeJobs.remove(PunctuationModelSpec.ID)
                refreshInstalledModels()
                stopDownloadServiceIfIdle()
            }
        }
        activeJobs[PunctuationModelSpec.ID] = job
    }

    private suspend fun downloadPunctuationInternal() {
        downloadAndExtractTarBz2(
            id = PunctuationModelSpec.ID,
            title = PunctuationModelSpec.DISPLAY_NAME,
            url = PunctuationModelSpec.ARCHIVE_URL,
            expectedBytes = PunctuationModelSpec.DOWNLOAD_SIZE_BYTES,
            targetDir = getPunctuationDir(),
            requiredFiles = listOf(PunctuationModelSpec.MODEL_FILE),
        )
        refreshInstalledModels()
        updateDownloadState(
            ModelDownloadState(
                modelId = PunctuationModelSpec.ID,
                title = PunctuationModelSpec.DISPLAY_NAME,
                phase = DownloadPhase.COMPLETED,
                bytesDownloaded = 1L,
                totalBytes = 1L,
                detail = "Ready offline",
            )
        )
    }

    fun cancelDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
        removeDownloadState(modelId)
        stopDownloadServiceIfIdle()
    }

    fun clearError(modelId: String) {
        val current = _downloads.value[modelId]
        if (current?.phase == DownloadPhase.FAILED || current?.phase == DownloadPhase.COMPLETED) {
            removeDownloadState(modelId)
        }
    }

    fun deleteAsrModel(spec: AsrModelSpec) {
        cancelDownload(spec.id)
        getModelDir(spec).deleteRecursively()
        File(tempRoot, "${spec.id}.tar.bz2.part").delete()
        File(tempRoot, "${spec.id}_staging").deleteRecursively()
        refreshInstalledModels()
    }

    fun deletePunctuationModel() {
        cancelDownload(PunctuationModelSpec.ID)
        getPunctuationDir().deleteRecursively()
        File(tempRoot, "${PunctuationModelSpec.ID}.tar.bz2.part").delete()
        File(tempRoot, "${PunctuationModelSpec.ID}_staging").deleteRecursively()
        refreshInstalledModels()
    }

    private suspend fun downloadAndExtractTarBz2(
        id: String,
        title: String,
        url: String,
        expectedBytes: Long,
        targetDir: File,
        requiredFiles: List<String>,
    ) = withContext(Dispatchers.IO) {
        val archiveFile = File(tempRoot, "$id.tar.bz2.part")
        val stagingDir = File(tempRoot, "${id}_staging")

        downloadFileWithResume(
            url = url,
            destination = archiveFile,
            expectedTotalBytes = expectedBytes,
            onProgress = { downloaded, total ->
                updateDownloadState(
                    ModelDownloadState(
                        modelId = id,
                        title = title,
                        phase = DownloadPhase.DOWNLOADING,
                        bytesDownloaded = downloaded,
                        totalBytes = total,
                        detail = formatByteProgress(downloaded, total),
                    )
                )
            },
        )

        coroutineContext.ensureActive()
        updateDownloadState(
            ModelDownloadState(
                modelId = id,
                title = title,
                phase = DownloadPhase.EXTRACTING,
                bytesDownloaded = expectedBytes,
                totalBytes = expectedBytes,
                detail = "Extracting on-device model…",
            )
        )

        stagingDir.deleteRecursively()
        stagingDir.mkdirs()

        extractTarBz2(archiveFile, stagingDir, requiredFiles)

        // Verify required files before swapping atomically
        for (rel in requiredFiles) {
            val f = File(stagingDir, rel)
            require(f.isFile && f.length() > 0L) {
                "Extracted archive is missing required file: $rel"
            }
        }

        if (targetDir.exists()) targetDir.deleteRecursively()
        if (!stagingDir.renameTo(targetDir)) {
            stagingDir.copyRecursively(targetDir, overwrite = true)
            stagingDir.deleteRecursively()
        }
        archiveFile.delete()
    }

    private suspend fun downloadDirectFiles(
        id: String,
        title: String,
        files: List<RemoteModelFile>,
        targetDir: File,
    ) = withContext(Dispatchers.IO) {
        val stagingDir = File(tempRoot, "${id}_staging").apply { mkdirs() }
        val totalAllBytes = files.sumOf { it.expectedSizeBytes }
        var completedBytesBefore = 0L

        for ((index, remote) in files.withIndex()) {
            coroutineContext.ensureActive()
            val finalFile = File(stagingDir, remote.relativePath).apply { parentFile?.mkdirs() }
            val partFile = File(stagingDir, "${remote.relativePath}.part").apply { parentFile?.mkdirs() }

            if (finalFile.isFile && finalFile.length() == remote.expectedSizeBytes) {
                // Already downloaded & verified in an earlier resumed attempt
                completedBytesBefore += remote.expectedSizeBytes
                continue
            }

            val fileLabel = "${remote.relativePath.substringAfterLast('/')} (${index + 1}/${files.size})"
            downloadFileWithResume(
                url = remote.url,
                destination = partFile,
                expectedTotalBytes = remote.expectedSizeBytes,
                onProgress = { fileDone, _ ->
                    val combined = completedBytesBefore + fileDone
                    updateDownloadState(
                        ModelDownloadState(
                            modelId = id,
                            title = title,
                            phase = DownloadPhase.DOWNLOADING,
                            bytesDownloaded = combined,
                            totalBytes = totalAllBytes,
                            detail = "$fileLabel · ${formatByteProgress(combined, totalAllBytes)}",
                        )
                    )
                },
            )

            coroutineContext.ensureActive()
            if (remote.expectedSha256 != null) {
                updateDownloadState(
                    ModelDownloadState(
                        modelId = id,
                        title = title,
                        phase = DownloadPhase.VERIFYING,
                        bytesDownloaded = completedBytesBefore + partFile.length(),
                        totalBytes = totalAllBytes,
                        detail = "Verifying ${remote.relativePath.substringAfterLast('/')}…",
                    )
                )
                val actualHash = sha256Hex(partFile)
                if (!actualHash.equals(remote.expectedSha256, ignoreCase = true)) {
                    partFile.delete()
                    throw IllegalStateException(
                        "Checksum mismatch for ${remote.relativePath}. Please retry download."
                    )
                }
            }

            if (finalFile.exists()) finalFile.delete()
            check(partFile.renameTo(finalFile)) { "Failed to finalize ${remote.relativePath}" }
            completedBytesBefore += finalFile.length()
        }

        if (targetDir.exists()) targetDir.deleteRecursively()
        if (!stagingDir.renameTo(targetDir)) {
            stagingDir.copyRecursively(targetDir, overwrite = true)
            stagingDir.deleteRecursively()
        }
    }

    private suspend fun downloadFileWithResume(
        url: String,
        destination: File,
        expectedTotalBytes: Long,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        destination.parentFile?.mkdirs()
        var existingLength = if (destination.exists()) destination.length() else 0L
        if (expectedTotalBytes > 0L && existingLength > expectedTotalBytes) {
            destination.delete()
            existingLength = 0L
        }

        val reqBuilder = Request.Builder().url(url)
        if (existingLength > 0L) {
            reqBuilder.header("Range", "bytes=$existingLength-")
        }

        val call = httpClient.newCall(reqBuilder.build())
        call.execute().use { response ->
            val isPartial = response.code == 206
            if (!response.isSuccessful) {
                if (response.code == 416 && existingLength > 0L) {
                    // Range not satisfiable: file may already be complete or stale; restart cleanly
                    destination.delete()
                    return@use downloadFileWithResume(url, destination, expectedTotalBytes, onProgress)
                }
                throw IllegalStateException("HTTP ${response.code} downloading model")
            }

            val body = response.body ?: throw IllegalStateException("Empty HTTP response body")
            val contentLength = body.contentLength()
            val startOffset = if (isPartial) existingLength else 0L
            val totalBytes = when {
                contentLength > 0L -> startOffset + contentLength
                expectedTotalBytes > 0L -> expectedTotalBytes
                else -> 0L
            }

            body.byteStream().use { input ->
                FileOutputStream(destination, isPartial).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = startOffset
                    var lastEmit = 0L
                    onProgress(downloaded, totalBytes)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || downloaded == totalBytes) {
                            onProgress(downloaded, totalBytes)
                            lastEmit = now
                        }
                    }
                    output.flush()
                    onProgress(downloaded, totalBytes)
                }
            }
        }
    }

    private suspend fun extractTarBz2(
        archiveFile: File,
        stagingDir: File,
        requiredFiles: List<String>,
    ) = withContext(Dispatchers.IO) {
        val canonicalStaging = stagingDir.canonicalPath
        val requiredSet = requiredFiles.toSet()

        BufferedInputStream(FileInputStream(archiveFile), 64 * 1024).use { fileIn ->
            BZip2CompressorInputStream(fileIn).use { bzIn ->
                TarArchiveInputStream(bzIn).use { tarIn ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val entry = tarIn.nextEntry ?: break
                        if (entry.isDirectory) continue

                        // Strip leading root directory from tar entry (e.g. "sherpa-onnx-.../model.int8.onnx")
                        val normalized = entry.name.removePrefix("./").trimStart('/')
                        val relativePath = if ('/' in normalized) {
                            normalized.substringAfter('/')
                        } else {
                            normalized
                        }
                        if (relativePath.isBlank()) continue

                        // Skip test_wavs and non-required clutter to save storage on device
                        if (relativePath.startsWith("test_wavs/") ||
                            (requiredSet.isNotEmpty() && relativePath !in requiredSet)
                        ) {
                            continue
                        }

                        val outFile = File(stagingDir, relativePath)
                        require(outFile.canonicalPath.startsWith(canonicalStaging + File.separator)) {
                            "Blocked unsafe archive path: $relativePath"
                        }
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { out ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = tarIn.read(buffer)
                                if (n == -1) break
                                out.write(buffer, 0, n)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun updateDownloadState(state: ModelDownloadState) {
        _downloads.update { it + (state.modelId to state) }
    }

    private fun removeDownloadState(modelId: String) {
        _downloads.update { it - modelId }
    }

    private fun startDownloadServiceIfPossible() {
        runCatching {
            val intent = Intent(context, ModelDownloadService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun stopDownloadServiceIfIdle() {
        if (activeJobs.isEmpty()) {
            runCatching {
                context.stopService(Intent(context, ModelDownloadService::class.java))
            }
        }
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    companion object {
        fun formatByteProgress(downloaded: Long, total: Long): String {
            val dlMb = downloaded / (1024.0 * 1024.0)
            return if (total > 0L) {
                val totMb = total / (1024.0 * 1024.0)
                if (totMb >= 1000.0) {
                    "%.2f / %.2f GB".format(dlMb / 1024.0, totMb / 1024.0)
                } else {
                    "%.0f / %.0f MB".format(dlMb, totMb)
                }
            } else {
                "%.1f MB".format(dlMb)
            }
        }
    }
}
