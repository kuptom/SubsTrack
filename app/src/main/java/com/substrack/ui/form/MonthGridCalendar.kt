package com.substrack.ui.form

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.substrack.R
import com.substrack.util.DateUtils
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Month
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Compact month-grid calendar replacing the Material 3 DatePicker in the app's
 * date dialogs ([SimpleDatePickerDialog] and ProlongPeriodDialog). Shared by
 * both so a standalone Dialog wrapper and an embedded AlertDialog slot can use
 * the exact same component.
 *
 * Design decisions:
 * - All timestamps are LOCAL start-of-day millis (see [DateUtils]); no UTC
 *   conversions — the old M3 DatePicker required them and they were a source
 *   of off-by-one-day bugs.
 * - Month/day arithmetic uses Calendar.add (DST-safe), never raw millis math.
 * - The week row is always Monday..Sunday (fixed app convention, independent of
 *   locale); header labels are locale-aware short names via java.time
 *   (core library desugaring is enabled, so java.time works down to minSdk 21).
 * - Weekends (Sat/Sun) get a soft surfaceVariant tint + muted text color so they
 *   are distinguishable without any extra strings or custom colors.
 * - [allowedRange] disables out-of-range days up front (grey, not clickable);
 *   callers keep their own confirm-time range check only as a defensive net.
 * - Tapping the month/year title switches the day grid to a 3x4 month-picker
 *   grid (year navigation via the arrows); tapping a month jumps straight to
 *   that month's day grid and selects a sensible day. No extra dialog — the
 *   switch happens inside this component.
 * - No scrolling inside the component; the month grid (4x56dp rows) and the
 *   day grid (up to 6 aspect-ratio rows) differ slightly in height, which is
 *   fine — the dialog wraps its content.
 */
