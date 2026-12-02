package dev.haipham22.leechtext.ui.reader

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

class JavaPcmAudioPlayerTest {
    @Test
    fun wsolaPreservesPitchPhaseWithoutEchoCancelation() {
        val sampleRate = 24000
        val seconds = 1
        val freq = 180.0 // Giọng nói tiếng Việt ~180Hz
        val input =
            ShortArray(sampleRate * seconds) { i ->
                (sin(2.0 * PI * freq * i / sampleRate) * 16000.0).toInt().toShort()
            }
        for (speed in listOf(0.75f, 1.5f, 2.3f, 3.5f)) {
            val out = JavaPcmAudioPlayer.timeStretchWsola(input, channels = 1, sampleRate = sampleRate, speed = speed)
            val expectedLen = (input.size / speed).toInt()
            assertTrue(
                abs(out.size - expectedLen) < 1000,
                "Expected length ~$expectedLen for speed $speed, got ${out.size}",
            )
            // Kiểm tra biên độ trung bình giữ vững (nếu cộng lệch pha sẽ triệt tiêu âm / gây vang)
            val rms = kotlin.math.sqrt(out.drop(500).dropLast(500).map { it.toDouble() * it.toDouble() }.average())
            assertTrue(rms > 8500.0, "WSOLA phase alignment failed at speed=$speed (rms=$rms)")
        }
    }

    @Test
    fun trimSilenceRemovesExcessiveLeadingAndTrailingSilence() {
        val sampleRate = 24000
        // 0.5s im lặng + 0.5s tiếng nói + 0.5s im lặng = 1.5s (36000 samples)
        val input =
            ShortArray(sampleRate * 3 / 2) { i ->
                if (i in (sampleRate / 2) until sampleRate) {
                    (sin(2.0 * PI * 220.0 * i / sampleRate) * 12000.0).toInt().toShort()
                } else {
                    0
                }
            }
        val trimmed = JavaPcmAudioPlayer.trimSilence(input, channels = 1, sampleRate = sampleRate)
        // Phải ngắn hơn nhiều so với 36000 (còn ~0.57s ≈ 13680 samples) nhưng giữ nguyên phần tiếng nói (>= 12000)
        assertTrue(trimmed.size in 12000..16000, "Unexpected trimmed length: ${trimmed.size}")
    }
}
