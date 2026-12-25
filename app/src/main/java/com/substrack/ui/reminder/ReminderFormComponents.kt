package com.substrack.ui.reminder

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import com.substrack.R
import com.substrack.data.ContractDurationType
import com.substrack.data.ReminderIntervalUnit
import com.substrack.data.Subscription
import com.substrack.data.getPeriodicReminderTriggerDayMillis
import com.substrack.ui.form.SimpleDatePickerDialog
import com.substrack.util.DateUtils
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Shared reminder-form state used by BOTH reminder UIs (the Add/Edit wizard's
 * [com.substrack.ui.contract.ReminderSettingsCard] reminder card and
 * [ReminderSettingsDialog]) so the two can never drift:
 *
 *  - [daysBefore] — reminder lead time in days: for finite contracts the days
 *    before expiry; for INDEFINITE contracts the days before each periodic
 *    trigger day ([Subscription.getPeriodicReminderTriggerDayMillis]).
 *  - [intervalValue] / [intervalUnit] — periodic reminder interval magnitude
 *    and unit (INDEFINITE contracts only; null disables the periodic reminder).
 *  - [timeHour] / [timeMinutes] — time of day the reminder is sent: hour
 *    (0–23) plus the minute component, whose valid values are 0 or 30 (the
 *    analog dial snaps to 30-minute steps).
 */
data class ReminderFormState(
    val daysBefore: Int = 14,
    val intervalValue: Int? = null,
    val intervalUnit: ReminderIntervalUnit = ReminderIntervalUnit.MONTHS,
    val timeHour: Int = 12,
    /** Minute component of [timeHour]; valid values are 0 or 30 (dial snap). */
    val timeMinutes: Int = 0
) : java.io.Serializable {
    companion object {
        /** Valid magnitude range per interval unit (used by the custom input). */
        fun intervalRange(unit: ReminderIntervalUnit): IntRange = when (unit) {
            ReminderIntervalUnit.DAYS -> 1..365
            ReminderIntervalUnit.WEEKS -> 1..52
            ReminderIntervalUnit.MONTHS -> 1..60
            ReminderIntervalUnit.YEARS -> 1..10
        }

        val DEFAULT = ReminderFormState()
    }

    /**
     * Interval magnitude clamped into the valid range for [intervalUnit].
     * Null stays null (periodic reminder disabled); non-null values are
     * floored at the range minimum, so a typed 0/negative becomes 1.
     */
    fun clampedInterval(): Int? =
        intervalValue?.coerceIn(intervalRange(intervalUnit))

    /**
     * Clamped copy used at every persistence site (wizard insert/edit and
     * ReminderSettingsDialog) so both UI paths — and therefore the scheduler —
     * always see the same, in-range values. The lead time is floored at 0:
     * 0 = remind ON the contract end date itself (the finite-contract slider's
     * right edge); negatives are corrected, never persisted.
     */
    fun clampForPersistence(): ReminderFormState = copy(
        daysBefore = daysBefore.coerceAtLeast(0),
        intervalValue = clampedInterval(),
        timeHour = timeHour.coerceIn(0, 23),
        // The dial snaps to 30-minute steps: anything >= 30 means the :30
        // slot, anything below means :00.
        timeMinutes = if (timeMinutes >= 30) 30 else 0
    )
}

/**
 * Computes the reminder trigger timestamp for the LIVE PREVIEW row: the exact
 * day the reminder fires at [ReminderFormState.timeHour].
 *
 *  - INDEFINITE ([isIndefinite] = true): periodic model — next anniversary of
 *    [startDate] minus [ReminderFormState.daysBefore] days, resolved by
 *    [Subscription.getPeriodicReminderTriggerDayMillis] (DST-safe, same code
 *    path as the scheduler). Returns null when the interval is invalid/unset.
 *  - Finite: contract expiry (start-of-day of [endDate]) minus
 *    [ReminderFormState.daysBefore] days (DST-safe DateUtils.shiftDays).
 *    0 is a valid lead time — the preview then lands ON the expiry day.
 *
 * Pure preview — no dismissal/enable gates are applied (those belong to the
 * scheduler/worker at fire time).
 */
