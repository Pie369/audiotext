package dev.haipham22.leechtext.util

/** Wall-clock millis (TTL cache, timestamp) — actual per-platform. */
expect fun nowMillis(): Long

/** Ngày hiện tại format dd-MM-yyyy (cho content.opf) — actual per-platform. */
expect fun formatDateDDMMYYYY(): String

/** Giờ địa phương hiện tại (0..23) — dùng cho chế độ chủ đề Tự động theo giờ. */
expect fun localHourOfDay(): Int

/** Định dạng thời gian dd/MM/yyyy HH:mm từ epochMillis — dùng cho trạng thái đồng bộ. */
expect fun formatDateTime(epochMillis: Long): String
