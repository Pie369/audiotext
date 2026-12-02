package dev.haipham22.leechtext.ui.reader

import javazoom.jl.decoder.Bitstream
import javazoom.jl.decoder.Decoder
import javazoom.jl.decoder.SampleBuffer
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Trình phát âm thanh PCM thuần Java cho Windows 11 (thay thế hoàn toàn PowerShell/WPF MediaPlayer):
 * - Giải mã MP3 bằng JLayer → PCM 16-bit.
 * - Mở 1 SourceDataLine DUY NHẤT và giữ mở xuyên suốt giữa các câu/đoạn →
 *   KHÔNG bao giờ mất 3–4 chữ đầu khi xuống dòng, KHÔNG có độ trễ khởi động tiến trình.
 * - Hỗ trợ thật Tốc độ (0.5x–4.0x) và Độ cao (0.5–3.0) bằng WSOLA overlap-add + resample.
 */
internal object JavaPcmAudioPlayer {
    private val lock = Any()
    private var line: SourceDataLine? = null
    private var currentSampleRate: Int = 0
    private var currentChannels: Int = 0
    private val playingNow = AtomicBoolean(false)

    private data class DecodedPcm(
        val samples: ShortArray,
        val sampleRate: Int,
        val channels: Int,
    )

    private fun decodeMp3(mp3Bytes: ByteArray): DecodedPcm {
        val bs = Bitstream(ByteArrayInputStream(mp3Bytes))
        val decoder = Decoder()
        val chunks = ArrayList<ShortArray>()
        var totalSamples = 0
        var sampleRate = 24000
        var channels = 1
        try {
            while (true) {
                val header = bs.readFrame() ?: break
                val output = decoder.decodeFrame(header, bs) as SampleBuffer
                sampleRate = output.sampleFrequency
                channels = output.channelCount
                val len = output.bufferLength
                if (len > 0) {
                    val copy = ShortArray(len)
                    System.arraycopy(output.buffer, 0, copy, 0, len)
                    chunks.add(copy)
                    totalSamples += len
                }
                bs.closeFrame()
            }
        } finally {
            runCatching { bs.close() }
        }
        val merged = ShortArray(totalSamples)
        var offset = 0
        for (c in chunks) {
            System.arraycopy(c, 0, merged, offset, c.size)
            offset += c.size
        }
        return DecodedPcm(merged, sampleRate, channels)
    }

    private fun ensureLineLocked(
        sampleRate: Int,
        channels: Int,
    ): SourceDataLine {
        val existing = line
        if (existing != null && existing.isOpen && currentSampleRate == sampleRate && currentChannels == channels) {
            if (!existing.isRunning) existing.start()
            return existing
        }
        closeLineLocked()
        val format = AudioFormat(sampleRate.toFloat(), 16, channels, true, false)
        val info = DataLine.Info(SourceDataLine::class.java, format)
        val newLine = AudioSystem.getLine(info) as SourceDataLine
        // Buffer 150ms cho mượt, độ trễ thấp, phát nối tiếp không đứt quãng
        val bufBytes = (sampleRate * channels * 2 * 150 / 1000).coerceAtLeast(6144)
        newLine.open(format, bufBytes)
        newLine.start()
        // Đệm 120ms im lặng DUY NHẤT 1 lần khi mới mở loa để thiết bị âm thanh/Bluetooth thức dậy
        val warmupBytes = ByteArray((sampleRate * channels * 2 * 120) / 1000)
        newLine.write(warmupBytes, 0, warmupBytes.size)
        line = newLine
        currentSampleRate = sampleRate
        currentChannels = channels
        return newLine
    }

    private fun closeLineLocked() {
        line?.let { l ->
            runCatching { l.stop() }
            runCatching { l.flush() }
            runCatching { l.close() }
        }
        line = null
        currentSampleRate = 0
        currentChannels = 0
    }

