package com.example.driverkarma.functions

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Reads a time sent by the backend, e.g. "2026-11-30T19:06:00+00:00".
 * Fractional seconds aren't always there, so they're dropped before parsing.
 * SimpleDateFormat is used because java.time needs Android 8 and the app supports 7.1.
 *
 * @param time  The time from the backend, or null
 * @return      The parsed time, or null if it's missing or can't be read
 *
 * @author  Farah Lariani
 */
fun parseBackendTime(time: String?): Date? {
    if (time == null) return null

    val trimmed = time.replace(Regex("\\.\\d+"), "")

    return try {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(trimmed)
    } catch (e: ParseException) {
        null
    }
}

/**
 * Turns a drive's end time into "At HH:MM:SS on YYYY/MM/DD" in the phone's time zone.
 *
 * @param endTime   The drive's end time from the backend
 * @return          The formatted time, or "Unknown time" if it's missing or can't be read
 *
 * @author  Farah Lariani
 */
fun formatDriveEnd(endTime: String?): String {
    val parsed = parseBackendTime(endTime) ?: return "Unknown time"

    return SimpleDateFormat("'At' HH:mm:ss 'on' yyyy/MM/dd", Locale.getDefault()).format(parsed)
}

/**
 * Works out how long a drive lasted, in whole minutes.
 *
 * @param startTime The drive's start time from the backend
 * @param endTime   The drive's end time from the backend
 * @return          The duration in minutes, or null if either time is missing or can't be read
 *
 * @author  Farah Lariani
 */
fun driveDurationMinutes(startTime: String?, endTime: String?): Int? {
    val start = parseBackendTime(startTime) ?: return null
    val end = parseBackendTime(endTime) ?: return null

    val minutes = (end.time - start.time) / 60_000

    return if (minutes < 0) null else minutes.toInt()
}

/**
 * Formats how long a drive has been running, e.g. "4:07" or "1:02:45".
 *
 * @param millis    The time since the drive started, in milliseconds
 * @return          Minutes and seconds, with hours in front once the drive passes an hour
 *
 * @author  Farah Lariani
 */
fun formatElapsed(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60

    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
