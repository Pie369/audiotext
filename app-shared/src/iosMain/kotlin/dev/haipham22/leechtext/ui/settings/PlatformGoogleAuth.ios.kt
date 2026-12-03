package dev.haipham22.leechtext.ui.settings

import dev.haipham22.leechtext.action.GoogleDriveSyncService
import dev.haipham22.leechtext.action.GoogleTokenResponse
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.ui.IoDispatcher
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem
import platform.UIKit.UIApplication
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private var activeAuthSession: ASWebAuthenticationSession? = null
private var activeAnchorProvider: NSObject? = null

@OptIn(ExperimentalForeignApi::class)
private class IosPresentationAnchorProvider :
    NSObject(),
    ASWebAuthenticationPresentationContextProvidingProtocol {
    override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor {
        val app = UIApplication.sharedApplication
        val sceneWin =
            app.connectedScenes
                .filterIsInstance<UIWindowScene>()
                .flatMap { it.windows.filterIsInstance<UIWindow>() }
                .firstOrNull { it.isKeyWindow() }
        return sceneWin ?: app.keyWindow ?: UIWindow()
    }
}

/**
 * iOS Google OAuth 2.0 PKCE dùng ASWebAuthenticationSession (native iOS SDK, không cần CocoaPods).
 * Redirect URI chuẩn iOS OAuth Client ID: `com.googleusercontent.apps.<id>:/oauth2redirect/google`.
 */
@OptIn(ExperimentalForeignApi::class)
actual suspend fun startPlatformGoogleSignIn(
    clientId: String,
    clientSecret: String,
    log: EngineLogger,
): GoogleTokenResponse {
    val cleanId = clientId.trim()
    require(cleanId.isNotBlank()) { "Vui lòng nhập Google OAuth Client ID (iOS) trước khi đăng nhập" }

    val reversedScheme =
        if (cleanId.endsWith(".apps.googleusercontent.com")) {
            "com.googleusercontent.apps." + cleanId.removeSuffix(".apps.googleusercontent.com")
        } else {
            "audiotext"
        }
    val redirectUri = "$reversedScheme:/oauth2redirect/google"
    val verifier = GoogleDriveSyncService.generateCodeVerifier()
    val challenge = GoogleDriveSyncService.computeCodeChallenge(verifier)
    val authUrl = GoogleDriveSyncService.buildAuthUrl(cleanId, redirectUri, challenge)

    val authCode =
        suspendCancellableCoroutine<String> { cont ->
            dispatch_async(dispatch_get_main_queue()) {
                val nsUrl = NSURL.URLWithString(authUrl)
                if (nsUrl == null) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("URL đăng nhập Google không hợp lệ"))
                    return@dispatch_async
                }
                val provider = IosPresentationAnchorProvider()
                activeAnchorProvider = provider
                val session =
                    ASWebAuthenticationSession(
                        uRL = nsUrl,
                        callbackURLScheme = reversedScheme,
                        completionHandler = { callbackUrl, nsError ->
                            activeAuthSession = null
                            activeAnchorProvider = null
                            if (!cont.isActive) return@ASWebAuthenticationSession
                            if (nsError != null) {
                                cont.resumeWithException(IllegalStateException(nsError.localizedDescription))
                                return@ASWebAuthenticationSession
                            }
                            val urlStr = callbackUrl?.absoluteString
                            if (callbackUrl == null || urlStr.isNullOrBlank()) {
                                cont.resumeWithException(IllegalStateException("Không nhận được callback từ Google"))
                                return@ASWebAuthenticationSession
                            }
                            val comps = NSURLComponents.componentsWithURL(callbackUrl, resolvingAgainstBaseURL = false)
                            val items = comps?.queryItems?.filterIsInstance<NSURLQueryItem>().orEmpty()
                            val code = items.firstOrNull { it.name == "code" }?.value
                            val err = items.firstOrNull { it.name == "error" }?.value
                            when {
                                !code.isNullOrBlank() -> cont.resume(code)
                                !err.isNullOrBlank() -> cont.resumeWithException(IllegalStateException("Google OAuth lỗi: $err"))
                                else -> cont.resumeWithException(IllegalStateException("Không tìm thấy mã xác thực trong callback"))
                            }
                        },
                    )
                session.presentationContextProvider = provider
                session.prefersEphemeralWebBrowserSession = false
                activeAuthSession = session
                val started = session.start()
                if (!started && cont.isActive) {
                    activeAuthSession = null
                    activeAnchorProvider = null
                    cont.resumeWithException(IllegalStateException("Không thể mở phiên đăng nhập Google trên iOS"))
                }
            }
            cont.invokeOnCancellation {
                dispatch_async(dispatch_get_main_queue()) {
                    activeAuthSession?.cancel()
                    activeAuthSession = null
                    activeAnchorProvider = null
                }
            }
        }

    return withContext(IoDispatcher) {
        GoogleDriveSyncService.exchangeAuthCode(
            code = authCode,
            clientId = cleanId,
            clientSecret = clientSecret.trim(),
            redirectUri = redirectUri,
            codeVerifier = verifier,
            log = log,
        )
    }
}
