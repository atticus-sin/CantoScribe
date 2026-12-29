package com.cantoscribe.app.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Simple 16 kHz mono 16-bit WAV recorder for quick in-app testing of Cantonese & English speech.
 */
class AudioRecorderHelper {
    private val recording = AtomicBoolean(false)

    val isRecording: Boolean get() = recording.get()

    fun stop() {
        recording.set(false)
    }

    @SuppressLint("MissingPermission")
    suspend fun recordToWav(
        outputFile: File,
        onAmplitude: (Float) -> Unit = {},
    ): File? = withContext(Dispatchers.IO) {
        val sampleRate = DecodedAudio.TARGET_SAMPLE_RATE
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2,
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext null
        }

        val pcmBuffer = ByteArrayOutputStream(sampleRate * 2 * 10)
        val readBuf = ShortArray(1024)
        val byteChunk = ByteArray(readBuf.size * 2)
        recording.set(true)

        try {
            recorder.startRecording()
            while (recording.get() && isActive) {
                val count = recorder.read(readBuf, 0, readBuf.size)
                if (count > 0) {
                    var peak = 0
                    val bb = ByteBuffer.wrap(byteChunk).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until count) {
                        val s = readBuf[i]
                        bb.putShort(s)
                        val absVal = kotlin.math.abs(s.toInt())
                        if (absVal > peak) peak = absVal
                    }
                    pcmBuffer.write(byteChunk, 0, count * 2)
                    onAmplitude((peak / 32768f).coerceIn(0f, 1f))
                }
            }
        } finally {
            recording.set(false)
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

        val pcmBytes = pcmBuffer.toByteArray()
        if (pcmBytes.size < sampleRate / 2) {
            return@withContext null
        }
        writeWavFile(outputFile, pcmBytes, sampleRate, channels = 1, bitsPerSample = 16)
        outputFile
    }

    companion object {
        fun writeWavFile(
            file: File,
            pcmBytes: ByteArray,
            sampleRate: Int,
            channels: Int,
            bitsPerSample: Int,
        ) {
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val blockAlign = channels * bitsPerSample / 8
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(36 + pcmBytes.size)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16) // PCM fmt chunk size
                putShort(1) // PCM format
                putShort(channels.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort(blockAlign.toShort())
                putShort(bitsPerSample.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(pcmBytes.size)
            }
            file.outputStream().use { out ->
                out.write(header.array())
                out.write(pcmBytes)
            }
        }
    }
}
