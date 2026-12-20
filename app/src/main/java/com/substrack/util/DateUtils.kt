package com.substrack.util

import com.substrack.data.ContractDurationType
import java.util.Calendar
import java.util.TimeZone

/**
 * Shared day-granularity date helpers.
 *
 * Convention (applied consistently across the app):
 * - All conversions between dates and contract durations normalize timestamps to
 *   LOCAL start-of-day (midnight) first, so DST transitions never shift a calendar day.
 * - The user-picked end date is authoritative and INCLUSIVE: the subscription is
 *   active through the end of that calendar day.
 * - Calendar arithmetic uses Calendar.add (DST-safe), never raw millisecond math.
 */
object DateUtils {

    /** Normalize a timestamp to local midnight (start of that calendar day). */
    fun startOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * Convert a local timestamp to the UTC-midnight millis representing the same
     * calendar day. Legacy: was needed by the Material 3 DatePicker, which the
     * app replaced with [com.substrack.ui.form.MonthGridCalendar] — kept only
     * because DateUtilsToUtcMillisTest still pins its behavior.
     */
    fun toUtcMillis(localMillis: Long): Long {
        val local = Calendar.getInstance().apply { timeInMillis = localMillis }
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }

    /**
     * Normalize a UTC-midnight timestamp to LOCAL midnight, preserving the picked
     * calendar day regardless of device timezone. Legacy counterpart of
     * [toUtcMillis] — kept only because DateUtilsToUtcMillisTest still pins its
     * behavior; the app no longer produces UTC-midnight timestamps.
     */
    fun startOfDayFromUtc(millis: Long): Long {
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        return Calendar.getInstance().apply {
            clear()
            set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }

    /**
     * Signed calendar-day difference between two dates: whole days from the local
     * start-of-day of [fromMillis] to the local start-of-day of [toMillis].
     * DST-safe (uses Calendar.add, not raw millisecond division).
     */
    fun daysBetween(fromMillis: Long, toMillis: Long): Long {
        val from = startOfDay(fromMillis)
        val to = startOfDay(toMillis)
        val step = if (to >= from) 1 else -1
        val cal = Calendar.getInstance().apply { timeInMillis = from }
        var days = 0L
        while (cal.timeInMillis != to) {
            cal.add(Calendar.DAY_OF_MONTH, step)
            days += step
        }
        return days
    }

    /**
     * Shift a timestamp by whole calendar days (Calendar.add on the normalized
     * start-of-day — DST-safe, no raw millisecond math). Negative values move
     * into the past. Returns local start-of-day of the resulting day.
     */
    fun shiftDays(baseMillis: Long, days: Int): Long {
        return Calendar.getInstance().apply {
            timeInMillis = startOfDay(baseMillis)
            add(Calendar.DAY_OF_MONTH, days)
        }.timeInMillis
    }

    /**
     * Calendar days from today until [targetMillis] (expiry today = 0, tomorrow = 1).
     */
    fun daysUntil(targetMillis: Long): Int = daysBetween(System.currentTimeMillis(), targetMillis).toInt()

    /**
     * Format a timestamp as a short local date+time ("dd.MM.yyyy HH:mm") for
     * user-facing labels such as the snoozed-until status line. A fresh
     * SimpleDateFormat is created per call (SimpleDateFormat is not thread-safe).
     */
    fun formatDateTime(millis: Long): String {
        val format = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault())
        return format.format(java.util.Date(millis))
    }

    /**
     * Format a timestamp as a short local date ("dd.MM.yyyy") for user-facing
     * labels such as the prolong end-date dialog. A fresh SimpleDateFormat is
     * created per call (SimpleDateFormat is not thread-safe).
     */
    fun formatDate(millis: Long): String {
        val format = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
        return format.format(java.util.Date(millis))
    }

    /**
     * Convert startDate + endDate into ContractDurationType, contractDurationValue,
     * and a normalized contractEndDate (local start-of-day).
     *
     * - endDate == null -> INDEFINITE.
     * - Day-of-month aligned positive whole-month/year span -> MONTHS/YEARS.
     * - 1..29 calendar days -> DAYS (calendar-day difference, inclusive convention).
     * - Otherwise -> SPECIFIC_DATE (contractEndDate is the single source of truth).
     */
    fun endDateToContractParams(
        startDate: Long,
        endDate: Long?
    ): Pair<Pair<ContractDurationType, Int>, Long?> {
        if (endDate == null) {
            return Pair(Pair(ContractDurationType.INDEFINITE, 0), null)
        }

        val start = startOfDay(startDate)
        val end = startOfDay(endDate)

        val startCal = Calendar.getInstance().apply { timeInMillis = start }
        val endCal = Calendar.getInstance().apply { timeInMillis = end }

        // Calculate difference in months and years (calendar-aware)
        val yearsDiff = endCal.get(Calendar.YEAR) - startCal.get(Calendar.YEAR)
        val monthsDiff = endCal.get(Calendar.MONTH) - startCal.get(Calendar.MONTH)
        val totalMonths = yearsDiff * 12 + monthsDiff

        // If exact day alignment and positive duration, use MONTHS/YEARS type
        if (endCal.get(Calendar.DAY_OF_MONTH) == startCal.get(Calendar.DAY_OF_MONTH) && totalMonths > 0) {
            return if (totalMonths >= 12) {
                val years = totalMonths / 12
                Pair(Pair(ContractDurationType.YEARS, years), end)
            } else {
                Pair(Pair(ContractDurationType.MONTHS, totalMonths), end)
            }
        }

        // Otherwise fall back to SPECIFIC_DATE or DAYS
        val daysDiff = daysBetween(start, end)
        return if (daysDiff in 1..29) {
            Pair(Pair(ContractDurationType.DAYS, daysDiff.toInt()), end)
        } else {
            Pair(Pair(ContractDurationType.SPECIFIC_DATE, 0), end)
        }
    }

    /**
     * Convert contract parameters back to an end date (local start-of-day),
     * the inverse of [endDateToContractParams] for DAYS/MONTHS/YEARS/SPECIFIC_DATE.
     *
     * - SPECIFIC_DATE: contractEndDate is authoritative (falls back to startDate).
     * - INDEFINITE: Long.MAX_VALUE.
     * - DAYS/MONTHS/YEARS: Calendar.add on the start-of-day of startDate (DST-safe).
     */
    fun contractParamsToEndDate(
        startDate: Long,
        contractDurationType: ContractDurationType,
        contractDurationValue: Int,
        contractEndDate: Long?
    ): Long {
        return when (contractDurationType) {
            ContractDurationType.SPECIFIC_DATE ->
                contractEndDate?.let { startOfDay(it) } ?: startOfDay(startDate)
            ContractDurationType.INDEFINITE -> Long.MAX_VALUE
            else -> {
                val cal = Calendar.getInstance().apply { timeInMillis = startOfDay(startDate) }
                when (contractDurationType) {
                    ContractDurationType.DAYS -> cal.add(Calendar.DAY_OF_MONTH, contractDurationValue)
                    ContractDurationType.MONTHS -> cal.add(Calendar.MONTH, contractDurationValue)
                    ContractDurationType.YEARS -> cal.add(Calendar.YEAR, contractDurationValue)
                    else -> {}
                }
                cal.timeInMillis
            }
        }
    }
}