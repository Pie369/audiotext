package dev.haipham22.leechtext.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** setting.json (port từ models/Settings.java). SerializedName là format compat — không đổi. */
@Serializable
data class Settings(
    @SerialName("connection") var connection: ConnectionSettings? = null,
    @SerialName("style") var style: StyleSettings? = null,
    @SerialName("other") var other: OtherSettings? = null,
) {
    @Serializable
    data class ConnectionSettings(
        @SerialName("num_conn") var numConn: Int = 5,
        @SerialName("re_conn") var reConn: Int = 3,
        @SerialName("delay") var delay: Int = 10,
        @SerialName("time_out") var timeOut: Int = 30000,
        @SerialName("user_agent") var userAgent: String =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko)" +
                " Chrome/54.0.2840.71 Safari/537.36",
    )

    @Serializable
    data class StyleSettings(
        @SerialName("dropcaps") var dropcaps: StyleItem? = null,
        @SerialName("html") var html: StyleItem? = null,
        @SerialName("txt") var txt: StyleItem? = null,
        @SerialName("css") var css: StyleItem? = null,
    )

    @Serializable
    data class StyleItem(
        @SerialName("checked") var checked: Boolean = false,
        @SerialName("value") var value: String = "",
    )

    @Serializable
    data class OtherSettings(
        @SerialName("workspace") var workspace: String = "",
        @SerialName("calibre") var calibre: String = "",
        @SerialName("kindlegen") var kindlegen: String = "",
        @SerialName("theme_color") var themeColor: String = "#263238",
        @SerialName("trash") var trash: List<Trash>? = null,
        // ponytail: consenti Sentry tạm, opt-in (mặc định KHÔNG gửi) — thay bằng onboarding
        @SerialName("crash_report") var crashReport: Boolean = false,
        @SerialName("pinned_sources") var pinnedSources: List<String>? = null,
        @SerialName("reader_font_size") var readerFontSize: Int = 16,
        /** Font đọc: "" (mặc định) | serif | sans | mono — generic FontFamily, không file font. */
        @SerialName("reader_font") var readerFont: String = "",
        /** Nền đọc: light | sepia | dark — áp reader body, header theo nền. */
        @SerialName("reader_bg") var readerBg: String = "light",
        @SerialName("reader_fg") var readerFg: String = "",
        @SerialName("reader_line_height") var readerLineHeight: Float = 1.6f,
        /** Tốc độ auto-scroll reader 1..10. */
        @SerialName("reader_auto_scroll_speed") var readerAutoScrollSpeed: Int = 3,
        /** Chế độ đọc: vertical (cuộn dọc) | paged (lật trang ngang). */
        @SerialName("reader_scroll_mode") var readerScrollMode: String = "vertical",
        @SerialName("debug_log") var debugLog: Boolean = false,
        @SerialName("language") var language: String = "vi",
        /** Theme app: system | light | dark — override Dark Mode hệ thống. */
        @SerialName("app_theme") var appTheme: String = "system",
        /** Path zip plugin mã hóa đã confirm install fail — ẩn khỏi NÂNG CẤP (260906). */
        @SerialName("encrypted_paths") var encryptedPaths: List<String>? = null,
        /** Tên nguồn chết (browse rỗng) — ẩn khỏi tab Nguồn, hiện section Thử lại (260906). */
        @SerialName("broken_sources") var brokenSources: List<String>? = null,
        /** Giọng đọc AI TTS mặc định (vd: chillaudio:BV421_vivn_streaming, google:vi, openai:nova, system:...). */
        @SerialName("tts_voice") var ttsVoice: String = "chillaudio:BV421_vivn_streaming",
        @SerialName("tts_rate") var ttsRate: Float = 1.0f,
        @SerialName("tts_pitch") var ttsPitch: Float = 1.0f,
        @SerialName("tts_split_mode") var ttsSplitMode: String = "paragraph",
        @SerialName("tts_focus_mode") var ttsFocusMode: Boolean = false,
        @SerialName("tts_max_chars") var ttsMaxChars: Int = 260,
        @SerialName("tts_api_url") var ttsApiUrl: String = "https://api.openai.com/v1/audio/speech",
        @SerialName("tts_api_key") var ttsApiKey: String = "",
        /** Repo GitHub kiểm tra & tự động cập nhật (mặc định Pie369/audiotext). */
        @SerialName("github_repo") var githubRepo: String = "Pie369/audiotext",
        /** Personal Access Token cho repo GitHub private (tùy chọn). */
        @SerialName("github_token") var githubToken: String = "",
        /** Cá nhân hoá giao diện kiểu vBook: material3 | liquid_glass | flat | eink. */
        @SerialName("ui_style") var uiStyle: String = "material3",
        @SerialName("accent_color") var accentColor: String = "#0288D1",
        @SerialName("liquid_glass_mode") var liquidGlassMode: String = "translucent",
        @SerialName("app_background") var appBackground: String = "none",
        @SerialName("amoled_dark") var amoledDark: Boolean = false,
        @SerialName("driving_mode") var drivingMode: Boolean = false,
        @SerialName("driving_dim_screen") var drivingDimScreen: Boolean = true,
        /** Phông chữ & tỷ lệ kích thước chữ toàn giao diện app (system | roboto | hanken | roboto_condensed | literata | noticia). */
        @SerialName("ui_font") var uiFont: String = "system",
        @SerialName("ui_font_scale") var uiFontScale: Float = 1.0f,
        @SerialName("keep_screen_on_reading_audio") var keepScreenOnReadingAudio: Boolean = true,
        /** Đồng bộ & sao lưu Google Drive. */
        @SerialName("google_client_id") var googleClientId: String = "",
        @SerialName("google_client_secret") var googleClientSecret: String = "",
        @SerialName("google_access_token") var googleAccessToken: String = "",
        @SerialName("google_refresh_token") var googleRefreshToken: String = "",
        @SerialName("google_token_expiry") var googleTokenExpiry: Long = 0L,
        @SerialName("google_user_email") var googleUserEmail: String = "",
        @SerialName("sync_keep_count") var syncKeepCount: Int = 5,
        @SerialName("sync_auto_enabled") var syncAutoEnabled: Boolean = false,
        @SerialName("sync_last_backup_time") var syncLastBackupTime: Long = 0L,
    )
}
