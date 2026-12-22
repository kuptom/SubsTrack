package com.substrack.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.substrack.R
import com.substrack.data.Currency
import com.substrack.data.ExchangeRateCalculator
import com.substrack.data.ExchangeRatePreference
import com.substrack.data.Money

@Composable
fun MoneyInput(
    value: String,
    onValueChange: (String) -> Unit,
    currency: String,
    onCurrencyChange: (String) -> Unit,
    label: String = stringResource(R.string.subscription_payment_amount),
    isError: Boolean = false,
    modifier: Modifier = Modifier,
    /**
     * Optional trailing element rendered after the currency selector inside
     * the field's trailingIcon slot, separated by a thin vertical divider
     * (e.g. a payment-frequency dropdown). Default null keeps existing callers
     * unaffected.
     */
    frequencySuffix: (@Composable () -> Unit)? = null,
    /**
     * Optional adverb appended to the live preview line (e.g. "měsíčně"),
     * producing "{money formatted} {frequencySuffix}". Resolved by the caller.
     */
    frequencySuffixLabel: String = ""
) {
    val currentCurrency = Currency.fromCode(currency)
    var menuExpanded by remember { mutableStateOf(false) }

    // Base currency + rates are the source of truth for the "≈" preview row.
    val context = LocalContext.current
    val baseCurrency by ExchangeRatePreference.getBaseCurrencyFlow(context).collectAsState(
        initial = ExchangeRatePreference.getBaseCurrency(context)
    )
    val ratesToCzk by ExchangeRatePreference.getRatesFlow(context).collectAsState(
        initial = ExchangeRatePreference.getRatesToCzk(context)
    )

    // Display formatting only; runtime locale changes are not a concern here.
    @Suppress("NonObservableLocale")
    val localeDecimalSeparator =
        java.text.DecimalFormatSymbols(java.util.Locale.getDefault()).decimalSeparator.toString()

    val changeCurrencyDesc = stringResource(R.string.money_change_currency, currentCurrency.code)

    Column(modifier = modifier) {
        // Simple label row — the currency selector lives inside the field's
        // trailingIcon slot (see below), so the label stays amount-only.
        // Skipped entirely when blank (e.g. inside the "Platba" card, where
        // the card title acts as the label).
        if (label.isNotBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
            )
        }

        // Amount field — value is stored canonically with '.' as the decimal
        // separator, but displayed with the locale separator (e.g. "20,00" in
        // the Czech locale) so it stays consistent with the preview below.
        // The currency selector (flag + code + arrow) is a trailing element
        // INSIDE the field, right-aligned and vertically centered; clicking it
        // opens the currency menu only (it does not affect amount typing).
        OutlinedTextField(
            value = formatAmountForDisplay(value, localeDecimalSeparator),
            onValueChange = { raw -> onValueChange(sanitizeAmountInput(raw)) },
            placeholder = {
                Text(
                    text = "0${localeDecimalSeparator}00",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal
            ),
            isError = isError,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium,
            trailingIcon = {
                // Row lays the currency selector, divider and optional
                // frequency suffix out horizontally — WITHOUT this Row the
                // trailingIcon slot's children would stack on top of each
                // other (the slot behaves like a Box).
                Row(verticalAlignment = Alignment.CenterVertically) {
                // Box anchors the DropdownMenu to the trailing suffix.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .semantics { contentDescription = changeCurrencyDesc }
                            .clickable { menuExpanded = !menuExpanded }
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "${currentCurrency.flag} ${currentCurrency.code}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        val selectedDesc = stringResource(R.string.accessibility_selected)
                        Currency.entries.forEach { curr ->
                            val isSelected = curr.code == currency
                            DropdownMenuItem(
                                onClick = {
                                    onCurrencyChange(curr.code)
                                    menuExpanded = false
                                },
                                modifier = if (isSelected) {
                                    Modifier.semantics { stateDescription = selectedDesc }
                                } else {
                                    Modifier
                                },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        } else {
                                            Spacer(modifier = Modifier.width(26.dp))
                                        }
                                        Text(
                                            text = "${curr.flag} ${curr.code}",
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
                // Thin vertical divider + optional trailing slot (e.g. a
                // payment-frequency dropdown) rendered after the currency
                // selector inside the same field. Default null → unchanged.
                if (frequencySuffix != null) {
                    VerticalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
                    )
                    frequencySuffix()
                }
                } // end Row (currency + divider + frequency suffix)
            }
        )

        // Live preview (only when the value parses to a number > 0)
        val parsedAmount = value.toDoubleOrNull()
        if (parsedAmount != null && parsedAmount > 0.0) {
            val previewMoney = Money(parsedAmount, currentCurrency).format()
            Text(
                text = if (frequencySuffixLabel.isNotBlank()) "$previewMoney $frequencySuffixLabel" else previewMoney,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            if (currentCurrency != baseCurrency) {
                val converted = ExchangeRateCalculator.convert(parsedAmount, currentCurrency, baseCurrency, ratesToCzk)
                Text(
                    text = "≈ " + Money(converted, baseCurrency).format(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        if (isError) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.error_enter_valid_cost),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/**
 * Sanitize raw input into a canonical amount string:
 * - the locale decimal separator and commas become dots
 * - only digits and '.' are kept
 * - a single decimal separator is enforced (everything after the 2nd '.' is dropped)
 * - at most 2 decimal places
 *
 * The returned string is the single canonical representation stored by the
 * form (always dot-based); display formatting is handled by
 * [formatAmountForDisplay].
 */
private fun sanitizeAmountInput(input: String): String {
    val localeSeparator =
        java.text.DecimalFormatSymbols(java.util.Locale.getDefault()).decimalSeparator.toString()
    val cleaned = input.replace(localeSeparator, ".").replace(',', '.').filter { it.isDigit() || it == '.' }
    val firstDot = cleaned.indexOf('.')
    if (firstDot == -1) return cleaned
    val intPart = cleaned.substring(0, firstDot)
    val fracPart = cleaned.substring(firstDot + 1).replace(".", "").take(2)
    return if (intPart.isEmpty() && fracPart.isEmpty()) "" else "$intPart.$fracPart"
}

/**
 * Formats a canonical dot-based amount string for display in the TextField,
 * substituting the default locale's decimal separator (e.g. "20.00" -> "20,00"
 * in the Czech locale). Partial inputs such as "20." stay editable and are
 * rendered with the locale separator ("20,"). No digit grouping is applied so
 * editing remains smooth while typing.
 */
private fun formatAmountForDisplay(canonical: String, localeSeparator: String): String {
    if (canonical.isEmpty()) return ""
    val dot = canonical.lastIndexOf('.')
    return if (dot == -1) canonical else "${canonical.substring(0, dot)}$localeSeparator${canonical.substring(dot + 1)}"
}