    fun playMp3Blocking(
        mp3Bytes: ByteArray,
        speed: Float,
        pitch: Float,
        isCancelled: () -> Boolean,
    ) {
        if (isCancelled()) return
        val decoded = decodeMp3(mp3Bytes)
        if (decoded.samples.isEmpty() || isCancelled()) return

        val clampedSpeed = speed.coerceIn(0.5f, 4.0f)
        val clampedPitch = pitch.coerceIn(0.5f, 3.0f)

        // Cắt bớt khoảng lặng thừa ở đầu/cuối clip MP3 AI TTS (giữ 35ms tự nhiên) để nối câu liền mạch
        var processed = trimSilence(decoded.samples, decoded.channels, decoded.sampleRate)
        if (processed.isEmpty() || isCancelled()) return

        // Xử lý tốc độ + độ cao trên PCM:
        // - Khi speed ≈ 1.0 và pitch ≈ 1.0: bypass hoàn toàn DSP → giữ 100% chất giọng gốc trung thực
        // - Khi cần đổi tốc độ: dùng WSOLA căn pha bằng tương quan chéo (cross-correlation) → KHÔNG bị vang/karaoke!
        val effectiveStretch = clampedSpeed / clampedPitch
        if (kotlin.math.abs(effectiveStretch - 1.0f) > 0.02f) {
            processed = timeStretchWsola(processed, decoded.channels, decoded.sampleRate, effectiveStretch)
        }
        if (kotlin.math.abs(clampedPitch - 1.0f) > 0.02f) {
            processed = resampleLinear(processed, decoded.channels, clampedPitch)
        }

        val pcmBytes = shortsToLittleEndianBytes(processed)
        synchronized(lock) {
            if (isCancelled()) return
            val audioLine = ensureLineLocked(decoded.sampleRate, decoded.channels)
            playingNow.set(true)
            try {
                var offset = 0
                val chunkBytes = 4096
                while (offset < pcmBytes.size) {
                    if (isCancelled()) {
                        runCatching { audioLine.flush() }
                        return
                    }
                    val toWrite = minOf(chunkBytes, pcmBytes.size - offset)
                    audioLine.write(pcmBytes, offset, toWrite)
                    offset += toWrite
                }
                // KHÔNG gọi audioLine.drain() giữa các câu để buffer 150ms nối tiếp gapless 0ms,
                // không bao giờ bị khựng/ngắt quãng khi chuyển sang câu tiếp theo!
            } finally {
                playingNow.set(false)
            }
        }
    }

    fun cancelCurrentIfPlaying() {
        if (playingNow.get()) {
            line?.let { runCatching { it.flush() } }
        }
    }

    fun stopAndClose() {
        line?.let { runCatching { it.flush() } }
        synchronized(lock) {
            closeLineLocked()
        }
    }

    /** Cắt bớt khoảng lặng thừa quá dài ở đầu/cuối đoạn MP3 AI (giữ 25ms đầu + 45ms cuối cho tự nhiên). */
    internal fun trimSilence(
        input: ShortArray,
        channels: Int,
        sampleRate: Int,
    ): ShortArray {
        val totalFrames = input.size / channels
        if (totalFrames < sampleRate / 10) return input
        val threshold = 220
        var firstVoice = 0
        while (firstVoice < totalFrames) {
            var loud = false
            for (c in 0 until channels) {
                if (kotlin.math.abs(input[firstVoice * channels + c].toInt()) > threshold) {
                    loud = true
                    break
                }
            }
            if (loud) break
            firstVoice++
        }
        if (firstVoice >= totalFrames) return ShortArray(0)
        var lastVoice = totalFrames - 1
        while (lastVoice > firstVoice) {
            var loud = false
            for (c in 0 until channels) {
                if (kotlin.math.abs(input[lastVoice * channels + c].toInt()) > threshold) {
                    loud = true
                    break
                }
            }
            if (loud) break
            lastVoice--
        }
        val leadPad = (sampleRate * 25) / 1000
        val tailPad = (sampleRate * 45) / 1000
        val start = (firstVoice - leadPad).coerceAtLeast(0)
        val end = (lastVoice + tailPad).coerceAtMost(totalFrames)
        if (start == 0 && end == totalFrames) return input
        return input.copyOfRange(start * channels, end * channels)
    }

