package com.cantoscribe.app.asr

import com.cantoscribe.app.model.ScriptMode
import openccjava.OpenCC

/**
 * Post-processes raw ASR output for Hong Kong Cantonese + English code-switching:
 * 1. Strips special model control tokens (e.g. SenseVoice <|yue|><|NEUTRAL|><|Speech|> and
 *    Qwen3-ASR `language Cantonese<asr_text>` metadata prefixes).
 * 2. Optionally runs CT-Transformer punctuation restoration on raw Simplified+English text.
 * 3. Converts Simplified Chinese runs to Hong Kong Traditional Chinese (OpenCC s2hk) while
 *    leaving English words, acronyms, and numbers completely untouched.
 * 4. Normalizes spacing around code-switched Cantonese/English boundaries.
 */
object TextPostProcessor {

    private val specialTagRegex = Regex("<\\|[^|>]+\\|>")
    private val qwenAsrPrefixRegex = Regex("(?i)\\blanguage\\s+[^<>\\r\\n]{1,40}<asr_text>")
    private val qwenLanguageCaptureRegex = Regex("(?i)\\blanguage\\s+([^<>\\r\\n]{1,40})<asr_text>")
    private val asrTextTagRegex = Regex("(?i)</?asr_text>")
    private val multiSpaceRegex = Regex("[ \\t]{2,}")
    private val spaceBeforeCjkPunctRegex = Regex("\\s+([，。！？；：、）》」』】])")
    private val spaceAfterOpenCjkPunctRegex = Regex("([（《「『【])\\s+")

    @Volatile
    private var s2hkConverter: OpenCC? = null

    private val openCcLock = Any()

    fun stripModelTags(raw: String): String {
        var cleaned = specialTagRegex.replace(raw, "")
        cleaned = qwenAsrPrefixRegex.replace(cleaned, "")
        cleaned = asrTextTagRegex.replace(cleaned, "")
        return cleaned.trim()
    }

    fun extractModelLanguage(raw: String): String {
        val match = qwenLanguageCaptureRegex.find(raw) ?: return ""
        val label = match.groupValues[1].trim()
        return when (label.lowercase()) {
            "", "none" -> ""
            "cantonese", "yue" -> "yue"
            "english", "en" -> "en"
            "chinese", "mandarin", "zh" -> "zh"
            else -> label.lowercase()
        }
    }

    fun formatTranscript(
        rawText: String,
        scriptMode: ScriptMode,
        punctuationRestorer: ((String) -> String)? = null,
    ): String {
        val cleaned = stripModelTags(rawText)
        if (cleaned.isBlank()) return ""

        // Run CT-Transformer punctuation BEFORE s2hk conversion (it was trained on Simplified vocab)
        val punctuated = if (punctuationRestorer != null) {
            runCatching { punctuationRestorer(cleaned) }.getOrDefault(cleaned)
        } else {
            cleaned
        }

        val converted = when (scriptMode) {
            ScriptMode.HK_TRADITIONAL -> convertSimplifiedToHkTraditional(punctuated)
            ScriptMode.SIMPLIFIED -> punctuated
        }

        return polishSpacing(converted)
    }

    fun convertSimplifiedToHkTraditional(text: String): String {
        if (text.isEmpty()) return text
        val converter = s2hkConverter ?: synchronized(openCcLock) {
            s2hkConverter ?: runCatching { OpenCC("s2hk") }.getOrNull()?.also { s2hkConverter = it }
        } ?: return text

        return convertCjkRunsOnly(text, converter)
    }

    /**
     * Converts only contiguous CJK runs through OpenCC so embedded English words, URLs,
     * and punctuation stay untouched.
     */
    internal fun convertCjkRunsOnly(text: String, converter: OpenCC): String {
        val out = StringBuilder(text.length)
        var idx = 0
        while (idx < text.length) {
            val isCjk = isCjkChar(text[idx])
            var end = idx + 1
            while (end < text.length && isCjkChar(text[end]) == isCjk) {
                end++
            }
            val run = text.substring(idx, end)
            if (isCjk) {
                synchronized(openCcLock) {
                    out.append(converter.convert(run))
                }
            } else {
                out.append(run)
            }
            idx = end
        }
        return out.toString()
    }

    internal fun polishSpacing(text: String): String {
        var result = text.trim()
        result = multiSpaceRegex.replace(result, " ")
        result = spaceBeforeCjkPunctRegex.replace(result, "$1")
        result = spaceAfterOpenCjkPunctRegex.replace(result, "$1")
        // Ensure clean single space between adjacent CJK and Latin words when missing or messy
        // Keep natural spacing: e.g. "去Causeway Bay開會" -> "去 Causeway Bay 開會"
        val sb = StringBuilder(result.length + 16)
        for (i in result.indices) {
            val curr = result[i]
            if (i > 0) {
                val prev = result[i - 1]
                if ((isCjkChar(prev) && curr.isLatinLetterOrDigit()) ||
                    (prev.isLatinLetterOrDigit() && isCjkChar(curr))
                ) {
                    sb.append(' ')
                }
            }
            sb.append(curr)
        }
        return multiSpaceRegex.replace(sb.toString(), " ").trim()
    }

    internal fun isCjkChar(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x4E00..0x9FFF) ||
            (code in 0x3400..0x4DBF) ||
            (code in 0xF900..0xFAFF)
    }

    private fun Char.isLatinLetterOrDigit(): Boolean {
        return (this in 'A'..'Z') || (this in 'a'..'z') || (this in '0'..'9')
    }
}
