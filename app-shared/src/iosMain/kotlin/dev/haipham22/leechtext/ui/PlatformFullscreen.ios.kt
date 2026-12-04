package dev.haipham22.leechtext.ui

import platform.UIKit.UIApplication
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

// ponytail: iOS chưa có API full-screen từ KMP — no-op, thêm khi integrate UIKit controller.
actual fun togglePlatformFullscreen() = Unit

actual fun setPlatformKeepScreenOn(enabled: Boolean) {
    dispatch_async(dispatch_get_main_queue()) {
        UIApplication.sharedApplication.idleTimerDisabled = enabled
    }
}