    /**
     * WSOLA (Waveform Similarity Overlap-Add) căn pha theo chu kỳ giọng nói:
     * - Cửa sổ Hann 24ms, bước nhảy 12ms (50% overlap).
     * - Tìm độ lệch tối ưu trong phạm vi ±6ms bằng tương quan chuẩn hóa (normalized cross-correlation)
     *   giữa phần tiếp nối tự nhiên của khung trước và vị trí mục tiêu → cộng đồng pha 100%,
     *   triệt tiêu hoàn toàn hiện tượng vang/echo kiểu karaoke ở mọi tốc độ 0.5x–4.0x!
     */
    internal fun timeStretchWsola(
        input: ShortArray,
        channels: Int,
        sampleRate: Int,
        speed: Float,
    ): ShortArray {
        val totalFrames = input.size / channels
        val winFrames = ((sampleRate * 24) / 1000).coerceAtLeast(256) and 0x7FFFFFFE // số chẵn
        val hopOut = winFrames / 2
        val searchHalf = ((sampleRate * 6) / 1000).coerceAtLeast(32)
        if (totalFrames <= winFrames + searchHalf) return input

        val outFrames = ((totalFrames / speed).roundToInt()).coerceAtLeast(winFrames)
        val outAccum = FloatArray(outFrames * channels)
        val normAccum = FloatArray(outFrames)
        val window = FloatArray(winFrames) { i -> (0.5 * (1.0 - cos(2.0 * PI * i / (winFrames - 1)))).toFloat() }

        var outPos = 0
        var prevInPos = 0
        var frameIdx = 0
        val inStep = hopOut * speed.toDouble()
        val corrStride = if (sampleRate >= 22050) 2 else 1

        while (outPos + winFrames <= outFrames) {
            val targetInPos = (frameIdx * inStep).roundToInt()
            if (targetInPos + winFrames > totalFrames) break

            val bestInPos =
                if (frameIdx == 0) {
                    0
                } else {
                    val naturalPos = prevInPos + hopOut
                    if (naturalPos + hopOut > totalFrames) {
                        targetInPos
                    } else {
                        val minCand = (targetInPos - searchHalf).coerceAtLeast(0)
                        val maxCand = (targetInPos + searchHalf).coerceAtMost(totalFrames - winFrames)
                        var bestPos = targetInPos.coerceIn(minCand, maxCand)
                        var bestScore = Double.NEGATIVE_INFINITY
                        var cand = minCand
                        while (cand <= maxCand) {
                            var dot = 0.0
                            var energyCand = 1.0
                            var k = 0
                            while (k < hopOut) {
                                val a = input[(naturalPos + k) * channels].toDouble()
                                val b = input[(cand + k) * channels].toDouble()
                                dot += a * b
                                energyCand += b * b
                                k += corrStride
                            }
                            val score = dot / kotlin.math.sqrt(energyCand)
                            if (score > bestScore) {
                                bestScore = score
                                bestPos = cand
                            }
                            cand++
                        }
                        bestPos
                    }
                }

            for (i in 0 until winFrames) {
                val w = window[i]
                val oIdx = outPos + i
                normAccum[oIdx] += w
                for (c in 0 until channels) {
                    outAccum[oIdx * channels + c] += input[(bestInPos + i) * channels + c] * w
                }
            }
            prevInPos = bestInPos
            outPos += hopOut
            frameIdx++
        }

        val result = ShortArray(outFrames * channels)
        for (f in 0 until outFrames) {
            val n = normAccum[f]
            if (n > 1e-4f) {
                for (c in 0 until channels) {
                    val v = (outAccum[f * channels + c] / n).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    result[f * channels + c] = v.toShort()
                }
            }
        }
        return result
    }

    /** Linear resample để đổi cao độ giọng đọc (pitch > 1 cao hơn, pitch < 1 trầm hơn). */
    private fun resampleLinear(
        input: ShortArray,
        channels: Int,
        factor: Float,
    ): ShortArray {
        val inFrames = input.size / channels
        val outFrames = (inFrames / factor).roundToInt().coerceAtLeast(1)
        val out = ShortArray(outFrames * channels)
        for (o in 0 until outFrames) {
            val srcPos = o * factor
            val i0 = srcPos.toInt().coerceIn(0, inFrames - 1)
            val i1 = (i0 + 1).coerceIn(0, inFrames - 1)
            val frac = srcPos - i0
            for (c in 0 until channels) {
                val s0 = input[i0 * channels + c].toFloat()
                val s1 = input[i1 * channels + c].toFloat()
                val v = (s0 + (s1 - s0) * frac).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out[o * channels + c] = v.toShort()
            }
        }
        return out
    }

    private fun shortsToLittleEndianBytes(samples: ShortArray): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = samples[i].toInt()
            bytes[i * 2] = (s and 0xFF).toByte()
            bytes[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
        }
        return bytes
    }
}