fun computeReminderPreviewMillis(
    startDate: Long,
    endDate: Long?,
    isIndefinite: Boolean,
    state: ReminderFormState
): Long? {
    // Reminder time as total minutes-of-day (hour + 30-minute-step minutes,
    // clamped safely) — the same split the scheduler/ReminderGate use.
    val totalMinutes = state.timeHour.coerceIn(0, 23) * 60 + (if (state.timeMinutes >= 30) 30 else 0)
    val hour = totalMinutes / 60
    val day: Long? = if (isIndefinite) {
        val value = state.clampedInterval() ?: return null
        Subscription(
            id = 0,
            name = "",
            startDate = startDate,
            contractDurationType = ContractDurationType.INDEFINITE,
            reminderDaysBefore = state.daysBefore.coerceAtLeast(1),
            reminderTimeHour = hour,
            reminderIntervalValue = value,
            reminderIntervalUnit = state.intervalUnit
        ).getPeriodicReminderTriggerDayMillis()
    } else {
        if (endDate == null || endDate == Long.MAX_VALUE) return null
        // Finite: 0 is a valid lead time (remind ON the expiry day); only
        // negatives are corrected. The periodic branch above stays >= 1 —
        // INDEFINITE-contract semantics are deliberately unchanged.
        DateUtils.shiftDays(DateUtils.startOfDay(endDate), -state.daysBefore.coerceAtLeast(0))
    }
    if (day == null) return null

    // Time-of-day at the trigger day (Calendar arithmetic — DST-safe).
    return Calendar.getInstance().apply {
        timeInMillis = day
        set(Calendar.HOUR_OF_DAY, totalMinutes / 60)
        set(Calendar.MINUTE, totalMinutes % 60)
    }.timeInMillis
}

/**
 * Blue "why" strip explaining the reminder model — shared by the wizard card
 * and the settings dialog so the wording stays identical.
 */
@Composable
fun ReminderWhyBox(text: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF1565C0),
            modifier = Modifier.padding(12.dp)
        )
    }
}

/**
 * Locale-independent 12-hour clock components: the 12-hour number shown on
 * the dial (1–12, where 12 covers both midnight and noon) and the AM/PM flag.
 * The labels themselves come from string resources so they stay localizable;
 * this helper only does the arithmetic (pure, unit-testable).
 */
fun time12Components(hour: Int, minutes: Int): Pair<Int, Boolean> {
    val h = ((hour % 12) + 12) % 12
    return (if (h == 0) 12 else h) to (hour >= 12)
}

/**
 * Formats [hour]:[minutes] as e.g. "2:30 PM" using the supplied (already
 * localized) AM/PM labels — locale-independent 12-hour format.
 */
fun formatTime12(hour: Int, minutes: Int, amLabel: String, pmLabel: String): String {
    val (h12, isPm) = time12Components(hour, minutes)
    return "%d:%02d %s".format(h12, minutes.coerceIn(0, 59), if (isPm) pmLabel else amLabel)
}

/**
 * Maps a drag angle on [ReminderTimeDial] (degrees, 0° at the 12-o'clock
 * position, clockwise) to a minutes-of-day slot snapped to 30-minute steps
 * (0, 30, …, 690). On the 12-hour dial each hour occupies 30° and each
 * 30-minute slot 15°; the 24 slots cover the full circle and the slot just
 * past 360° wraps back to 0. Pure — unit-testable without Compose.
 */
fun dialAngleToMinutesOfDay(angleDegrees: Double): Int {
    val normalized = ((angleDegrees % 360.0) + 360.0) % 360.0
    val slot = Math.round(normalized / 15.0).toInt() % 24
    return slot * 30
}

/**
 * "ČAS UPOZORNĚNÍ" row: analog 12-hour clock dial ([ReminderTimeDial]) that
 * snaps to 30-minute steps, with an AM/PM indicator. Shared by the wizard card
 * and the settings dialog.
 */
