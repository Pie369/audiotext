package dev.haipham22.leechtext.ui.settings

import dev.haipham22.leechtext.action.GoogleTokenResponse
import dev.haipham22.leechtext.log.EngineLogger

/**
 * Luồng đăng nhập OAuth 2.0 PKCE với Google Drive cho từng nền tảng:
 * - Windows (JVM): mở trình duyệt + local loopback callback (http://127.0.0.1:<port>/callback).
 * - iOS: mở ASWebAuthenticationSession với URL scheme của iOS Client ID (com.googleusercontent.apps.<id>:/oauth2redirect/google).
 */
expect suspend fun startPlatformGoogleSignIn(
    clientId: String,
    clientSecret: String,
    log: EngineLogger,
): GoogleTokenResponse
