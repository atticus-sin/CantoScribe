package com.cantoscribe.app.model

enum class LanguageMode(
    val id: String,
    val label: String,
    val subtitle: String,
    val senseVoiceCode: String,
) {
    AUTO(
        id = "auto",
        label = "Auto (Cantonese + English)",
        subtitle = "Best for mixed HK Cantonese & English voice notes",
        senseVoiceCode = "auto",
    ),
    CANTONESE(
        id = "yue",
        label = "Cantonese Priority (廣東話)",
        subtitle = "Forces Cantonese detection on short or heavily code-switched clips",
        senseVoiceCode = "yue",
    ),
    ENGLISH(
        id = "en",
        label = "English",
        subtitle = "Biases SenseVoice toward English",
        senseVoiceCode = "en",
    );

    companion object {
        fun fromId(id: String): LanguageMode = entries.find { it.id == id } ?: AUTO
    }
}

enum class ScriptMode(
    val id: String,
    val label: String,
    val subtitle: String,
) {
    HK_TRADITIONAL(
        id = "hk_trad",
        label = "Hong Kong Traditional (繁體·香港)",
        subtitle = "OpenCC s2hk — colloquial Cantonese characters + untouched English",
    ),
    SIMPLIFIED(
        id = "simplified",
        label = "Simplified Chinese (簡體)",
        subtitle = "Keep raw Simplified Chinese output + English",
    );

    companion object {
        fun fromId(id: String): ScriptMode = entries.find { it.id == id } ?: HK_TRADITIONAL
    }
}

data class RemoteModelFile(
    val relativePath: String,
    val url: String,
    val expectedSizeBytes: Long,
    val expectedSha256: String? = null,
)

sealed interface ModelDownloadSource {
    data class TarBz2Archive(
        val url: String,
        val archiveRootFolder: String,
        val downloadSizeBytes: Long,
    ) : ModelDownloadSource

    data class DirectFiles(
        val files: List<RemoteModelFile>,
    ) : ModelDownloadSource
}

enum class AsrArchitecture {
    SENSE_VOICE,
    QWEN3_ASR,
}

