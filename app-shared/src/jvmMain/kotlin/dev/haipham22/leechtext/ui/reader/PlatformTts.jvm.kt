package dev.haipham22.leechtext.ui.reader

import dev.haipham22.leechtext.action.AiTtsCatalog
import dev.haipham22.leechtext.action.AiTtsSynthesizer
import dev.haipham22.leechtext.util.SettingsRepository
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * Actual JVM (Windows 11) cho PlatformTts — xây dựng lại hoàn toàn bộ phát âm thanh:
 * - Giải mã MP3 thuần Java (JLayer) → phát liên tục qua 1 javax.sound.sampled.SourceDataLine
 *   duy nhất giữ mở xuyên suốt các đoạn (KHÔNG PowerShell, KHÔNG WPF MediaPlayer, KHÔNG mở/đóng
 *   thiết bị âm thanh giữa các dòng → triệt tiêu 100% lỗi mất 3–4 chữ đầu khi xuống dòng!).
 * - Hỗ trợ thật cả Tốc độ (0.5x–4.0x) lẫn Độ cao (0.5–3.0) trực tiếp trên PCM (WSOLA căn pha).
 * - Pre-fetch song song + gộp in-flight (`CompletableFuture`) + RAM cache LRU 24 đoạn → 0ms khựng!
 */
