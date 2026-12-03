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
import platform.AVFAudio.AVAudioSessionModeSpokenAudio
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.AVFAudio.AVSpeechUtteranceDefaultSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMaximumSpeechRate
import platform.AVFAudio.AVSpeechUtteranceMinimumSpeechRate
import platform.Foundation.NSData
import platform.Foundation.create
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackRate
import platform.MediaPlayer.MPRemoteCommandCenter
import platform.MediaPlayer.MPRemoteCommandHandlerStatusSuccess
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/**
 * Actual iOS cho PlatformTts — hỗ trợ phát nền đầy đủ khi tắt màn hình / chuyển ứng dụng khác:
 * - Giữ AVAudioSession (CategoryPlayback + ModeSpokenAudio) luôn active xuyên suốt phiên nghe.
 * - Đăng ký MPNowPlayingInfoCenter + MPRemoteCommandCenter để hiện widget điều khiển ở Màn hình khóa,
 *   Control Center, Dynamic Island và tai nghe AirPods.
 * - Bọc quá trình tải AI TTS giữa các đoạn trong UIBackgroundTask để iOS không tạm đình chỉ mạng khi tắt màn hình.
 * - Pre-fetch cache RAM 20 đoạn (LRU) cho chuyển đoạn 0ms mượt mà.
 */
