package com.cantoscribe.app.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class DecodedAudio(
    val samples: FloatArray,
    val sampleRate: Int = TARGET_SAMPLE_RATE,
    val durationMs: Long,
    val sourceSampleRate: Int,
    val sourceChannels: Int,
) {
    companion object {
        const val TARGET_SAMPLE_RATE = 16_000
    }
}

/**
 * Decodes WhatsApp (.opus/.ogg), Signal (.aac/.m4a), Telegram (.ogg), WeChat (.amr),
 * MP3, WAV, FLAC, 3GP, WebM, and video audio tracks into normalized 16 kHz mono float32 PCM.
 */
object AudioDecoder {

    private const val TIMEOUT_US = 10_000L

    fun decodeTo16kMono(file: File): DecodedAudio {
        require(file.exists() && file.length() > 0L) {
            "Audio file is missing or empty: ${file.name}"
        }

        // Fast-path for standard RIFF/WAV files (also makes pure-JVM unit testing clean)
        if (isWavFile(file)) {
            decodeWav(file)?.let { return it }
        }

        return decodeWithMediaCodec(file)
    }

    internal fun isWavFile(file: File): Boolean {
        if (file.length() < 44) return false
        return FileInputStream(file).use { input ->
            val header = ByteArray(12)
            if (input.read(header) < 12) return@use false
            header[0] == 'R'.code.toByte() &&
                header[1] == 'I'.code.toByte() &&
                header[2] == 'F'.code.toByte() &&
                header[3] == 'F'.code.toByte() &&
                header[8] == 'W'.code.toByte() &&
                header[9] == 'A'.code.toByte() &&
                header[10] == 'V'.code.toByte() &&
                header[11] == 'E'.code.toByte()
        }
    }

    internal fun decodeWav(file: File): DecodedAudio? {
        val bytes = file.readBytes()
        if (bytes.size < 44) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.getInt(0) != 0x46464952 || buf.getInt(8) != 0x45564157) return null // RIFF / WAVE

