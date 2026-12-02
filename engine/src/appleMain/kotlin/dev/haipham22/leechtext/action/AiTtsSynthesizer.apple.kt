package dev.haipham22.leechtext.action

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionWebSocketMessage
import platform.Foundation.NSURLSessionWebSocketMessageTypeData
import platform.Foundation.NSURLSessionWebSocketMessageTypeString
import platform.Foundation.NSURLSessionWebSocketTask
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time
import platform.darwin.DISPATCH_TIME_NOW
import platform.posix.memcpy

/** Apple/iOS actual cho ChillAudio TTS — dùng NSURLSessionWebSocketTask native của iOS. */
@OptIn(ExperimentalForeignApi::class)
internal actual fun synthesizeChillAudioMp3(
    text: String,
    speaker: String,
): ByteArray {
    val url = NSURL(string = AiTtsCatalog.CHILL_WS_URL)
    val task = NSURLSession.sharedSession.webSocketTaskWithURL(url)
    val chunks = mutableListOf<ByteArray>()
    var errMsg: String? = null
    val sem = dispatch_semaphore_create(0)
    val payload = AiTtsSynthesizer.buildChillAudioRequestJson(text, speaker)

    fun receiveNext(t: NSURLSessionWebSocketTask) {
        t.receiveMessageWithCompletionHandler { msg, err ->
            if (err != null) {
                errMsg = err.localizedDescription
                dispatch_semaphore_signal(sem)
                return@receiveMessageWithCompletionHandler
            }
            if (msg == null) {
                dispatch_semaphore_signal(sem)
                return@receiveMessageWithCompletionHandler
            }
            when (msg.type) {
                NSURLSessionWebSocketMessageTypeData -> {
                    msg.data?.let { d -> chunks.add(d.toByteArray()) }
                    receiveNext(t)
                }

                NSURLSessionWebSocketMessageTypeString -> {
                    val str = msg.string.orEmpty()
                    val event =
                        runCatching {
                            Json.parseToJsonElement(str).jsonObject["event"]?.jsonPrimitive?.content
                        }.getOrNull()
                    when (event) {
                        "TaskFinished", "TaskEnd" -> dispatch_semaphore_signal(sem)
                        "TaskFailed" -> {
                            errMsg = "ChillAudio TTS từ chối đoạn văn bản này"
                            dispatch_semaphore_signal(sem)
                        }
                        else -> receiveNext(t)
                    }
                }

                else -> receiveNext(t)
            }
        }
    }

    task.resume()
    task.sendMessage(NSURLSessionWebSocketMessage(string = payload)) { err ->
        if (err != null) {
            errMsg = err.localizedDescription
            dispatch_semaphore_signal(sem)
        } else {
            receiveNext(task)
        }
    }

    val timeout = dispatch_time(DISPATCH_TIME_NOW, 18_000_000_000L)
    val waited = dispatch_semaphore_wait(sem, timeout)
    task.cancel()
    if (waited != 0L) error("ChillAudio TTS quá hạn kết nối")
    errMsg?.let { error(it) }
    val total = chunks.sumOf { it.size }
    require(total > 0) { "ChillAudio TTS không trả về dữ liệu âm thanh" }
    val out = ByteArray(total)
    var off = 0
    for (c in chunks) {
        c.copyInto(out, off)
        off += c.size
    }
    return out
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    val bytes = ByteArray(size)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), this.bytes, this.length)
    }
    return bytes
}
