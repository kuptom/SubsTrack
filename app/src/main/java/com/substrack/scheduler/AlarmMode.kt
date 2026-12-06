package com.substrack.scheduler

/**
 * Which AlarmManager alarm mode to use when scheduling a reminder.
 */
enum class AlarmMode {
    /** Exact, doze-friendly alarm (setExactAndAllowWhileIdle). Requires exact-alarm permission on API 31+. */
    EXACT,

    /** Inexact, doze-friendly alarm (setAndAllowWhileIdle). Safe fallback without exact-alarm permission. */
    INEXACT
}

/**
 * Pure, JVM-testable decision for which alarm mode to use.
 *
 * On API < 31 exact alarms are granted implicitly, so [canScheduleExactAlarms]
 * is ignored and EXACT is always chosen. On API 31+ (Android 12+), exact alarms
 * require the SCHEDULE_EXACT_ALARM permission; when the permission is missing
 * we fall back to INEXACT so the reminder still fires (just not at the exact
 * millisecond) instead of throwing SecurityException.
 *
 * @param apiLevel `Build.VERSION.SDK_INT` value.
 * @param canScheduleExactAlarms result of `AlarmManager.canScheduleExactAlarms()`
 *   (pass any value on API < 31; it is ignored there).
 */
internal fun resolveAlarmMode(apiLevel: Int, canScheduleExactAlarms: Boolean): AlarmMode =
    if (apiLevel < 31 || canScheduleExactAlarms) AlarmMode.EXACT else AlarmMode.INEXACT