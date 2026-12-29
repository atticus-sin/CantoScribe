package com.cantoscribe.app.audio

import com.cantoscribe.app.ui.components.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AudioDecoderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun decodesAndDownsamples48kStereoWavTo16kMono() {
        val sampleRate = 48_000
        val channels = 2
        val durationSec = 1
        val totalFrames = sampleRate * durationSec
        val pcm = ByteArray(totalFrames * channels * 2)
        val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until totalFrames) {
            val s = (sin(2.0 * PI * 440.0 * i / sampleRate) * 16000.0).toInt().toShort()
            bb.putShort(s) // left
            bb.putShort(s) // right
        }

        val wavFile = tempFolder.newFile("whatsapp_sim_48k.wav")
        AudioRecorderHelper.writeWavFile(wavFile, pcm, sampleRate, channels, bitsPerSample = 16)

        val decoded = AudioDecoder.decodeTo16kMono(wavFile)
        assertEquals(16_000, decoded.sampleRate)
        assertEquals(48_000, decoded.sourceSampleRate)
        assertEquals(2, decoded.sourceChannels)
        assertEquals(16_000, decoded.samples.size)
        assertTrue("Duration should be ~1000ms", abs(decoded.durationMs - 1000L) <= 5L)
        assertTrue("Peak amplitude should remain strong", decoded.samples.maxOf { abs(it) } > 0.4f)
    }

    @Test
    fun upsamples8kMonoWavTo16kMono() {
        val sampleRate = 8_000
        val totalFrames = 4_000 // 0.5 sec
        val pcm = ByteArray(totalFrames * 2)
        val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalFrames) {
            val s = (sin(2.0 * PI * 300.0 * i / sampleRate) * 12000.0).toInt().toShort()
            bb.putShort(s)
        }

        val wavFile = tempFolder.newFile("amr_sim_8k.wav")
        AudioRecorderHelper.writeWavFile(wavFile, pcm, sampleRate, channels = 1, bitsPerSample = 16)

        val decoded = AudioDecoder.decodeTo16kMono(wavFile)
        assertEquals(8_000, decoded.samples.size)
        assertTrue("Duration should be ~500ms", abs(decoded.durationMs - 500L) <= 5L)
    }

    @Test
    fun detectsWhatsAppAndSignalSourceLabels() {
        assertEquals(
            "WhatsApp",
            AudioImporter.inferSourceApp(null, "PTT-20261229-WA0004.opus", null),
        )
        assertEquals(
            "Signal",
            AudioImporter.inferSourceApp(null, "signal-2026-12-29.aac", "org.thoughtcrime.securesms"),
        )
        assertEquals(
            "Telegram",
            AudioImporter.inferSourceApp(null, "audio_2026.ogg", "org.telegram.messenger"),
        )
    }

    @Test
    fun formatsDurationsAndRtfCleanly() {
        assertEquals("0:05", Formatters.formatDurationMs(5_000L))
        assertEquals("1:32", Formatters.formatDurationMs(92_000L))
        assertEquals("1:01:05", Formatters.formatDurationMs(3_665_000L))
        assertEquals("1.5s · 0.05× RT", Formatters.formatProcessingBadge(1_500L, 30_000L))
    }
}
