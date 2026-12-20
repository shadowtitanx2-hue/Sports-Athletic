package com.example.util

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Date and time utilities pinned to America/Lima (Peru) using Peruvian Spanish formatting
 * and 12-hour clock display. Compatible with minSdk 24 without core library desugaring.
 */
object LimaTime {
    val ZONE_ID: String = "America/Lima"
    private val limaTimeZone: TimeZone = TimeZone.getTimeZone(ZONE_ID)
    private val peruLocale: Locale = Locale.forLanguageTag("es-PE")

    private fun calendarLima(): Calendar = Calendar.getInstance(limaTimeZone, peruLocale)

    fun todayDateStr(): String = formatYmd(calendarLima())

    fun tomorrowDateStr(): String = dateStrOffset(1)

    fun dateStrOffset(days: Int): String {
        val cal = calendarLima()
        cal.add(Calendar.DAY_OF_MONTH, days)
        return formatYmd(cal)
    }

    fun addDaysToDateStr(baseDateStr: String, days: Int): String {
        val cal = parseYmd(baseDateStr) ?: calendarLima()
        cal.add(Calendar.DAY_OF_MONTH, days)
        return formatYmd(cal)
    }

    fun formatYmd(cal: Calendar): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = limaTimeZone
        return sdf.format(cal.time)
    }

    fun parseYmd(dateStr: String): Calendar? {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = limaTimeZone
                isLenient = false
            }
            val parsed = sdf.parse(dateStr) ?: return null
            calendarLima().apply { time = parsed }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns ISO day of week: 1 = Lunes ... 7 = Domingo
     */
    fun dayOfWeekIso(dateStr: String): Int {
        val cal = parseYmd(dateStr) ?: return 1
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 1
        }
    }

    fun dayOfWeekName(dayIso: Int): String = when (dayIso) {
        1 -> "Lunes"
        2 -> "Martes"
        3 -> "Miércoles"
        4 -> "Jueves"
        5 -> "Viernes"
        6 -> "Sábado"
        7 -> "Domingo"
        else -> "Día"
    }

    fun formatSpanishDate(dateStr: String): String {
        val cal = parseYmd(dateStr) ?: return dateStr
        val sdf = SimpleDateFormat("EEEE d 'de' MMMM, yyyy", peruLocale)
        sdf.timeZone = limaTimeZone
        return sdf.format(cal.time).replaceFirstChar { it.uppercase(peruLocale) }
    }

    fun formatSpanishShortDate(dateStr: String): String {
        val cal = parseYmd(dateStr) ?: return dateStr
        val sdf = SimpleDateFormat("EEE d MMM", peruLocale)
        sdf.timeZone = limaTimeZone
        return sdf.format(cal.time).replaceFirstChar { it.uppercase(peruLocale) }
    }

    fun formatTimestampPe(ts: Timestamp?): String {
        if (ts == null) return "Pendiente"
        val sdf = SimpleDateFormat("dd/MM/yyyy hh:mm a", peruLocale)
        sdf.timeZone = limaTimeZone
        return sdf.format(ts.toDate())
    }

    fun formatMinutes12h(minutes: Int): String {
        val clamped = minutes.coerceIn(0, 1439)
        val hour24 = clamped / 60
        val min = clamped % 60
        val period = if (hour24 < 12) "a. m." else "p. m."
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return "%d:%02d %s".format(hour12, min, period)
    }

    fun formatRange12h(startMinutes: Int, endMinutes: Int): String =
        "${formatMinutes12h(startMinutes)} – ${formatMinutes12h(endMinutes)}"

    fun currentMinutesInLima(): Int {
        val cal = calendarLima()
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    fun monthDates(year: Int, monthZeroBased: Int): List<String> {
        val cal = calendarLima().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        return (1..maxDays).map { day ->
            cal.set(Calendar.DAY_OF_MONTH, day)
            formatYmd(cal)
        }
    }

    fun currentYearMonth(): Pair<Int, Int> {
        val cal = calendarLima()
        return cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }

    fun monthLabel(year: Int, monthZeroBased: Int): String {
        val cal = calendarLima().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val sdf = SimpleDateFormat("MMMM yyyy", peruLocale)
        sdf.timeZone = limaTimeZone
        return sdf.format(cal.time).replaceFirstChar { it.uppercase(peruLocale) }
    }
}