actual object PlatformTts {
    private val sapiProcess = AtomicReference<Process?>(null)
    private val stopped = AtomicBoolean(false)
    private val speakGeneration = AtomicInteger(0)

    private val audioCache: MutableMap<String, ByteArray> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, ByteArray>(32, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 24
            },
        )

    private val inFlight = ConcurrentHashMap<String, CompletableFuture<ByteArray>>()

    private val prefetchExecutor =
        Executors.newFixedThreadPool(3) { r ->
            Thread(r, "Audiotext-TTS-Prefetch").apply { isDaemon = true }
        }

    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().lowercase().contains("win")

    actual fun listVoices(): List<TtsVoice> {
        val aiVoices =
            AiTtsCatalog.VOICES.map { v ->
                TtsVoice(id = v.id, name = v.name, lang = v.lang)
            }
        val sysVoices =
            if (!isWindows) {
                emptyList()
            } else {
                runCatching {
                    val cmd =
                        "[Console]::OutputEncoding=[System.Text.Encoding]::UTF8; " +
                            "Add-Type -AssemblyName System.Speech; " +
                            "\$s=New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                            "\$s.GetInstalledVoices() | Where-Object { \$_.Enabled } | ForEach-Object { " +
                            "\$i=\$_.VoiceInfo; Write-Output (\$i.Name + '|' + \$i.Culture.Name) }; " +
                            "\$s.Dispose()"
                    val proc =
                        ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", cmd)
                            .redirectErrorStream(true)
                            .start()
                    val lines = proc.inputStream.bufferedReader(Charsets.UTF_8).readLines()
                    proc.waitFor()
                    lines
                        .mapNotNull { line ->
                            val parts = line.split('|')
                            if (parts.size >= 2 && parts[0].isNotBlank()) {
                                TtsVoice(
                                    id = "system:${parts[0].trim()}",
                                    name = "Hệ thống · ${parts[0].trim()}",
                                    lang = parts[1].trim(),
                                )
                            } else {
                                null
                            }
                        }.sortedByDescending { it.lang.lowercase().startsWith("vi") }
                }.getOrDefault(emptyList())
            }
        return aiVoices + sysVoices
    }

    private fun isAiVoice(voiceId: String): Boolean =
        voiceId.startsWith("chillaudio:") ||
            voiceId.startsWith("google:") ||
            voiceId.startsWith("openai:")

    private fun fetchOrAwaitMp3(
        chunk: String,
        voiceId: String,
        apiUrl: String,
        apiKey: String,
    ): ByteArray {
        val key = "$voiceId|$chunk"
        audioCache[key]?.let { return it }
        val future =
            inFlight.computeIfAbsent(key) {
                CompletableFuture.supplyAsync(
                    {
                        try {
                            audioCache[key]
                                ?: AiTtsSynthesizer.synthesizeMp3(
                                    text = chunk,
                                    voiceId = voiceId,
                                    rate = 1.0f,
                                    apiUrl = apiUrl,
                                    apiKey = apiKey,
                                ).also { audioCache[key] = it }
                        } finally {
                            inFlight.remove(key)
                        }
                    },
                    prefetchExecutor,
                )
            }
        return future.get()
    }

    actual fun prefetch(
        text: String,
        rate: Float,
        voiceId: String?,
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val settings = SettingsRepository.load()
        val effectiveVoice = voiceId?.takeIf { it.isNotBlank() } ?: settings.ttsVoice.ifBlank { "chillaudio:BV421_vivn_streaming" }
        if (!isAiVoice(effectiveVoice)) return
        val maxLen = if (effectiveVoice.startsWith("google:")) 180 else settings.ttsMaxChars.coerceIn(100, 280)
        val chunks = AiTtsSynthesizer.splitChunks(clean, maxLen)
        for (chunk in chunks) {
            val key = "$effectiveVoice|$chunk"
            if (audioCache.containsKey(key) || inFlight.containsKey(key)) continue
            inFlight.computeIfAbsent(key) {
                CompletableFuture.supplyAsync(
                    {
                        try {
                            audioCache[key]
                                ?: AiTtsSynthesizer.synthesizeMp3(
                                    text = chunk,
                                    voiceId = effectiveVoice,
                                    rate = 1.0f,
                                    apiUrl = settings.ttsApiUrl,
                                    apiKey = settings.ttsApiKey,
                                ).also { audioCache[key] = it }
                        } finally {
                            inFlight.remove(key)
                        }
                    },
                    prefetchExecutor,
                )
            }
        }
    }

    actual fun speak(
        text: String,
        rate: Float,
        voiceId: String?,
        pitch: Float,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val gen = speakGeneration.incrementAndGet()
        stopped.set(false)
        // Hủy SAPI nếu đang chạy; với JavaPcmAudioPlayer chỉ flush nếu đang phát dở (giữ line mở nóng!)
        sapiProcess.getAndSet(null)?.let { runCatching { it.destroyForcibly() } }
        JavaPcmAudioPlayer.cancelCurrentIfPlaying()

        val clean = text.trim()
        if (clean.isEmpty()) {
            onDone()
            return
        }
        val settings = SettingsRepository.load()
        val effectiveVoice = voiceId?.takeIf { it.isNotBlank() } ?: settings.ttsVoice.ifBlank { "chillaudio:BV421_vivn_streaming" }
        val clampedRate = rate.coerceIn(0.5f, 4.0f)
        val clampedPitch = pitch.coerceIn(0.5f, 3.0f)

        Thread(
            {
                try {
                    if (isAiVoice(effectiveVoice)) {
                        val maxLen = if (effectiveVoice.startsWith("google:")) 180 else settings.ttsMaxChars.coerceIn(100, 280)
                        val chunks = AiTtsSynthesizer.splitChunks(clean, maxLen)
                        for (chunk in chunks) {
                            if (stopped.get() || speakGeneration.get() != gen) return@Thread
                            val mp3 = fetchOrAwaitMp3(chunk, effectiveVoice, settings.ttsApiUrl, settings.ttsApiKey)
                            if (stopped.get() || speakGeneration.get() != gen) return@Thread
                            JavaPcmAudioPlayer.playMp3Blocking(
                                mp3Bytes = mp3,
                                speed = clampedRate,
                                pitch = clampedPitch,
                                isCancelled = { stopped.get() || speakGeneration.get() != gen },
                            )
                        }
                        if (!stopped.get() && speakGeneration.get() == gen) onDone()
                    } else {
                        val sapiVoice = effectiveVoice.removePrefix("system:")
                        speakSapiWindows(clean, clampedRate, sapiVoice, gen, onDone, onError)
                    }
                } catch (e: Exception) {
                    if (!stopped.get() && speakGeneration.get() == gen) {
                        onError(e.message ?: "Lỗi AI TTS")
                    }
                }
            },
            "Audiotext-TTS",
        ).apply { isDaemon = true }.start()
    }

    private fun speakSapiWindows(
        clean: String,
        rate: Float,
        voiceName: String?,
        gen: Int,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!isWindows) {
            onError("Giọng hệ thống chỉ hỗ trợ trên Windows và iOS")
            return
        }
        val sapiRate = ((rate - 1.0f) * 4.0f).roundToInt().coerceIn(-10, 10)
        val safeVoice = voiceName?.replace("'", "''")?.trim().orEmpty()
        val selectVoiceCmd =
            if (safeVoice.isNotEmpty()) {
                "try { \$s.SelectVoice('$safeVoice') } catch {}; "
            } else {
                "\$vi = \$s.GetInstalledVoices() | Where-Object { \$_.Enabled -and \$_.VoiceInfo.Culture.Name -like 'vi*' } | Select-Object -First 1; " +
                    "if (\$vi) { try { \$s.SelectVoice(\$vi.VoiceInfo.Name) } catch {} }; "
            }
        val psCmd =
            "[Console]::InputEncoding=[System.Text.Encoding]::UTF8; " +
                "Add-Type -AssemblyName System.Speech; " +
                "\$s=New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                selectVoiceCmd +
                "\$s.Rate=$sapiRate; " +
                "\$t=[Console]::In.ReadToEnd(); " +
                "if (\$t) { \$s.Speak(\$t) }; " +
                "\$s.Dispose()"
        val proc =
            ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", psCmd)
                .redirectErrorStream(true)
                .start()
        sapiProcess.set(proc)
        proc.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(clean) }
        val exit = proc.waitFor()
        sapiProcess.compareAndSet(proc, null)
        if (!stopped.get() && speakGeneration.get() == gen) {
            if (exit == 0) onDone() else onError("TTS Windows lỗi (mã $exit)")
        }
    }

    actual fun stop() {
        speakGeneration.incrementAndGet()
        stopped.set(true)
        sapiProcess.getAndSet(null)?.let { proc ->
            runCatching { proc.destroyForcibly() }
        }
        JavaPcmAudioPlayer.stopAndClose()
    }

    actual fun updateNowPlaying(
        title: String,
        subtitle: String,
        playing: Boolean,
        rate: Float,
        onPlay: () -> Unit,
        onPause: () -> Unit,
        onNext: () -> Unit,
        onPrev: () -> Unit,
    ) {
        // Windows Desktop không cần Now Playing iOS
    }

    actual fun clearNowPlaying() {
        // No-op trên JVM
    }
}

