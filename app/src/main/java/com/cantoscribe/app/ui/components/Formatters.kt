package com.cantoscribe.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {

    fun formatDurationMs(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    fun formatProcessingBadge(processingMs: Long, durationMs: Long): String {
        val sec = processingMs / 1000.0
        val secLabel = if (sec < 10.0) "%.1fs".format(sec) else "%.0fs".format(sec)
        if (durationMs <= 0L) return secLabel
        val rtf = processingMs.toDouble() / durationMs.toDouble()
        return "$secLabel · %.2f× RT".format(rtf)
    }

    fun formatTimestamp(createdAtMs: Long): String {
        val now = System.currentTimeMillis()
        val diff = now - createdAtMs
        return when {
            diff < 60_000L -> "Just now"
            diff < 3_600_000L -> "${diff / 60_000L}m ago"
            diff < 86_400_000L -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(createdAtMs))
            else -> SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(createdAtMs))
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) "%.2f GB".format(mb / 1024.0) else "%.0f MB".format(mb)
    }

    fun copyToClipboard(context: Context, text: String, label: String = "CantoScribe Transcript") {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun shareText(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share transcript"))
    }
}
