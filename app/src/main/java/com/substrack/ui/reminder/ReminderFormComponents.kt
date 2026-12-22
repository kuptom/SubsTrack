package com.substrack.ui.reminder

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.substrack.R
import com.substrack.data.ContractDurationType
import com.substrack.data.ReminderIntervalUnit
import com.substrack.data.Subscription
import com.substrack.data.getPeriodicReminderTriggerDayMillis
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
 *  - [timeHour] — hour of day (0–23) the reminder is sent.
 */
data class ReminderFormState(
    val daysBefore: Int = 14,
    val intervalValue: Int? = null,
    val intervalUnit: ReminderIntervalUnit = ReminderIntervalUnit.MONTHS,
    val timeHour: Int = 12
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
        timeHour = timeHour.coerceIn(0, 23)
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
    val hour = state.timeHour.coerceIn(0, 23)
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

    // Hour-of-day at the trigger day (Calendar arithmetic — DST-safe).
    return Calendar.getInstance().apply {
        timeInMillis = day
        set(Calendar.HOUR_OF_DAY, hour)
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
 * "ČAS UPOZORNĚNÍ" row: current hour + tap-to-open hour picker (0–23).
 * Shared by the wizard card and the settings dialog.
 */
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun ReminderTimeRow(
    timeHour: Int,
    onTimeChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.reminder_time_header),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it }
        ) {
            OutlinedTextField(
                value = "%02d:00".format(timeHour.coerceIn(0, 23)),
                onValueChange = {},
                readOnly = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                (0..23).forEach { hour ->
                    DropdownMenuItem(
                        text = { Text("%02d:00".format(hour)) },
                        onClick = {
                            onTimeChange(hour)
                            expanded = false
                        }
                    )
                }
            }
        }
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
    val timeText = "%02d:00".format(state.timeHour.coerceIn(0, 23))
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
@Composable
fun ReminderFiniteLeadTimeSlider(
    startDate: Long,
    endDate: Long,
    daysBefore: Int,
    onDaysBeforeChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val model = computeReminderLeadTimeModel(startDate, endDate)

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

        Slider(
            value = sliderValue,
            onValueChange = { newValue ->
                sliderValue = newValue
                onDaysBeforeChange(leadTimeDaysBefore(totalDays, newValue.toLong()))
            },
            valueRange = 0f..totalDays.toFloat(),
            // totalDays + 1 discrete positions ⇒ totalDays - 1 steps.
            steps = (totalDays - 1L).toInt().coerceAtLeast(0)
        )

        // Computed reminder date label, formatted like ReminderLivePreviewRow.
        // Unambiguous scheme — the parenthetical always describes the END
        // date, never "now":
        //  - leadDays == 0  => "(contract end date)" — remind ON the expiry;
        //  - reminderDate == today => "(N days before expiry)" with "today";
        //  - otherwise => "(N days before expiry)" with the reminder date.
        // The old "in N days" phrasing was ambiguous ("za 3 dny" could read as
        // "in 3 days" even when the reminder date itself is today).
        val reminderDate = DateUtils.shiftDays(model.leftAnchor, sliderValue.toInt())
        val leadDays = DateUtils.daysBetween(reminderDate, DateUtils.startOfDay(endDate))
            .coerceAtLeast(0L).toInt()
        // Display formatting only; runtime locale changes are not a concern here.
        @Suppress("NonObservableLocale")
        val dateText = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(reminderDate))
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
        Text(
            text = labelText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}