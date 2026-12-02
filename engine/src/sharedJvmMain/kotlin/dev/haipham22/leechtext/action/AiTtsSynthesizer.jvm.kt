package dev.haipham22.leechtext.action

import dev.haipham22.leechtext.plugin.js.api.HTTP_CLIENT
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** JVM actual cho ChillAudio TTS — dùng OkHttp WebSocket có sẵn trong :engine. */
internal actual fun synthesizeChillAudioMp3(
    text: String,
    speaker: String,
): ByteArray {
    val out = ByteArrayOutputStream()
    val error = AtomicReference<String?>(null)
    val latch = CountDownLatch(1)
    val payload = AiTtsSynthesizer.buildChillAudioRequestJson(text, speaker)

    val req =
        Request
            .Builder()
            .url(AiTtsCatalog.CHILL_WS_URL)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()

    val ws =
        HTTP_CLIENT.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(
                    webSocket: WebSocket,
                    response: Response,
                ) {
                    webSocket.send(payload)
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    bytes: ByteString,
                ) {
                    synchronized(out) { out.write(bytes.toByteArray()) }
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    textMsg: String,
                ) {
                    val event =
                        runCatching {
                            Json.parseToJsonElement(textMsg).jsonObject["event"]?.jsonPrimitive?.content
                        }.getOrNull()
                    when (event) {
                        "TaskFinished", "TaskEnd" -> {
                            webSocket.close(1000, "done")
                            latch.countDown()
                        }

                        "TaskFailed" -> {
                            error.set("ChillAudio TTS từ chối đoạn văn bản này")
                            webSocket.close(1000, "failed")
                            latch.countDown()
                        }
                    }
                }

                override fun onFailure(
                    webSocket: WebSocket,
                    t: Throwable,
                    response: Response?,
                ) {
                    error.compareAndSet(null, "ChillAudio TTS lỗi kết nối: ${t.message}")
                    latch.countDown()
                }

                override fun onClosed(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) {
                    latch.countDown()
                }
            },
        )

    val finished = latch.await(18, TimeUnit.SECONDS)
    runCatching { ws.cancel() }
    if (!finished) error("ChillAudio TTS quá hạn kết nối")
    error.get()?.let { error(it) }
    val bytes = synchronized(out) { out.toByteArray() }
    require(bytes.isNotEmpty()) { "ChillAudio TTS không trả về dữ liệu âm thanh" }
    return bytes
}
