package dev.haipham22.leechtext.util

/** JVM actual — System.currentTimeMillis. */
actual fun nowMillis(): Long = System.currentTimeMillis()

/** JVM actual — SimpleDateFormat dd-MM-yyyy. */
actual fun formatDateDDMMYYYY(): String = java.text.SimpleDateFormat("dd-MM-yyyy").format(java.util.Date())

actual fun localHourOfDay(): Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)

actual fun formatDateTime(epochMillis: Long): String =
    java.text.SimpleDateFormat("dd/MM/yyyy HH:mm").format(java.util.Date(epochMillis))
