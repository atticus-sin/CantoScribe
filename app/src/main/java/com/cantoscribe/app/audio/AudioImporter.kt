package com.cantoscribe.app.audio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.util.UUID

data class ImportedAudio(
    val file: File,
    val displayName: String,
    val sourceApp: String,
    val mimeType: String?,
)

/**
 * Copies incoming shared Content URIs into app-private storage while temporary URI
 * permissions are active, and infers a clean source label (WhatsApp, Signal, Telegram, etc.).
 */
class AudioImporter(private val context: Context) {

    private val audioDir: File
        get() = File(context.filesDir, "audio").apply { mkdirs() }

    fun importUri(uri: Uri, intentMimeType: String? = null, referrerPackage: String? = null): ImportedAudio {
        val resolvedMime = intentMimeType?.takeIf { it != "*/*" }
            ?: context.contentResolver.getType(uri)
        val rawName = queryDisplayName(uri)
        val ext = inferExtension(rawName, resolvedMime)
        val targetFile = File(audioDir, "voice_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext")

        context.contentResolver.openInputStream(uri)?.use { input ->
            targetFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        } ?: throw IllegalArgumentException("Could not open shared audio stream.")

        if (targetFile.length() == 0L) {
            targetFile.delete()
            throw IllegalArgumentException("Shared audio file was empty.")
        }

        val sourceApp = inferSourceApp(uri, rawName, referrerPackage)
        val friendlyName = rawName?.takeIf { it.isNotBlank() } ?: "$sourceApp Voice Note.$ext"

        return ImportedAudio(
            file = targetFile,
            displayName = friendlyName,
            sourceApp = sourceApp,
            mimeType = resolvedMime,
        )
    }

    fun createRecordingFile(): File {
        return File(audioDir, "rec_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.wav")
    }

    fun deleteFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    fun clearAllAudioCache(): Int {
        val files = audioDir.listFiles() ?: return 0
        var deleted = 0
        for (f in files) {
            if (f.delete()) deleted++
        }
        return deleted
    }

    fun totalCacheSizeBytes(): Long {
        return audioDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun inferExtension(displayName: String?, mimeType: String?): String {
        val fromName = displayName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.length in 2..5 }
        if (fromName != null) return fromName

        return when {
            mimeType == null -> "ogg"
            mimeType.contains("opus", ignoreCase = true) -> "opus"
            mimeType.contains("ogg", ignoreCase = true) -> "ogg"
            mimeType.contains("aac", ignoreCase = true) -> "aac"
            mimeType.contains("mp4", ignoreCase = true) || mimeType.contains("m4a", ignoreCase = true) -> "m4a"
            mimeType.contains("mpeg", ignoreCase = true) -> "mp3"
            mimeType.contains("wav", ignoreCase = true) -> "wav"
            mimeType.contains("amr", ignoreCase = true) -> "amr"
            mimeType.contains("flac", ignoreCase = true) -> "flac"
            mimeType.contains("webm", ignoreCase = true) -> "webm"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: "audio"
        }
    }

    companion object {
        internal fun inferSourceApp(uri: Uri?, displayName: String?, referrerPackage: String?): String {
            val haystack = listOfNotNull(
                referrerPackage,
                uri?.authority,
                uri?.toString(),
                displayName,
            ).joinToString(" ").lowercase()

            return when {
                "whatsapp" in haystack || Regex("ptt-\\d+-wa\\d+").containsMatchIn(haystack) -> "WhatsApp"
                "signal" in haystack || "thoughtcrime.securesms" in haystack -> "Signal"
                "telegram" in haystack || "org.telegram" in haystack -> "Telegram"
                "tencent.mm" in haystack || "wechat" in haystack -> "WeChat"
                "recorder" in haystack -> "Pixel Recorder"
                "line" in haystack && "naver" in haystack -> "LINE"
                "discord" in haystack -> "Discord"
                else -> "Voice Note"
            }
        }
    }
}