enum class AsrModelSpec(
    val id: String,
    val displayName: String,
    val shortName: String,
    val badge: String,
    val description: String,
    val architecture: AsrArchitecture,
    val dirName: String,
    val diskSizeMb: Int,
    val downloadSizeMb: Int,
    val nativePunctuation: Boolean,
    val requiredFiles: List<String>,
    val downloadSource: ModelDownloadSource,
    val recommendedMaxChunkSec: Float,
) {
    SENSE_VOICE_YUE(
        id = "sensevoice_yue_2025",
        displayName = "SenseVoice Cantonese (Fast)",
        shortName = "SenseVoice",
        badge = "Fast · ~1-2s",
        description = "Fine-tuned on 21.8k hrs of Cantonese (WenetSpeech-Yue) + English/Mandarin. Ultra-fast on Tensor G6 (~227 MB).",
        architecture = AsrArchitecture.SENSE_VOICE,
        dirName = "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09",
        diskSizeMb = 227,
        downloadSizeMb = 166,
        nativePunctuation = false,
        requiredFiles = listOf("model.int8.onnx", "tokens.txt"),
        downloadSource = ModelDownloadSource.TarBz2Archive(
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.tar.bz2",
            archiveRootFolder = "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09",
            downloadSizeBytes = 165_783_878L,
        ),
        recommendedMaxChunkSec = 24f,
    ),

    QWEN3_ASR_0_6B(
        id = "qwen3_asr_0_6b",
        displayName = "Qwen3-ASR 0.6B (Balanced)",
        shortName = "Qwen3 0.6B",
        badge = "HK Kongish · Punctuated",
        description = "Official Qwen3-ASR 0.6B INT8 with native Hong Kong Cantonese + English code-switching and built-in punctuation (~940 MB).",
        architecture = AsrArchitecture.QWEN3_ASR,
        dirName = "sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25",
        diskSizeMb = 942,
        downloadSizeMb = 879,
        nativePunctuation = true,
        requiredFiles = listOf(
            "conv_frontend.onnx",
            "encoder.int8.onnx",
            "decoder.int8.onnx",
            "tokenizer/vocab.json",
            "tokenizer/merges.txt",
            "tokenizer/tokenizer_config.json",
        ),
        downloadSource = ModelDownloadSource.TarBz2Archive(
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25.tar.bz2",
            archiveRootFolder = "sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25",
            downloadSizeBytes = 878_702_423L,
        ),
        recommendedMaxChunkSec = 20f,
    ),

    QWEN3_ASR_1_7B(
        id = "qwen3_asr_1_7b",
        displayName = "Qwen3-ASR 1.7B (Max Accuracy)",
        shortName = "Qwen3 1.7B",
        badge = "Best HK Cantonese+Eng",
        description = "Highest open-source Cantonese-English code-switching accuracy (~15% CER). Built for high-RAM phones like Pixel 11 Pro XL (~2.3 GB).",
        architecture = AsrArchitecture.QWEN3_ASR,
        dirName = "sherpa-onnx-qwen3-asr-1.7B-int8-69eb686",
        diskSizeMb = 2295,
        downloadSizeMb = 2295,
        nativePunctuation = true,
        requiredFiles = listOf(
            "conv_frontend.onnx",
            "encoder.int8.onnx",
            "decoder.int8.onnx",
            "tokenizer/vocab.json",
            "tokenizer/merges.txt",
            "tokenizer/tokenizer_config.json",
        ),
        downloadSource = ModelDownloadSource.DirectFiles(
            files = listOf(
                RemoteModelFile(
                    relativePath = "conv_frontend.onnx",
                    url = "https://huggingface.co/thieunv-asilla/sherpa-onnx-qwen3-asr-1.7B-int8/resolve/69eb686fd94a4a865bb5340a3d6ac0d7f1fec0d5/conv_frontend.onnx",
                    expectedSizeBytes = 48_080_441L,
                    expectedSha256 = "3cb27a9fe94d95c938e476f2012b21aba2ec0bfceef33b0e58acd208946bafdd",
                ),
                RemoteModelFile(
                    relativePath = "encoder.int8.onnx",
                    url = "https://huggingface.co/thieunv-asilla/sherpa-onnx-qwen3-asr-1.7B-int8/resolve/69eb686fd94a4a865bb5340a3d6ac0d7f1fec0d5/encoder.int8.onnx",
                    expectedSizeBytes = 314_222_162L,
                    expectedSha256 = "a5deedae034ece715de8ed204378d8c77f889af3a60c2566581135e84cced7cd",
                ),
                RemoteModelFile(
                    relativePath = "decoder.int8.onnx",
                    url = "https://huggingface.co/thieunv-asilla/sherpa-onnx-qwen3-asr-1.7B-int8/resolve/69eb686fd94a4a865bb5340a3d6ac0d7f1fec0d5/decoder.int8.onnx",
                    expectedSizeBytes = 2_037_458_645L,
                    expectedSha256 = "c43c853fa6e97d08365cb8a5502b360b595cd43c00dc60e4d8ca7cc18cad460b",
                ),
                RemoteModelFile(
                    relativePath = "tokenizer/merges.txt",
                    url = "https://huggingface.co/thieunv-asilla/sherpa-onnx-qwen3-asr-1.7B-int8/resolve/69eb686fd94a4a865bb5340a3d6ac0d7f1fec0d5/tokenizer/merges.txt",
                    expectedSizeBytes = 1_671_853L,
                ),
                RemoteModelFile(
                    relativePath = "tokenizer/tokenizer_config.json",
                    url = "https://huggingface.co/thieunv-asilla/sherpa-onnx-qwen3-asr-1.7B-int8/resolve/69eb686fd94a4a865bb5340a3d6ac0d7f1fec0d5/tokenizer/tokenizer_config.json",
                    expectedSizeBytes = 12_487L,
                ),
                RemoteModelFile(
                    relativePath = "tokenizer/vocab.json",
                    url = "https://huggingface.co/thieunv-asilla/sherpa-onnx-qwen3-asr-1.7B-int8/resolve/69eb686fd94a4a865bb5340a3d6ac0d7f1fec0d5/tokenizer/vocab.json",
                    expectedSizeBytes = 2_776_833L,
                ),
            )
        ),
        recommendedMaxChunkSec = 20f,
    );

    companion object {
        val DEFAULT = SENSE_VOICE_YUE
        fun fromId(id: String): AsrModelSpec = entries.find { it.id == id } ?: DEFAULT
    }
}

object PunctuationModelSpec {
    const val ID = "punct_ct_transformer_zh_en"
    const val DISPLAY_NAME = "Chinese + English Punctuation"
    const val DIR_NAME = "sherpa-onnx-punct-ct-transformer-zh-en-vocab272727-2024-04-12-int8"
    const val MODEL_FILE = "model.int8.onnx"
    const val DOWNLOAD_SIZE_MB = 65
    const val DISK_SIZE_MB = 72
    const val DOWNLOAD_SIZE_BYTES = 64_717_756L
    const val ARCHIVE_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/punctuation-models/sherpa-onnx-punct-ct-transformer-zh-en-vocab272727-2024-04-12-int8.tar.bz2"
}
