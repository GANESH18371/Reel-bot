package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object IstClockUtils {
    private val istTz: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")
    private val utcTz: TimeZone = TimeZone.getTimeZone("UTC")

    fun todayIstDateString(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = istTz }
        return sdf.format(Date(nowMs))
    }

    fun currentIstDisplayTime(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("hh:mm:ss a 'IST'", Locale.US).apply { timeZone = istTz }
        return sdf.format(Date(nowMs))
    }

    fun currentIstFriendlyDate(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("EEE, dd MMM yyyy", Locale.US).apply { timeZone = istTz }
        return sdf.format(Date(nowMs))
    }

    fun millisUntilTomorrowIst(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance(istTz).apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return (cal.timeInMillis - nowMs).coerceAtLeast(0L)
    }

    /**
     * Parses "HH:mm" in IST and returns Pair(utcIsoString, millisUntilTarget)
     */
    fun nextScheduledOccurrenceIst(
        hhMm: String,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<String, Long> {
        val parts = hhMm.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 20
        val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 30

        val cal = Calendar.getInstance(istTz).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMs) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        val utcSdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = utcTz
        }
        return utcSdf.format(Date(cal.timeInMillis)) to (cal.timeInMillis - nowMs)
    }

    fun formatHhMmTo12Hour(hhMm: String): String {
        val parts = hhMm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 20
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 30
        val amPm = if (h >= 12) "PM" else "AM"
        val h12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        return String.format(Locale.US, "%d:%02d %s IST", h12, m, amPm)
    }

    fun formatCountdown(millis: Long): String {
        val totalSec = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
    }
}
