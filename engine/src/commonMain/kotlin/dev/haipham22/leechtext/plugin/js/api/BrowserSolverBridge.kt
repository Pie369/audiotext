package dev.haipham22.leechtext.plugin.js.api

import kotlin.concurrent.Volatile

/**
 * Cầu nối Browser solver cho platform có WebView (Android/iOS) — UI layer
 * (app-shared) đăng ký solver lúc khởi động; engine không phụ thuộc UI.
 *
 * Solver nhận url + timeout, mở WebView/WebKit popup hiện challenge cho user
 * tương tác (hoặc tự pass), trả về HTML cuối khi thoát challenge (hoặc null
 * khi timeout/cancel). Desktop không đăng ký — dùng Playwright như cũ.
 */
object BrowserSolverBridge {
    @Volatile
    var solver: ((url: String, timeoutMs: Long) -> String?)? = null

    /**
     * Tải trang cần JS trình duyệt (vd Sáng Tác Việt) qua WebView trên iOS:
     * mở WKWebView nạp URL (có thể kèm [cookieHeader] đăng nhập), đợi `readyJs` trả về chuỗi khác rỗng
     * (hoặc user tự xác thực CAPTCHA), trả outerHTML để plugin JS phân tích.
     */
    @Volatile
    var pageLoader: ((url: String, readyJs: String?, timeoutMs: Long, cookieHeader: String?) -> String?)? = null
}
