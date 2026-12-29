package com.cantoscribe.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.cantoscribe.app.asr.TranscriptSegment
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "transcripts")
data class TranscriptEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val displayName: String,
    val sourceApp: String,
    val audioFilePath: String?,
    val transcriptText: String,
    val rawText: String,
    val segmentsJson: String,
    val modelId: String,
    val detectedLanguage: String,
    val durationMs: Long,
    val processingTimeMs: Long,
    val createdAtMs: Long,
    val isPinned: Boolean = false,
) {
    fun parsedSegments(): List<TranscriptSegment> {
        if (segmentsJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(segmentsJson)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        TranscriptSegment(
                            startMs = obj.optLong("startMs", 0L),
                            endMs = obj.optLong("endMs", 0L),
                            text = obj.optString("text", ""),
                            detectedLang = obj.optString("lang", ""),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        fun encodeSegments(segments: List<TranscriptSegment>): String {
            val arr = JSONArray()
            for (seg in segments) {
                arr.put(
                    JSONObject().apply {
                        put("startMs", seg.startMs)
                        put("endMs", seg.endMs)
                        put("text", seg.text)
                        put("lang", seg.detectedLang)
                    }
                )
            }
            return arr.toString()
        }
    }
}