@Composable
fun ReminderTimeRow(
    timeHour: Int,
    timeMinutes: Int,
    onTimeChange: (hour: Int, minutes: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.reminder_time_header),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        ReminderTimeDial(
            timeHour = timeHour,
            timeMinutes = timeMinutes,
            onTimeChange = onTimeChange
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.reminder_time_dial_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Analog 12-hour clock dial for picking the reminder time of day:
 *
 *  - face with 12 hour labels (12 at the top, 3 right, 6 bottom, 9 left) and
 *    30-minute tick marks (long = hour, short = half hour);
 *  - draggable hand — the drag angle maps to a minutes-of-day slot snapped to
 *    the nearest 30 minutes via [dialAngleToMinutesOfDay];
 *  - AM/PM indicator in the center — tap it to toggle AM/PM (a 12-hour dial
 *    position alone cannot distinguish e.g. 6 AM from 6 PM);
 *  - the selected time below, e.g. "2:30 PM" (locale-independent 12h format).
 *
 * AM/PM is preserved across drags: the hand position selects the hour slot,
 * the center indicator decides the half-day.
 */
@Composable
fun ReminderTimeDial(
    timeHour: Int,
    timeMinutes: Int,
    onTimeChange: (hour: Int, minutes: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isPm = timeHour >= 12
    val minute = if (timeMinutes >= 30) 30 else 0
    // 12-hour dial position: hour 0/12 => 12 o'clock (top), 15 => 3, etc.
    val hour12 = ((timeHour % 12) + 12) % 12
    // Hand angle: 0° at 12 o'clock, clockwise; 30° per hour, 15° per half hour.
    val handAngleDegrees = hour12 * 30.0 + minute * 0.5
    val amLabel = stringResource(R.string.reminder_time_am)
    val pmLabel = stringResource(R.string.reminder_time_pm)

    // Gesture handlers read the CURRENT values via rememberUpdatedState: the
    // pointerInput lambdas are keyed only on isPm, so capturing timeHour /
    // minute / onTimeChange directly would go stale (e.g. a tap after a drag
    // within the same half-day would emit the pre-drag hour, and a caller
    // whose callback closes over mutable state could revert it).
    val isPmState = rememberUpdatedState(isPm)
    val onTimeChangeState = rememberUpdatedState(onTimeChange)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(180.dp)
                // Drag anywhere on the face moves the hand to the nearest
                // 30-minute slot under the finger.
                .pointerInput(isPm) {
                    detectDragGestures { change, _ ->
                        val c = size.width / 2f
                        val dx = change.position.x - c
                        val dy = change.position.y - c
                        if (dx != 0f || dy != 0f) {
                            // Angle from 12 o'clock, clockwise, in degrees.
                            val angle = Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble()))
                            val minutesOfDay = dialAngleToMinutesOfDay(angle)
                            val newHour12 = (minutesOfDay / 60) % 12
                            val newMinute = minutesOfDay % 60
                            // AM/PM is preserved from the current state.
                            val newHour = if (isPmState.value) (newHour12 + 12) % 24 else newHour12
                            onTimeChangeState.value(newHour, newMinute)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // Theme colors captured OUTSIDE the Canvas draw scope (it is not
            // @Composable, so MaterialTheme cannot be read inside it).
            val faceColor = MaterialTheme.colorScheme.surface
            val rimColor = MaterialTheme.colorScheme.outlineVariant
            val tickColor = MaterialTheme.colorScheme.outline
            val labelColor = MaterialTheme.colorScheme.onSurface.toArgb()
            val handColor = MaterialTheme.colorScheme.primary
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f
                // Face + rim.
                drawCircle(
                    color = faceColor,
                    radius = radius,
                    center = center
                )
                drawCircle(
                    color = rimColor,
                    radius = radius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
                // Tick marks: 12 long hour ticks + 12 short half-hour ticks.
                for (i in 0 until 24) {
                    val angle = Math.toRadians(i * 15.0)
                    val isHourTick = i % 2 == 0
                    val inner = radius * if (isHourTick) 0.88f else 0.93f
                    val outer = radius * 0.97f
                    drawLine(
                        color = tickColor,
                        start = Offset(
                            center.x + (sin(angle) * inner).toFloat(),
                            center.y - (cos(angle) * inner).toFloat()
                        ),
                        end = Offset(
                            center.x + (sin(angle) * outer).toFloat(),
                            center.y - (cos(angle) * outer).toFloat()
                        ),
                        strokeWidth = if (isHourTick) 3.dp.toPx() else 1.5.dp.toPx()
                    )
                }
                // Hour labels 12, 1, …, 11 (12 at the top, 3 right, 6 bottom, 9 left).
                val labelPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = radius * 0.13f
                    color = labelColor
                }
                for (h in 1..12) {
                    val angle = Math.toRadians(h * 30.0)
                    val r = radius * 0.74f
                    val x = center.x + (sin(angle) * r).toFloat()
                    val y = center.y - (cos(angle) * r).toFloat() -
                        (labelPaint.descent() + labelPaint.ascent()) / 2f
                    drawContext.canvas.nativeCanvas.drawText(h.toString(), x, y, labelPaint)
                }
                // Hand from the center to the selected slot.
                val handAngle = Math.toRadians(handAngleDegrees)
                val handEnd = Offset(
                    center.x + (sin(handAngle) * radius * 0.62f).toFloat(),
                    center.y - (cos(handAngle) * radius * 0.62f).toFloat()
                )
                drawLine(
                    color = handColor,
                    start = center,
                    end = handEnd,
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = handColor,
                    radius = 7.dp.toPx(),
                    center = handEnd
                )
            }
        }
        // AM/PM segmented control below the dial (replaces the old center
        // indicator that overlapped the hand). Tapping the active half is a
        // no-op; the other half flips the half-day, minutes preserved.
        Row(
            modifier = Modifier
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(20.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Text(
                text = amLabel,
                modifier = Modifier
                    .clip(RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp))
                    .background(if (!isPm) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable(enabled = isPm) { onTimeChange(timeHour - 12, minute) }
                    .padding(horizontal = 30.dp, vertical = 8.dp),
                color = if (!isPm) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = pmLabel,
                modifier = Modifier
                    .clip(RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp))
                    .background(if (isPm) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable(enabled = !isPm) { onTimeChange(timeHour + 12, minute) }
                    .padding(horizontal = 30.dp, vertical = 8.dp),
                color = if (isPm) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        // Selected time, e.g. "2:30 PM" (locale-independent 12h format).
        Text(
            text = formatTime12(timeHour, minute, amLabel, pmLabel),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Green LIVE PREVIEW row: schedule icon + "Připomínka přijde <datum> v <čas>".
 * Computed from [computeReminderPreviewMillis]; hidden when no valid trigger
 * can be derived.
 */
@Composable
fun ReminderLivePreviewRow(
    startDate: Long,
    endDate: Long?,
    isIndefinite: Boolean,
    state: ReminderFormState,
    modifier: Modifier = Modifier
) {
    val millis = computeReminderPreviewMillis(startDate, endDate, isIndefinite, state) ?: return
    // Display formatting only; runtime locale changes are not a concern here.
    @Suppress("NonObservableLocale")
    val dateText = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(millis))
    // Locale-independent 12-hour format ("2:30 PM"); AM/PM labels localized.
    val timeText = formatTime12(
        state.timeHour,
        if (state.timeMinutes >= 30) 30 else 0,
        stringResource(R.string.reminder_time_am),
        stringResource(R.string.reminder_time_pm)
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = Color(0xFFE8F5E9),
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Material icon instead of an emoji prefix — emoji renders badly on
        // some devices (color-glyph fallback shows as a square).
        Icon(
            imageVector = Icons.Default.Schedule,
            contentDescription = null,
            modifier = Modifier
                .size(18.dp)
                .padding(end = 8.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = stringResource(R.string.reminder_preview, dateText, timeText),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF2E7D32)
        )
    }
}

/**
 * Custom periodic interval input: numeric magnitude + segmented unit selector
 * (dní | týdnů | měsíců | let). Used by the INDEFINITE-contract "Vlastní…"
 * option in both reminder UIs. Magnitude is clamped to the per-unit valid
 * range on every change (DAYS 1–365, WEEKS 1–52, MONTHS 1–60, YEARS 1–10).
 */
@Composable
fun ReminderIntervalCustomInput(
    value: Int,
    unit: ReminderIntervalUnit,
    onValueChange: (Int) -> Unit,
    onUnitChange: (ReminderIntervalUnit) -> Unit,
    modifier: Modifier = Modifier
) {
    val unitLabels = listOf(
            stringResource(R.string.reminder_unit_days),
            stringResource(R.string.reminder_unit_weeks),
            stringResource(R.string.reminder_unit_months),
            stringResource(R.string.reminder_unit_years)
        )
    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value.toString(),
            onValueChange = { raw ->
                raw.toIntOrNull()?.let { parsed ->
                    val range = ReminderFormState.intervalRange(unit)
                    onValueChange(parsed.coerceIn(range.first, range.last))
                }
            },
            label = { Text(stringResource(R.string.reminder_interval_value_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        com.substrack.ui.contract.SelectionSegmentedRow(
            segments = ReminderIntervalUnit.entries.map { u ->
                com.substrack.ui.contract.SelectionSegment(label = unitLabels[u.ordinal])
            },
            selectedIndex = unit.ordinal,
            onSelect = { index ->
                val newUnit = ReminderIntervalUnit.entries[index]
                onUnitChange(newUnit)
                // Keep the magnitude valid for the newly selected unit.
                val range = ReminderFormState.intervalRange(newUnit)
                onValueChange(value.coerceIn(range.first, range.last))
            }
        )
    }
}// ==================== Pure lead-time slider mapping (testable seam) ====================

/**
 * Pure result of the finite-contract lead-time slider date mapping, extracted
 * from [ReminderFiniteLeadTimeSlider] so the arithmetic is unit-testable
 * without Compose (project convention: pure helpers + thin composable).
 *
 *  - [leftAnchor] — start-of-day of the slider's LEFT edge: startOfDay(startDate)
 *    when the contract has not started yet, otherwise startOfDay(nowMillis)
 *    ("observation day").
 *  - [totalDays] — DateUtils.daysBetween(leftAnchor, startOfDay(endDate)); the
 *    slider has totalDays + 1 discrete positions, right edge = expiry day.
 */
data class ReminderLeadTimeModel(
    val leftAnchor: Long,
    val totalDays: Long
)

/**
 * ANR hardening horizon for [computeReminderLeadTimeModel]: [DateUtils.daysBetween]
 * walks day-by-day toward the target date, so sentinel/absurd dates must be
 * rejected BEFORE the loop can run toward them. [Long.MAX_VALUE] (the
 * INDEFINITE sentinel) and anything beyond a 20-year horizon are degenerate.
 */
private const val MAX_REASONABLE_HORIZON_MILLIS = 20L * 365L * 24L * 60L * 60L * 1000L

/**
 * Computes the slider date mapping. Returns null in the degenerate case —
 * contract ends TODAY or earlier (endDate <= left anchor), i.e. there is
 * nothing to schedule — where the composable hides the slider entirely.
 * The same degenerate contract covers sentinel/absurd dates (see
 * [MAX_REASONABLE_HORIZON_MILLIS]).
 */
fun computeReminderLeadTimeModel(
    startDate: Long,
    endDate: Long,
    nowMillis: Long = System.currentTimeMillis()
): ReminderLeadTimeModel? {
    // Reject sentinel/absurd dates before any day-by-day walk can start.
    if (
        endDate == Long.MAX_VALUE || endDate == Long.MIN_VALUE ||
        startDate == Long.MAX_VALUE || startDate == Long.MIN_VALUE ||
        endDate > nowMillis + MAX_REASONABLE_HORIZON_MILLIS ||
        endDate < nowMillis - MAX_REASONABLE_HORIZON_MILLIS ||
        startDate > nowMillis + MAX_REASONABLE_HORIZON_MILLIS
    ) return null

    val end = DateUtils.startOfDay(endDate)
    val start = DateUtils.startOfDay(startDate)
    val today = DateUtils.startOfDay(nowMillis)
    val leftAnchor = if (start > today) start else today
    val totalDays = DateUtils.daysBetween(leftAnchor, end)
    if (totalDays <= 0L) return null
    return ReminderLeadTimeModel(leftAnchor, totalDays)
}

/**
 * Slider position (days after the left anchor, 0..totalDays) derived from the
 * persisted lead time [daysBefore]; out-of-range values are clamped into
 * 0..totalDays first, so daysBefore >= totalDays lands on the left edge.
 */
fun leadTimeSliderPosition(totalDays: Long, daysBefore: Int): Int {
    val max = totalDays.toInt()
    return max - daysBefore.coerceIn(0, max)
}

/**
 * Lead time reported to onDaysBeforeChange for a slider value [position]
 * (days after the left anchor); clamped so a negative lead time can never be
 * produced (position past the right edge => 0 days before expiry).
 */
fun leadTimeDaysBefore(totalDays: Long, position: Long): Int {
    val max = totalDays.toInt()
    // Clamp BEFORE subtracting so extreme positions (e.g. Long.MIN_VALUE)
    // cannot overflow the arithmetic.
    val clamped = position.coerceIn(0L, totalDays)
    return (totalDays - clamped).toInt()
}

/**
 * Invariant used by [ReminderFiniteLeadTimeSlider] to keep the thumb, the
 * computed label AND the persisted [ReminderFormState.daysBefore] consistent
 * when the externally stored lead time exceeds the remaining window
 * (e.g. configured 7 days before expiry, but the contract ends in 3 days):
 * the effective lead time saturates at the slider's total span, so neither
 * the label nor a "save without dragging" can produce a reminder date in
 * the past. Negative lead times stay 0 (remind ON the end date).
 */
fun clampLeadTimeToWindow(totalDays: Long, daysBefore: Int): Int =
    daysBefore.coerceIn(0, totalDays.toInt())

/**
 * "KDY PŘIPOMENOUT" slider for FINITE contracts — the single shared UI used
 * by both the Add/Edit wizard card and [ReminderSettingsDialog] so the two
 * can never drift (project convention).
 *
 * Mapping (whole days only):
 *  - right edge  = contract end date ([endDate], normalized to start-of-day):
 *    0 days before expiry;
 *  - left edge   = "observation day": [startDate] if it is in the future,
 *    otherwise today (both normalized via [DateUtils.startOfDay]).
 *
 * The slider position p (0..totalDays) maps to the reminder date
 * leftAnchor + p days; the lead time reported to [onDaysBeforeChange] is
 * DateUtils.daysBetween(reminderDate, endDate), clamped to >= 0 — a negative
 * lead time can never be produced.
 *
 * Degenerate cases (contract ends today or already ended, i.e. endDate <=
 * left anchor): the slider is not shown at all; an explanatory hint replaces
 * it instead.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ReminderFiniteLeadTimeSlider(
    startDate: Long,
    endDate: Long,
    daysBefore: Int,
    onDaysBeforeChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val model = computeReminderLeadTimeModel(startDate, endDate)

    // Local state for the tappable date row's picker (same pattern as
    // ContractPeriodSelector) — no new persistence; confirming the picker only
    // writes daysBefore, and the slider thumb/label/preview re-derive via the
    // existing leadTimeSliderPosition/clamp logic.
    var showDatePicker by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (model == null) {
            // Contract ends today or has already ended — nothing to schedule.
            Text(
                text = stringResource(R.string.reminder_slider_ended),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Column
        }

        // Slider value = days AFTER the left anchor; the right edge
        // (value = totalDays) is the end date = 0 days before expiry.
        // remember keyed on BOTH totalDays and daysBefore so the thumb
        // re-derives when the contract end date changes OR when daysBefore
        // is set externally. The re-derivation is idempotent during drags:
        // onValueChange only writes daysBefore, and leadTimeSliderPosition
        // is the exact inverse of leadTimeDaysBefore, so re-deriving from
        // the value just written yields the same position — no feedback loop.
        val totalDays = model.totalDays
        // Saturate the externally configured lead time to the remaining
        // window: a configured lead beyond the end date (e.g. 7 days before
        // expiry, contract ends in 3) must NOT produce a thumb past the left
        // edge nor a past-date label/preview — clampLeadTimeToWindow keeps
        // the thumb, the label and the persisted daysBefore consistent.
        val effectiveDaysBefore = clampLeadTimeToWindow(totalDays, daysBefore)
        // When the window shrinks below the configured lead (e.g. after the
        // user edits dates in step 1), correct the STORED state once so a
        // save without dragging cannot persist a past-dated reminder. The
        // effect only writes when daysBefore > totalDays, and after the write
        // the key (daysBefore <= totalDays) no longer matches — settles.
        LaunchedEffect(totalDays, daysBefore) {
            if (daysBefore > totalDays) {
                // Saturate to the slider's LEFT edge = the whole remaining
                // window (lead == totalDays), matching effectiveDaysBefore —
                // NOT the right edge (0 = remind on the end date).
                onDaysBeforeChange(effectiveDaysBefore)
            }
        }
        var sliderValue by remember(totalDays, effectiveDaysBefore) {
            mutableStateOf(leadTimeSliderPosition(totalDays, effectiveDaysBefore).toFloat())
        }

        // Computed reminder date label, formatted like ReminderLivePreviewRow.
        val reminderDate = DateUtils.shiftDays(model.leftAnchor, sliderValue.toInt())
        val leadDays = DateUtils.daysBetween(reminderDate, DateUtils.startOfDay(endDate))
            .coerceAtLeast(0L).toInt()
        // Display formatting only; runtime locale changes are not a concern here.
        @Suppress("NonObservableLocale")
        val dateText = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(reminderDate))

        // Value bubble above the thumb: shows the reminder date and follows
        // the slider position (thumb inset approximated by padPx).
        val fraction = if (totalDays == 0L) 0f else sliderValue / totalDays.toFloat()
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val padPx = with(LocalDensity.current) { 18.dp.toPx() }
            val usable = (constraints.maxWidth - 2 * padPx).coerceAtLeast(0f)
            val x = padPx + fraction * usable
            val bubblePad = with(LocalDensity.current) { 8.dp.toPx() }.roundToInt()
            Column {
                Box(modifier = Modifier.fillMaxWidth().height(30.dp)) {
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val maxLeft = (constraints.maxWidth - placeable.width - bubblePad)
                                    .coerceAtLeast(bubblePad)
                                val left = (x - placeable.width / 2f)
                                    .roundToInt()
                                    .coerceIn(bubblePad, maxLeft)
                                layout(placeable.width, placeable.height) {
                                    placeable.place(left, 0)
                                }
                            }
                            .background(
                                MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Slider(
                    value = sliderValue,
                    onValueChange = { newValue ->
                        sliderValue = newValue
                        onDaysBeforeChange(leadTimeDaysBefore(totalDays, newValue.toLong()))
                    },
                    valueRange = 0f..totalDays.toFloat(),
                    // totalDays + 1 discrete positions ⇒ totalDays - 1 steps.
                    steps = (totalDays - 1L).toInt().coerceAtLeast(0),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        val isToday = reminderDate == DateUtils.startOfDay(System.currentTimeMillis())
        val endsInText = pluralStringResource(
            id = R.plurals.reminder_slider_ends_in,
            count = leadDays,
            leadDays
        )
        val labelText = when {
            leadDays == 0 -> stringResource(R.string.reminder_slider_end_day, dateText)
            isToday -> stringResource(
                R.string.reminder_slider_full,
                stringResource(R.string.reminder_slider_today),
                endsInText
            )
            else -> stringResource(
                R.string.reminder_slider_full,
                dateText,
                endsInText
            )
        }
        // Tappable date row: shows the currently selected reminder date and
        // opens a date picker constrained to [today, contract end] — past dates
        // and dates after the contract end are disabled in the calendar grid.
        // Confirming only writes daysBefore; the slider thumb, this row and the
        // live preview re-derive automatically via the existing clamp logic.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp)
                )
                .clickable { showDatePicker = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = labelText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.change),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = " ›",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        if (showDatePicker) {
            SimpleDatePickerDialog(
                initialDate = reminderDate,
                // Past dates and dates after the contract end are disabled.
                allowedRange = DateUtils.startOfDay(System.currentTimeMillis())..
                    DateUtils.startOfDay(endDate),
                onDismiss = { showDatePicker = false },
                onConfirm = { selectedDate ->
                    onDaysBeforeChange(
                        DateUtils.daysBetween(selectedDate, DateUtils.startOfDay(endDate))
                            .coerceAtLeast(0L)
                            .toInt()
                    )
                    showDatePicker = false
                }
            )
        }

    }
}