@OptIn(ExperimentalForeignApi::class)
actual object PlatformTts {
    private val synthesizer = AVSpeechSynthesizer()
    private var audioPlayer: AVAudioPlayer? = null
    private var currentOnDone: (() -> Unit)? = null
    private var stoppedManually = false
    private var sessionActive = false
    private var remoteCommandsRegistered = false
    private var speakGen = 0
    private var bgTaskId: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid
    private val audioCache = LinkedHashMap<String, ByteArray>()

    private var remoteOnPlay: (() -> Unit)? = null
    private var remoteOnPause: (() -> Unit)? = null
    private var remoteOnNext: (() -> Unit)? = null
    private var remoteOnPrev: (() -> Unit)? = null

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

    private fun ensureAudioSessionActive() {
        runCatching {
            val session = AVAudioSession.sharedInstance()
            if (!sessionActive) {
                session.setCategory(
                    category = AVAudioSessionCategoryPlayback,
                    mode = AVAudioSessionModeSpokenAudio,
                    options = 0u,
                    error = null,
                )
                session.setActive(true, error = null)
                UIApplication.sharedApplication.beginReceivingRemoteControlEvents()
                sessionActive = true
            } else {
                session.setActive(true, error = null)
            }
        }
    }

    private fun ensureBackgroundTask() {
        dispatch_async(dispatch_get_main_queue()) {
            if (bgTaskId == UIBackgroundTaskInvalid) {
                bgTaskId =
                    UIApplication.sharedApplication.beginBackgroundTaskWithExpirationHandler {
                        endBackgroundTask()
                    }
            }
        }
    }

    private fun endBackgroundTask() {
        val id = bgTaskId
        if (id != UIBackgroundTaskInvalid) {
            bgTaskId = UIBackgroundTaskInvalid
            UIApplication.sharedApplication.endBackgroundTask(id)
        }
    }

    private fun isAiVoice(voiceId: String): Boolean =
        voiceId.startsWith("chillaudio:") ||
            voiceId.startsWith("google:") ||
            voiceId.startsWith("openai:")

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
            if (audioCache.containsKey(key)) continue
            dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
                runCatching {
                    val mp3 =
                        AiTtsSynthesizer.synthesizeMp3(
                            text = chunk,
                            voiceId = effectiveVoice,
                            rate = 1.0f,
                            apiUrl = settings.ttsApiUrl,
                            apiKey = settings.ttsApiKey,
                        )
                    dispatch_async(dispatch_get_main_queue()) {
                        if (audioCache.size >= 20) audioCache.remove(audioCache.keys.first())
                        audioCache[key] = mp3
                    }
                }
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
        // Không gọi deactivate AVAudioSession giữa các đoạn để iOS giữ nguyên chế độ chạy nền!
        val gen = ++speakGen
        stoppedManually = false
        currentOnDone = null
        audioPlayer?.let {
            runCatching { it.stop() }
            audioPlayer = null
        }
        if (synthesizer.isSpeaking()) {
            synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }

        val clean = text.trim()
        if (clean.isEmpty()) {
            onDone()
            return
        }
        val settings = SettingsRepository.load()
        val effectiveVoice = voiceId?.takeIf { it.isNotBlank() } ?: settings.ttsVoice.ifBlank { "chillaudio:BV421_vivn_streaming" }

        ensureAudioSessionActive()

        if (isAiVoice(effectiveVoice)) {
            val maxLen = if (effectiveVoice.startsWith("google:")) 180 else settings.ttsMaxChars.coerceIn(100, 280)
            val chunks = AiTtsSynthesizer.splitChunks(clean, maxLen)
            playAiChunksSequentially(chunks, 0, gen, effectiveVoice, rate, settings.ttsApiUrl, settings.ttsApiKey, onDone, onError)
            return
        }

        runCatching {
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
            utterance.pitchMultiplier = pitch.coerceIn(0.5f, 2.0f)
            currentOnDone = {
                if (!stoppedManually && speakGen == gen) onDone()
            }
            synthesizer.speakUtterance(utterance)
        }.onFailure {
            if (!stoppedManually && speakGen == gen) onError(it.message ?: "iOS TTS error")
        }
    }

    private fun playAiChunksSequentially(
        chunks: List<String>,
        index: Int,
        gen: Int,
        voiceId: String,
        rate: Float,
        apiUrl: String,
        apiKey: String,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (stoppedManually || speakGen != gen) return
        if (index >= chunks.size) {
            onDone()
            return
        }
        val chunk = chunks[index]
        val key = "$voiceId|$chunk"
        val cached = audioCache[key]

        fun playBytes(mp3: ByteArray) {
            if (stoppedManually || speakGen != gen) return
            runCatching {
                ensureAudioSessionActive()
                val nsData =
                    mp3.usePinned { pinned ->
                        NSData.create(bytes = pinned.addressOf(0), length = mp3.size.toULong())
                    }
                val player = AVAudioPlayer(data = nsData, error = null)
                player.delegate = audioDelegate
                player.enableRate = true
                player.rate = rate.coerceIn(0.5f, 2.0f)
                player.prepareToPlay()
                audioPlayer = player
                currentOnDone = {
                    if (!stoppedManually && speakGen == gen) {
                        playAiChunksSequentially(chunks, index + 1, gen, voiceId, rate, apiUrl, apiKey, onDone, onError)
                    }
                }
                player.play()
                dispatch_async(dispatch_get_main_queue()) { endBackgroundTask() }
            }.onFailure {
                if (!stoppedManually && speakGen == gen) onError(it.message ?: "iOS AI TTS playback error")
            }
        }

        if (cached != null) {
            playBytes(cached)
        } else {
            ensureBackgroundTask()
            dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
                try {
                    val mp3 =
                        AiTtsSynthesizer.synthesizeMp3(
                            text = chunk,
                            voiceId = voiceId,
                            rate = 1.0f,
                            apiUrl = apiUrl,
                            apiKey = apiKey,
                        )
                    dispatch_async(dispatch_get_main_queue()) {
                        if (audioCache.size >= 20) audioCache.remove(audioCache.keys.first())
                        audioCache[key] = mp3
                        playBytes(mp3)
                    }
                } catch (e: Exception) {
                    if (!stoppedManually && speakGen == gen) {
                        dispatch_async(dispatch_get_main_queue()) {
                            endBackgroundTask()
                            onError(e.message ?: "Lỗi AI TTS")
                        }
                    }
                }
            }
        }
    }

    actual fun stop() {
        speakGen++
        stoppedManually = true
        currentOnDone = null
        audioPlayer?.let {
            runCatching { it.stop() }
            audioPlayer = null
        }
        if (synthesizer.isSpeaking()) {
            synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
        dispatch_async(dispatch_get_main_queue()) { endBackgroundTask() }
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
        remoteOnPlay = onPlay
        remoteOnPause = onPause
        remoteOnNext = onNext
        remoteOnPrev = onPrev

        dispatch_async(dispatch_get_main_queue()) {
            ensureAudioSessionActive()
            if (!remoteCommandsRegistered) {
                remoteCommandsRegistered = true
                val cc = MPRemoteCommandCenter.sharedCommandCenter()
                cc.playCommand.enabled = true
                cc.playCommand.addTargetWithHandler { _ ->
                    remoteOnPlay?.invoke()
                    MPRemoteCommandHandlerStatusSuccess
                }
                cc.pauseCommand.enabled = true
                cc.pauseCommand.addTargetWithHandler { _ ->
                    remoteOnPause?.invoke()
                    MPRemoteCommandHandlerStatusSuccess
                }
                cc.togglePlayPauseCommand.enabled = true
                cc.togglePlayPauseCommand.addTargetWithHandler { _ ->
                    if (audioPlayer?.isPlaying() == true || synthesizer.isSpeaking()) {
                        remoteOnPause?.invoke()
                    } else {
                        remoteOnPlay?.invoke()
                    }
                    MPRemoteCommandHandlerStatusSuccess
                }
                cc.nextTrackCommand.enabled = true
                cc.nextTrackCommand.addTargetWithHandler { _ ->
                    remoteOnNext?.invoke()
                    MPRemoteCommandHandlerStatusSuccess
                }
                cc.previousTrackCommand.enabled = true
                cc.previousTrackCommand.addTargetWithHandler { _ ->
                    remoteOnPrev?.invoke()
                    MPRemoteCommandHandlerStatusSuccess
                }
            }
            val info = HashMap<Any?, Any?>()
            info[MPMediaItemPropertyTitle] = title
            info[MPMediaItemPropertyArtist] = subtitle
            info[MPNowPlayingInfoPropertyPlaybackRate] = if (playing) rate.toDouble() else 0.0
            MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = info
        }
    }

    actual fun clearNowPlaying() {
        remoteOnPlay = null
        remoteOnPause = null
        remoteOnNext = null
        remoteOnPrev = null
        dispatch_async(dispatch_get_main_queue()) {
            MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null
            if (sessionActive) {
                runCatching {
                    UIApplication.sharedApplication.endReceivingRemoteControlEvents()
                    AVAudioSession.sharedInstance().setActive(false, error = null)
                }
                sessionActive = false
            }
        }
    }
}
