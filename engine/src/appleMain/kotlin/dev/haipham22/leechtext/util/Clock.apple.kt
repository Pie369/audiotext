package dev.haipham22.leechtext.util

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970

/** Apple actual — NSDate epoch millis. */
@OptIn(ExperimentalForeignApi::class)
actual fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

/** Apple actual — NSDateFormatter dd-MM-yyyy. */
actual fun formatDateDDMMYYYY(): String {
    val formatter = NSDateFormatter()
    formatter.dateFormat = "dd-MM-yyyy"
    return formatter.stringFromDate(NSDate())
}

actual fun localHourOfDay(): Int =
    NSCalendar.currentCalendar.component(NSCalendarUnitHour, fromDate = NSDate()).toInt()

actual fun formatDateTime(epochMillis: Long): String {
    val formatter = NSDateFormatter()
    formatter.dateFormat = "dd/MM/yyyy HH:mm"
    return formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMillis / 1000.0))
}