        var pos = 12
        var audioFormat = 1
        var channels = 1
        var sampleRate = 16_000
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(pos + 4)
            val chunkDataStart = pos + 8
            if (chunkSize < 0 || chunkDataStart + chunkSize > bytes.size) break
            when (chunkId) {
                "fmt " -> {
                    if (chunkSize >= 16) {
                        audioFormat = buf.getShort(chunkDataStart).toInt() and 0xFFFF
                        channels = buf.getShort(chunkDataStart + 2).toInt() and 0xFFFF
                        sampleRate = buf.getInt(chunkDataStart + 4)
                        bitsPerSample = buf.getShort(chunkDataStart + 14).toInt() and 0xFFFF
                    }
                }
                "data" -> {
                    dataOffset = chunkDataStart
                    dataSize = chunkSize
                    break
                }
            }
            pos = chunkDataStart + chunkSize + (chunkSize and 1)
        }

        if (dataOffset < 0 || dataSize <= 0 || channels <= 0 || sampleRate <= 0) return null
        // Support PCM (1) and IEEE float (3) directly; delegate compressed WAV formats to MediaCodec
        if (audioFormat != 1 && audioFormat != 3) return null

        val bytesPerSample = bitsPerSample / 8
        if (bytesPerSample <= 0) return null
        val totalFrames = dataSize / (bytesPerSample * channels)
        val mono = FloatArray(totalFrames)
        var offset = dataOffset

        for (frame in 0 until totalFrames) {
            var sum = 0f
            for (ch in 0 until channels) {
                val sample = when {
                    audioFormat == 3 && bitsPerSample == 32 -> buf.getFloat(offset)
                    audioFormat == 1 && bitsPerSample == 16 -> buf.getShort(offset) / 32768f
                    audioFormat == 1 && bitsPerSample == 8 -> ((bytes[offset].toInt() and 0xFF) - 128) / 128f
                    audioFormat == 1 && bitsPerSample == 24 -> {
                        val b0 = bytes[offset].toInt() and 0xFF
                        val b1 = bytes[offset + 1].toInt() and 0xFF
                        val b2 = bytes[offset + 2].toInt()
                        ((b2 shl 16) or (b1 shl 8) or b0) / 8_388_608f
                    }
                    audioFormat == 1 && bitsPerSample == 32 -> buf.getInt(offset) / 2_147_483_648f
                    else -> return null
                }
                sum += sample
                offset += bytesPerSample
            }
            mono[frame] = (sum / channels).coerceIn(-1f, 1f)
        }

        val resampled = resampleTo16k(mono, sampleRate)
        val durationMs = ((resampled.size.toDouble() / DecodedAudio.TARGET_SAMPLE_RATE) * 1000.0).toLong()
        return DecodedAudio(
            samples = resampled,
            sampleRate = DecodedAudio.TARGET_SAMPLE_RATE,
            durationMs = durationMs,
            sourceSampleRate = sampleRate,
            sourceChannels = channels,
        )
    }

    private fun decodeWithMediaCodec(file: File): DecodedAudio {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)

            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = format
                    break
                }
            }

            require(audioTrackIndex >= 0 && inputFormat != null) {
                "No audio track found in ${file.name}"
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalArgumentException("Missing audio MIME type")

            var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var pcmEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val pcmOut = ByteArrayOutputStream(64 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false

            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        if (inputBuffer != null) {
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                sawInputEos = true
                            } else {
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    sampleSize,
                                    extractor.sampleTime,
                                    0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outputIndex >= 0 -> {
                        if (bufferInfo.size > 0) {
                            val outputBuffer = codec.getOutputBuffer(outputIndex)
                            if (outputBuffer != null) {
                                outputBuffer.position(bufferInfo.offset)
                                outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                val chunk = ByteArray(bufferInfo.size)
                                outputBuffer.get(chunk)
                                pcmOut.write(chunk)
                            }
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    }
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFormat = codec.outputFormat
                        if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                }
            }

            val rawBytes = pcmOut.toByteArray()
            val mono = pcmBytesToMonoFloat(rawBytes, channels, pcmEncoding)
            val resampled = resampleTo16k(mono, sampleRate)
            val durationMs = ((resampled.size.toDouble() / DecodedAudio.TARGET_SAMPLE_RATE) * 1000.0).toLong()

            return DecodedAudio(
                samples = resampled,
                sampleRate = DecodedAudio.TARGET_SAMPLE_RATE,
                durationMs = durationMs,
                sourceSampleRate = sampleRate,
                sourceChannels = channels,
            )
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    internal fun pcmBytesToMonoFloat(
        rawBytes: ByteArray,
        channels: Int,
        pcmEncoding: Int = 2, // AudioFormat.ENCODING_PCM_16BIT == 2, ENCODING_PCM_FLOAT == 4
    ): FloatArray {
        val safeChannels = max(1, channels)
        if (rawBytes.isEmpty()) return FloatArray(0)
        val buf = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)

        return if (pcmEncoding == 4) {
            // 32-bit float PCM
            val frameCount = rawBytes.size / (4 * safeChannels)
            val mono = FloatArray(frameCount)
            for (i in 0 until frameCount) {
                var sum = 0f
                for (ch in 0 until safeChannels) {
                    sum += buf.float
                }
                mono[i] = (sum / safeChannels).coerceIn(-1f, 1f)
            }
            mono
        } else {
            // Default 16-bit signed PCM
            val frameCount = rawBytes.size / (2 * safeChannels)
            val mono = FloatArray(frameCount)
            for (i in 0 until frameCount) {
                var sum = 0f
                for (ch in 0 until safeChannels) {
                    sum += buf.short / 32768f
                }
                mono[i] = (sum / safeChannels).coerceIn(-1f, 1f)
            }
            mono
        }
    }

    /**
     * Resamples mono float audio to 16 kHz.
     * Uses anti-aliasing moving-average pre-filtering when downsampling (e.g., 48 kHz WhatsApp Opus -> 16 kHz)
     * plus linear interpolation for arbitrary source sample rates.
     */
    internal fun resampleTo16k(input: FloatArray, inputSampleRate: Int): FloatArray {
        val targetRate = DecodedAudio.TARGET_SAMPLE_RATE
        if (input.isEmpty() || inputSampleRate <= 0 || inputSampleRate == targetRate) {
            return input
        }

        val ratio = inputSampleRate.toDouble() / targetRate.toDouble()
        val outputLength = max(1, (input.size / ratio).toInt())
        val output = FloatArray(outputLength)

        if (ratio > 1.0) {
            // Downsampling with box-window averaging to reduce aliasing (especially 48k -> 16k exact 3:1)
            val halfWindow = ratio / 2.0
            for (i in 0 until outputLength) {
                val center = (i + 0.5) * ratio
                val start = max(0, floor(center - halfWindow).toInt())
                val end = min(input.size, floor(center + halfWindow).toInt().coerceAtLeast(start + 1))
                var acc = 0f
                for (j in start until end) {
                    acc += input[j]
                }
                output[i] = (acc / (end - start)).coerceIn(-1f, 1f)
            }
        } else {
            // Upsampling (e.g., 8 kHz AMR -> 16 kHz) via linear interpolation
            val lastIdx = input.size - 1
            for (i in 0 until outputLength) {
                val srcPos = i * ratio
                val idx0 = min(lastIdx, srcPos.toInt())
                val idx1 = min(lastIdx, idx0 + 1)
                val frac = (srcPos - idx0).toFloat()
                output[i] = input[idx0] + (input[idx1] - input[idx0]) * frac
            }
        }
        return output
    }
}