@Composable
fun MonthGridCalendar(
    selectedDate: Long,
    onDateSelected: (Long) -> Unit,
    /** Inclusive bounds (local start-of-day millis); days outside are disabled. */
    allowedRange: LongRange? = null,
    modifier: Modifier = Modifier
) {
    // Display formatting only; runtime locale changes are not a concern here.
    @Suppress("NonObservableLocale")
    val locale = Locale.getDefault()
    // Deliberately NOT remembered: if the dialog stays open across midnight, a
    // remembered value would go stale. Recomputing per recomposition is cheap.
    val today = DateUtils.startOfDay(System.currentTimeMillis())
    // Long.MAX_VALUE is the app-wide "indefinite" sentinel — never hand it to Calendar.
    val anchor = if (selectedDate == Long.MAX_VALUE) today else selectedDate
    // Selected day as start-of-day millis, safe for range comparisons.
    val selectedDay = DateUtils.startOfDay(anchor)

    // Month shown in the day grid. Re-derived when selectedDate changes
    // externally (e.g. a new initialDate); day-grid taps never change it
    // (the tapped day always belongs to the shown month), and month-picker
    // taps set it explicitly to the tapped month's start.
    var visibleMonth by rememberSaveable(selectedDate) { mutableStateOf(startOfMonth(anchor)) }
    // Month-picker mode: tapping the title swaps the day grid for a 3x4 grid of
    // months of the shown year. rememberSaveable so a configuration change does
    // not silently drop the user back into the day grid.
    var showMonthPicker by rememberSaveable { mutableStateOf(false) }

    val monthTitle = remember(visibleMonth, locale) {
        SimpleDateFormat("MMMM yyyy", locale).format(Date(visibleMonth))
    }
    val yearTitle = remember(visibleMonth, locale) {
        SimpleDateFormat("yyyy", locale).format(Date(visibleMonth))
    }
    // Autosizing title: starts at titleMedium size and shrinks 1sp per
    // recomposition until the localized "MMMM yyyy" fits on one line
    // (hasVisualOverflow is true exactly when an ellipsis would be drawn).
    // 13sp is the floor. Plain remember — the title resets with the grid.
    var monthTitleFontSize by remember { mutableStateOf(18.sp) }
    val dayA11yFormat = remember(locale) { SimpleDateFormat("EEEE d. MMMM", locale) }
    val monthA11yFormat = remember(locale) { SimpleDateFormat("MMMM yyyy", locale) }
    val selectedA11yLabel = stringResource(R.string.accessibility_selected)
    // Hoisted out of the semantics lambda (not a composable context).
    val titleToggleLabel = stringResource(
        if (showMonthPicker) R.string.calendar_show_days else R.string.calendar_show_months
    )
    // Title actually rendered in the header (month grid vs. year in picker mode).
    val displayedTitle = if (showMonthPicker) yearTitle else monthTitle

    // Monday-first localized short weekday names (DayOfWeek.MONDAY.value == 1,
    // so the 1..7 range already iterates Monday..Sunday).
    val weekdayLabels = remember(locale) {
        (DayOfWeek.MONDAY.value..DayOfWeek.SUNDAY.value).map {
            DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale)
        }
    }
    // Short month names for the month-picker grid (Jan..Dec). TextStyle.SHORT
    // yields unambiguous 3-4 letter names in all app locales; maxLines/ellipsis
    // plus the 48dp cells keep any longer locale name readable.
    val monthLabels = remember(locale) {
        (1..12).map { Month.of(it).getDisplayName(TextStyle.SHORT, locale) }
    }

    val calendar = Calendar.getInstance().apply { timeInMillis = visibleMonth }
    val daysInMonth = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
    // Calendar.DAY_OF_WEEK: SUNDAY=1..SATURDAY=7. Monday-first column of the 1st:
    // MONDAY(2)->0 ... SATURDAY(7)->5, SUNDAY(1)->6.
    val leadingBlanks = (calendar.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
    // Rows cover exactly the days of the month plus the blanks needed to keep
    // columns aligned — no fixed six-row padding.
    val rowCount = (leadingBlanks + daysInMonth + 6) / 7

    Column(modifier = modifier) {
        // ── Header: month/year navigation ───────────────────────────────
        // No "Today" button: in the Začíná/Končí dialogs today is already the
        // initial selection, and in ProlongPeriodDialog a jump would move the
        // user away from the suggested month. Today is still shown as a
        // primary outline on the day cell; navigation is arrows-only.
        // In month-picker mode the arrows shift the YEAR and the title shows
        // the year; tapping the title toggles back to the day grid.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                onClick = {
                    visibleMonth = if (showMonthPicker) {
                        shiftYears(visibleMonth, -1)
                    } else {
                        shiftMonths(visibleMonth, -1)
                    }
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(
                        if (showMonthPicker) R.string.calendar_prev_year
                        else R.string.calendar_prev_month
                    )
                )
            }
            Text(
                text = displayedTitle,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = monthTitleFontSize),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (result.hasVisualOverflow && monthTitleFontSize > 13.sp) {
                        monthTitleFontSize = (monthTitleFontSize.value - 1).sp
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    // Clickable title: toggles between the day grid and the
                    // month-picker grid. No visible frame/icon — the semantics
                    // contentDescription is the only hint. It must include the
                    // displayed month/year text, otherwise TalkBack would
                    // replace it with just the toggle hint.
                    .clickable { showMonthPicker = !showMonthPicker }
                    .semantics {
                        contentDescription = "$displayedTitle, $titleToggleLabel"
                    }
            )
            IconButton(
                onClick = {
                    visibleMonth = if (showMonthPicker) {
                        shiftYears(visibleMonth, 1)
                    } else {
                        shiftMonths(visibleMonth, 1)
                    }
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(
                        if (showMonthPicker) R.string.calendar_next_year
                        else R.string.calendar_next_month
                    )
                )
            }
        }

        if (showMonthPicker) {
            // ── Month grid: 3 columns x 4 rows (Jan..Dec of the shown year) ─
            // The grid ALWAYS covers January..December of visibleMonth's year,
            // regardless of which month of that year is currently shown — so
            // the cells match the year shown in the header title. shiftMonths
            // is anchored at the 1st (Calendar.add — DST-safe).
            val januaryStart = shiftMonths(visibleMonth, 1 - (calendar.get(Calendar.MONTH) + 1))
            repeat(4) { row ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    repeat(3) { column ->
                        val monthIndex = row * 3 + column
                        val monthStart = shiftMonths(januaryStart, monthIndex)
                        val monthEnd = lastMillisOfMonth(monthStart)
                        // A month is disabled ONLY when it lies entirely outside
                        // allowedRange; partially overlapping months stay clickable.
                        val inRange = allowedRange == null ||
                            (monthEnd >= allowedRange.first && monthStart <= allowedRange.last)
                        val isSelected = selectedDay in monthStart..monthEnd
                        val isToday = today in monthStart..monthEnd

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                // Guarantee the 48dp touch target on small screens.
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .alpha(if (inRange) 1f else 0.38f)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else Color.Transparent
                                )
                                .then(
                                    if (isToday && !isSelected) {
                                        // Today outline; the selected state replaces
                                        // it with the filled primary circle.
                                        Modifier.border(
                                            width = 1.5.dp,
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = CircleShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(enabled = inRange) {
                                    visibleMonth = monthStart
                                    showMonthPicker = false
                                    // Day to select: keep the original selection if
                                    // it belongs to this month; otherwise today when
                                    // today lies in THIS month and is allowed;
                                    // otherwise the last day of the month that still
                                    // lies inside allowedRange (the month is
                                    // clickable, so such a day always exists).
                                    val day = when {
                                        selectedDay in monthStart..monthEnd -> selectedDay
                                        today in monthStart..monthEnd &&
                                            allowedRange != null && today in allowedRange -> today
                                        allowedRange != null -> minOf(monthEnd, allowedRange.last)
                                        else -> today
                                    }
                                    onDateSelected(day)
                                }
                                .semantics {
                                    contentDescription = monthA11yFormat.format(Date(monthStart))
                                    if (isSelected) stateDescription = selectedA11yLabel
                                    // So TalkBack does not announce disabled months
                                    // as interactive.
                                    if (!inRange) disabled()
                                }
                        ) {
                            Text(
                                text = monthLabels[monthIndex],
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                                color = when {
                                    isSelected -> MaterialTheme.colorScheme.onPrimary
                                    isToday -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else {
            // ── Weekday header (Mon..Sun, localized) ─────────────────────
            Row(modifier = Modifier.fillMaxWidth()) {
                weekdayLabels.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))

            // ── Day grid ─────────────────────────────────────────────────
            repeat(rowCount) { row ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    repeat(7) { column ->
                        val dayOfMonth = row * 7 + column - leadingBlanks + 1
                        if (dayOfMonth !in 1..daysInMonth) {
                            // Leading blanks before the 1st / trailing blanks after
                            // the last day — keeps the weekday columns aligned.
                            Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                            return@repeat
                        }
                        val dayMillis = dayMillisOfMonth(visibleMonth, dayOfMonth)
                        val isSelected = dayMillis == selectedDay
                        val isToday = dayMillis == today
                        val dayInRange = allowedRange == null || dayMillis in allowedRange
                        // Monday-first columns 5 and 6 are Saturday and Sunday.
                        val isWeekend = column >= 5

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                // Guarantee the 48dp touch target on small screens
                                // where the aspect-ratio cell would otherwise shrink
                                // below the Material minimum.
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isSelected -> MaterialTheme.colorScheme.primary
                                        isWeekend -> MaterialTheme.colorScheme.surfaceVariant
                                        else -> Color.Transparent
                                    }
                                )
                                .then(
                                    if (isToday && !isSelected) {
                                        // Today outline; the selected state replaces it
                                        // with the filled primary circle.
                                        Modifier.border(
                                            width = 1.5.dp,
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = CircleShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(enabled = dayInRange) { onDateSelected(dayMillis) }
                                .semantics {
                                    contentDescription = dayA11yFormat.format(Date(dayMillis))
                                    if (isSelected) stateDescription = selectedA11yLabel
                                    // So TalkBack does not announce disabled days as
                                    // interactive.
                                    if (!dayInRange) disabled()
                                }
                        ) {
                            Text(
                                text = dayOfMonth.toString(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                                color = when {
                                    isSelected -> MaterialTheme.colorScheme.onPrimary
                                    !dayInRange -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                    isToday -> MaterialTheme.colorScheme.primary
                                    isWeekend -> MaterialTheme.colorScheme.onSurfaceVariant
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Local start-of-day millis of the first instant of the month containing [millis]. */
private fun startOfMonth(millis: Long): Long {
    return Calendar.getInstance().apply {
        timeInMillis = DateUtils.startOfDay(millis)
        set(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis
}

/** Month-shift anchored at the 1st of the month (Calendar.add — DST-safe). */
private fun shiftMonths(monthStart: Long, months: Int): Long {
    return Calendar.getInstance().apply {
        timeInMillis = startOfMonth(monthStart)
        add(Calendar.MONTH, months)
    }.timeInMillis
}

/** Year-shift anchored at the 1st of the month (Calendar.add — DST-safe). */
private fun shiftYears(monthStart: Long, years: Int): Long {
    return Calendar.getInstance().apply {
        timeInMillis = startOfMonth(monthStart)
        add(Calendar.YEAR, years)
    }.timeInMillis
}

/** Start-of-day millis of the last day of the month starting at [monthStart]. */
private fun lastMillisOfMonth(monthStart: Long): Long {
    val calendar = Calendar.getInstance().apply { timeInMillis = monthStart }
    return dayMillisOfMonth(monthStart, calendar.getActualMaximum(Calendar.DAY_OF_MONTH))
}

/** Start-of-day millis of [dayOfMonth] within the month starting at [monthStart]. */
private fun dayMillisOfMonth(monthStart: Long, dayOfMonth: Int): Long {
    return Calendar.getInstance().apply {
        timeInMillis = monthStart
        add(Calendar.DAY_OF_MONTH, dayOfMonth - 1)
    }.timeInMillis
}