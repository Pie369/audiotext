package dev.haipham22.leechtext.ui.reader

import dev.haipham22.leechtext.action.AiTtsCatalog
import dev.haipham22.leechtext.action.AiTtsSynthesizer
import dev.haipham22.leechtext.util.SettingsRepository
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.AVFAudio.AVSpeechUtteranceDefaultSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMaximumSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMinimumSpeechRate
import platform.AVFAudio.setActive
import platform.Foundation.NSData
import platform.Foundation.create
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/**
 * Actual iOS cho PlatformTts:
 * - Hỗ trợ AI TTS Online (ChillAudio 4 giọng Việt, Google TTS, OpenAI/Custom AI TTS) phát MP3 qua AVAudioPlayer.
 * - Hỗ trợ fallback giọng hệ thống iOS AVSpeechSynthesizer (`system:...`).
 */
@OptIn(ExperimentalForeignApi::class)
actual object PlatformTts {
    private val synthesizer = AVSpeechSynthesizer()
    private var audioPlayer: AVAudioPlayer? = null
    private var currentOnDone: (() -> Unit)? = null
    private var stoppedManually = false

    private val speechDelegate =
        object : NSObject(), AVSpeechSynthesizerDelegateProtocol {
            override fun speechSynthesizer(
                synthesizer: AVSpeechSynthesizer,
                didFinishSpeechUtterance: AVSpeechUtterance,
            ) {
                if (!stoppedManually) {
                    val cb = currentOnDone
                    currentOnDone = null
                    cb?.invoke()
                }
            }
        }

    private val audioDelegate =
        object : NSObject(), AVAudioPlayerDelegateProtocol {
            override fun audioPlayerDidFinishPlaying(
                player: AVAudioPlayer,
                successfully: Boolean,
            ) {
                if (!stoppedManually) {
                    val cb = currentOnDone
                    currentOnDone = null
                    cb?.invoke()
                }
            }
        }

    init {
        synthesizer.delegate = speechDelegate
    }

    actual fun listVoices(): List<TtsVoice> {
        val aiVoices =
            AiTtsCatalog.VOICES.map { v ->
                TtsVoice(id = v.id, name = v.name, lang = v.lang)
            }
        val sysVoices =
            AVSpeechSynthesisVoice
                .speechVoices()
                .filterIsInstance<AVSpeechSynthesisVoice>()
                .map { v ->
                    TtsVoice(
                        id = "system:${v.identifier}",
                        name = "Hệ thống · ${v.name}",
                        lang = v.language,
                    )
                }.sortedByDescending { it.lang.lowercase().startsWith("vi") }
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
        val settings = SettingsRepository.load()
        val effectiveVoice = voiceId?.takeIf { it.isNotBlank() } ?: settings.ttsVoice.ifBlank { "chillaudio:BV421_vivn_streaming" }

        stoppedManually = false
        if (effectiveVoice.startsWith("chillaudio:") ||
            effectiveVoice.startsWith("google:") ||
            effectiveVoice.startsWith("openai:")
        ) {
            dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
                try {
                    val mp3 =
                        AiTtsSynthesizer.synthesizeMp3(
                            text = clean,
                            voiceId = effectiveVoice,
                            rate = rate,
                            apiUrl = settings.ttsApiUrl,
                            apiKey = settings.ttsApiKey,
                        )
                    if (stoppedManually) return@dispatch_async
                    dispatch_async(dispatch_get_main_queue()) {
                        if (stoppedManually) return@dispatch_async
                        runCatching {
                            val session = AVAudioSession.sharedInstance()
                            session.setCategory(AVAudioSessionCategoryPlayback, error = null)
                            session.setActive(true, error = null)
                            val nsData =
                                mp3.usePinned { pinned ->
                                    NSData.create(bytes = pinned.addressOf(0), length = mp3.size.toULong())
                                }
                            val player = AVAudioPlayer(data = nsData, error = null)
                            player.delegate = audioDelegate
                            player.enableRate = true
                            player.rate = rate.coerceIn(0.5f, 2.0f)
                            audioPlayer = player
                            currentOnDone = onDone
                            player.play()
                        }.onFailure {
                            onError(it.message ?: "iOS AI TTS playback error")
                        }
                    }
                } catch (e: Exception) {
                    if (!stoppedManually) {
                        dispatch_async(dispatch_get_main_queue()) {
                            onError(e.message ?: "Lỗi AI TTS")
                        }
                    }
                }
            }
            return
        }

        // Giọng hệ thống iOS AVSpeechSynthesizer
        runCatching {
            val session = AVAudioSession.sharedInstance()
            session.setCategory(AVAudioSessionCategoryPlayback, error = null)
            session.setActive(true, error = null)

            val utterance = AVSpeechUtterance(string = clean)
            val sysId = effectiveVoice.removePrefix("system:")
            val voice =
                if (sysId.isNotBlank()) {
                    AVSpeechSynthesisVoice.voiceWithIdentifier(sysId)
                } else {
                    AVSpeechSynthesisVoice.voiceWithLanguage("vi-VN")
                }
            if (voice != null) utterance.voice = voice
            utterance.rate =
                (AVSpeechUtteranceDefaultSpeechRate * rate).coerceIn(
                    AVSpeechUtteranceMinimumSpeechRate,
                    AVSpeechUtteranceMaximumSpeechRate,
                )
            currentOnDone = onDone
            synthesizer.speakUtterance(utterance)
        }.onFailure {
            onError(it.message ?: "iOS TTS error")
        }
    }

    actual fun stop() {
        stoppedManually = true
        currentOnDone = null
        audioPlayer?.let {
            runCatching { it.stop() }
            audioPlayer = null
        }
        if (synthesizer.isSpeaking()) {
            synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
    }
}
