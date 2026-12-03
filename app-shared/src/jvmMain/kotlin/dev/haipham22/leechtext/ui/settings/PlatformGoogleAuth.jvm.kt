package dev.haipham22.leechtext.ui.settings

import dev.haipham22.leechtext.action.GoogleDriveSyncService
import dev.haipham22.leechtext.action.GoogleTokenResponse
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.openUrl
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder

/**
 * Windows / Desktop Google OAuth 2.0 PKCE loopback:
 * 1. Mở ServerSocket cục bộ trên 127.0.0.1:<randomPort>
 * 2. Mở trình duyệt hệ thống tới Google OAuth consent screen
 * 3. Đón callback /callback?code=... (timeout 180 giây), trả HTML xác nhận
 * 4. Đổi code lấy access_token + refresh_token + email
 */
actual suspend fun startPlatformGoogleSignIn(
    clientId: String,
    clientSecret: String,
    log: EngineLogger,
): GoogleTokenResponse = withContext(IoDispatcher) {
    val cleanId = clientId.trim()
    require(cleanId.isNotBlank()) { "Vui lòng nhập Google OAuth Client ID (Desktop) trước khi đăng nhập" }

    val verifier = GoogleDriveSyncService.generateCodeVerifier()
    val challenge = GoogleDriveSyncService.computeCodeChallenge(verifier)

    val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    server.soTimeout = 180_000
    val port = server.localPort
    val redirectUri = "http://127.0.0.1:$port/callback"
    val authUrl = GoogleDriveSyncService.buildAuthUrl(cleanId, redirectUri, challenge)

    try {
        openUrl(authUrl)
        val authCode: String =
            server.use { ss ->
                var captured: String? = null
                var errMsg: String? = null
                repeat(4) {
                    if (captured != null || errMsg != null) return@repeat
                    val socket = ss.accept()
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                        val requestLine = reader.readLine().orEmpty()
                        val path = requestLine.split(" ").getOrNull(1).orEmpty()
                        val query = path.substringAfter("?", "")
                        val params =
                            query.split("&").mapNotNull { kv ->
                                val idx = kv.indexOf('=')
                                if (idx <= 0) {
                                    null
                                } else {
                                    URLDecoder.decode(kv.substring(0, idx), "UTF-8") to
                                        URLDecoder.decode(kv.substring(idx + 1), "UTF-8")
                                }
                            }.toMap()
                        val code = params["code"]
                        val error = params["error"]
                        val html =
                            when {
                                !code.isNullOrBlank() -> {
                                    captured = code
                                    "<html><head><meta charset='utf-8'></head><body style='font-family:sans-serif;text-align:center;padding:48px'><h2>Đăng nhập Google Drive thành công!</h2><p>Bạn có thể đóng tab này và quay lại ứng dụng Audiotext.</p></body></html>"
                                }
                                !error.isNullOrBlank() -> {
                                    errMsg = "Người dùng hủy hoặc Google từ chối: $error"
                                    "<html><head><meta charset='utf-8'></head><body style='font-family:sans-serif;text-align:center;padding:48px'><h2>Đăng nhập bị hủy</h2><p>$error</p></body></html>"
                                }
                                else -> "<html><body>OK</body></html>"
                            }
                        val bodyBytes = html.toByteArray(Charsets.UTF_8)
                        val resp =
                            "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: text/html; charset=UTF-8\r\n" +
                                "Content-Length: ${bodyBytes.size}\r\n" +
                                "Connection: close\r\n\r\n"
                        val out = s.getOutputStream()
                        out.write(resp.toByteArray(Charsets.US_ASCII))
                        out.write(bodyBytes)
                        out.flush()
                    }
                }
                errMsg?.let { error(it) }
                captured ?: error("Hết thời gian chờ đăng nhập Google")
            }

        GoogleDriveSyncService.exchangeAuthCode(
            code = authCode,
            clientId = cleanId,
            clientSecret = clientSecret.trim(),
            redirectUri = redirectUri,
            codeVerifier = verifier,
            log = log,
        )
    } finally {
        runCatching { server.close() }
    }
}
