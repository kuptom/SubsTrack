package com.substrack.scheduler

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for resolveAlarmMode (com.substrack.scheduler.AlarmMode).
 *
 * Decision matrix:
 *  - API < 31: exact alarms are granted implicitly → EXACT regardless of canScheduleExactAlarms
 *  - API >= 31 with permission → EXACT
 *  - API >= 31 without permission → INEXACT (Android 12 SecurityException fallback)
 *
 * Plain JVM test (no Robolectric); resolveAlarmMode is pure and internal, accessible
 * from unit tests in the same Gradle module.
 */
class AlarmModeTest {

    // ────────────────────────────────────────────────────────────
    //  API < 31: canScheduleExactAlarms is ignored → always EXACT
    // ────────────────────────────────────────────────────────────

    @Test
    fun belowAndroid12_permissionGranted_isExact() {
        assertEquals(AlarmMode.EXACT, resolveAlarmMode(apiLevel = 21, canScheduleExactAlarms = true))
    }

    @Test
    fun belowAndroid12_permissionMissing_isStillExact() {
        // On API < 31 exact alarms need no permission; the flag must not downgrade us.
        assertEquals(AlarmMode.EXACT, resolveAlarmMode(apiLevel = 21, canScheduleExactAlarms = false))
    }

    @Test
    fun api30_permissionGranted_isExact() {
        assertEquals(AlarmMode.EXACT, resolveAlarmMode(apiLevel = 30, canScheduleExactAlarms = true))
    }

    @Test
    fun api30_permissionMissing_isStillExact() {
        // Last pre-Android-12 level — boundary just below the cutoff.
        assertEquals(AlarmMode.EXACT, resolveAlarmMode(apiLevel = 30, canScheduleExactAlarms = false))
    }

    // ────────────────────────────────────────────────────────────
    //  API >= 31 (Android 12+): permission decides
    // ────────────────────────────────────────────────────────────

    @Test
    fun android12_permissionGranted_isExact() {
        assertEquals(AlarmMode.EXACT, resolveAlarmMode(apiLevel = 31, canScheduleExactAlarms = true))
    }

    @Test
    fun android12_permissionMissing_isInexact() {
        // The critical Android 12 case: without SCHEDULE_EXACT_ALARM we must fall
        // back to setAndAllowWhileIdle instead of throwing SecurityException.
        assertEquals(AlarmMode.INEXACT, resolveAlarmMode(apiLevel = 31, canScheduleExactAlarms = false))
    }

    @Test
    fun api33_permissionGranted_isExact() {
        assertEquals(AlarmMode.EXACT, resolveAlarmMode(apiLevel = 33, canScheduleExactAlarms = true))
    }

    @Test
    fun api33_permissionMissing_isInexact() {
        assertEquals(AlarmMode.INEXACT, resolveAlarmMode(apiLevel = 33, canScheduleExactAlarms = false))
    }

    @Test
    fun api34_permissionGranted_isExact() {
        assertEquals(AlarmMode.EXACT, resolveAlarmMode(apiLevel = 34, canScheduleExactAlarms = true))
    }

    @Test
    fun api34_permissionMissing_isInexact() {
        assertEquals(AlarmMode.INEXACT, resolveAlarmMode(apiLevel = 34, canScheduleExactAlarms = false))
    }
}