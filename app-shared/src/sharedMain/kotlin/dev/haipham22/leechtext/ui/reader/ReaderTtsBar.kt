package dev.haipham22.leechtext.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.haipham22.leechtext.resources.Res
import dev.haipham22.leechtext.resources.tts_next_para
import dev.haipham22.leechtext.resources.tts_pause
import dev.haipham22.leechtext.resources.tts_prev_para
import dev.haipham22.leechtext.resources.tts_resume
import dev.haipham22.leechtext.resources.tts_speaking_para
import dev.haipham22.leechtext.resources.tts_stop
import dev.haipham22.leechtext.resources.tts_voice
import dev.haipham22.leechtext.resources.tts_voice_default
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.theme.MonoFont
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

private val TTS_RATES = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

/**
 * Thanh điều khiển đọc bằng giọng nói (TTS) kiểu vBook:
 * phát/tạm dừng, lùi/tiến đoạn, chọn tốc độ & giọng đọc, tự động chuyển chương kế khi đọc xong.
 */
@Composable
internal fun ReaderTtsBar(
    paragraphs: List<String>,
    chapterIndex: Int,
    chapterCount: Int,
    onNextChapter: () -> Unit,
    onParagraphChange: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val initSettings = remember { dev.haipham22.leechtext.util.SettingsRepository.load() }
    var playing by remember { mutableStateOf(true) }
    var paraIndex by remember(chapterIndex) { mutableIntStateOf(0) }
    var rate by remember { mutableFloatStateOf(initSettings.ttsRate) }
    var voices by remember { mutableStateOf<List<TtsVoice>>(emptyList()) }
    var selectedVoiceId by remember { mutableStateOf<String?>(initSettings.ttsVoice) }
    var voiceMenuOpen by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        voices = withContext(IoDispatcher) { PlatformTts.listVoices() }
    }

    DisposableEffect(Unit) {
        onDispose { PlatformTts.stop() }
    }

    LaunchedEffect(playing, paraIndex, chapterIndex, paragraphs, rate, selectedVoiceId) {
        if (!playing) {
            PlatformTts.stop()
            return@LaunchedEffect
        }
        if (paragraphs.isEmpty()) return@LaunchedEffect
        val idx = paraIndex.coerceIn(0, paragraphs.lastIndex)
        if (idx != paraIndex) {
            paraIndex = idx
            return@LaunchedEffect
        }
        errorMsg = null
        onParagraphChange(idx)
        PlatformTts.speak(
            text = paragraphs[idx],
            rate = rate,
            voiceId = selectedVoiceId,
            onDone = {
                scope.launch {
                    if (!playing) return@launch
                    if (idx + 1 < paragraphs.size) {
                        paraIndex = idx + 1
                    } else if (chapterIndex + 1 < chapterCount) {
                        onNextChapter()
                    } else {
                        playing = false
                    }
                }
            },
            onError = { err ->
                scope.launch {
                    errorMsg = err
                    playing = false
                }
            },
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { if (paraIndex > 0) paraIndex-- },
                        enabled = paraIndex > 0,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(Icons.Filled.SkipPrevious, contentDescription = stringResource(Res.string.tts_prev_para))
                    }
                    IconButton(
                        onClick = { playing = !playing },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(if (playing) Res.string.tts_pause else Res.string.tts_resume),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(
                        onClick = { if (paraIndex + 1 < paragraphs.size) paraIndex++ },
                        enabled = paraIndex + 1 < paragraphs.size,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(Icons.Filled.SkipNext, contentDescription = stringResource(Res.string.tts_next_para))
                    }
                }

                Text(
                    if (paragraphs.isNotEmpty()) {
                        stringResource(Res.string.tts_speaking_para, (paraIndex + 1).coerceAtMost(paragraphs.size), paragraphs.size)
                    } else {
                        "..."
                    },
                    fontFamily = MonoFont(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Tốc độ
                    TextButton(
                        onClick = {
                            val nextIdx = (TTS_RATES.indexOf(rate) + 1) % TTS_RATES.size
                            rate = TTS_RATES[nextIdx]
                            val cur = dev.haipham22.leechtext.util.SettingsRepository.load()
                            dev.haipham22.leechtext.util.SettingsRepository.save(cur.copy(ttsRate = rate))
                        },
                    ) {
                        Text("${rate}x", fontFamily = MonoFont(), style = MaterialTheme.typography.labelMedium)
                    }
                    // Chọn giọng đọc AI / Hệ thống
                    if (voices.isNotEmpty()) {
                        Box {
                            IconButton(onClick = { voiceMenuOpen = true }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.RecordVoiceOver, contentDescription = stringResource(Res.string.tts_voice), modifier = Modifier.size(20.dp))
                            }
                            DropdownMenu(expanded = voiceMenuOpen, onDismissRequest = { voiceMenuOpen = false }) {
                                voices.forEach { v ->
                                    val selected = v.id == selectedVoiceId
                                    DropdownMenuItem(
                                        text = { Text((if (selected) "✓ " else "") + v.name) },
                                        onClick = {
                                            selectedVoiceId = v.id
                                            voiceMenuOpen = false
                                            val cur = dev.haipham22.leechtext.util.SettingsRepository.load()
                                            dev.haipham22.leechtext.util.SettingsRepository.save(cur.copy(ttsVoice = v.id))
                                        },
                                    )
                                }
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            PlatformTts.stop()
                            onClose()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.tts_stop), modifier = Modifier.size(20.dp))
                    }
                }
            }
            errorMsg?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}
