package dev.haipham22.leechtext.ui.reader

import dev.haipham22.leechtext.action.AiTtsCatalog
import dev.haipham22.leechtext.action.AiTtsSynthesizer
import dev.haipham22.leechtext.util.SettingsRepository
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * Actual JVM (Windows 11) cho PlatformTts:
 * - Hỗ trợ AI TTS Online: ChillAudio TTS (4 giọng Việt siêu mượt), Google TTS Việt, OpenAI / Custom AI TTS.
 * - Phát MP3 native qua Windows WPF MediaPlayer (chỉnh tốc độ 0.5x–2.0x, không cần thư viện ngoài).
 * - Hỗ trợ fallback giọng hệ thống Windows SAPI (`system:...`).
 */
actual object PlatformTts {
    private val currentProcess = AtomicReference<Process?>(null)
    private val stopped = AtomicBoolean(false)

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

    actual fun speak(
        text: String,
        rate: Float,
        voiceId: String?,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        stop()
        val clean = text.trim()
        if (clean.isEmpty()) {
            onDone()
            return
        }
        stopped.set(false)
        val settings = SettingsRepository.load()
        val effectiveVoice = voiceId?.takeIf { it.isNotBlank() } ?: settings.ttsVoice.ifBlank { "chillaudio:BV421_vivn_streaming" }

        Thread(
            {
                try {
                    if (!isWindows) {
                        onError("TTS chỉ hỗ trợ trên Windows và iOS")
                        return@Thread
                    }
                    if (effectiveVoice.startsWith("chillaudio:") ||
                        effectiveVoice.startsWith("google:") ||
                        effectiveVoice.startsWith("openai:")
                    ) {
                        val mp3 =
                            AiTtsSynthesizer.synthesizeMp3(
                                text = clean,
                                voiceId = effectiveVoice,
                                rate = rate,
                                apiUrl = settings.ttsApiUrl,
                                apiKey = settings.ttsApiKey,
                            )
                        if (stopped.get()) return@Thread
                        val tmpFile = File(System.getProperty("java.io.tmpdir"), "leechtext-tts-${System.nanoTime()}.mp3")
                        tmpFile.writeBytes(mp3)
                        try {
                            playMp3Windows(tmpFile, rate, onDone, onError)
                        } finally {
                            runCatching { tmpFile.delete() }
                        }
                    } else {
                        val sapiVoice = effectiveVoice.removePrefix("system:")
                        speakSapiWindows(clean, rate, sapiVoice, onDone, onError)
                    }
                } catch (e: Exception) {
                    if (!stopped.get()) {
                        onError(e.message ?: "Lỗi AI TTS")
                    }
                }
            },
            "LeechText-TTS",
        ).apply { isDaemon = true }.start()
    }

    private fun playMp3Windows(
        mp3File: File,
        rate: Float,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val safePath = mp3File.absolutePath.replace("'", "''")
        val speedStr = String.format(Locale.US, "%.2f", rate.coerceIn(0.5f, 2.5f))
        val psCmd =
            "Add-Type -AssemblyName presentationCore; " +
                "\$p = New-Object System.Windows.Media.MediaPlayer; " +
                "\$p.Open([Uri]'$safePath'); " +
                "\$t = 0; while (-not \$p.NaturalDuration.HasTimeSpan -and \$t -lt 60) { Start-Sleep -Milliseconds 50; \$t++ }; " +
                "\$p.SpeedRatio = $speedStr; " +
                "\$p.Play(); " +
                "if (\$p.NaturalDuration.HasTimeSpan) { " +
                "  \$ms = [int](\$p.NaturalDuration.TimeSpan.TotalMilliseconds / $speedStr) + 150; " +
                "  Start-Sleep -Milliseconds \$ms " +
                "} else { Start-Sleep -Seconds 3 }; " +
                "\$p.Stop(); \$p.Close()"
        val proc =
            ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-STA", "-Command", psCmd)
                .redirectErrorStream(true)
                .start()
        currentProcess.set(proc)
        val exit = proc.waitFor()
        currentProcess.compareAndSet(proc, null)
        if (!stopped.get()) {
            if (exit == 0) onDone() else onError("Lỗi phát âm thanh MP3 (mã $exit)")
        }
    }

    private fun speakSapiWindows(
        clean: String,
        rate: Float,
        voiceName: String?,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val sapiRate = ((rate - 1.0f) * 6.0f).roundToInt().coerceIn(-8, 8)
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
        currentProcess.set(proc)
        proc.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(clean) }
        val exit = proc.waitFor()
        currentProcess.compareAndSet(proc, null)
        if (!stopped.get()) {
            if (exit == 0) onDone() else onError("TTS Windows lỗi (mã $exit)")
        }
    }

    actual fun stop() {
        stopped.set(true)
        currentProcess.getAndSet(null)?.let { proc ->
            runCatching { proc.destroyForcibly() }
        }
    }
}
