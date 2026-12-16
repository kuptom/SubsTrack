package com.substrack.ui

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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
    modifier: Modifier = Modifier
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

    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
        )

        // Amount field — the currency symbol lives only in the trailing
        // selector, so the field itself just prompts for a number.
        OutlinedTextField(
            value = value,
            onValueChange = { raw -> onValueChange(sanitizeAmountInput(raw)) },
            placeholder = {
                Text(
                    text = "0.00",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
            },
            trailingIcon = {
                val changeCurrencyDesc = stringResource(R.string.money_change_currency, currentCurrency.symbol, currentCurrency.code)
                // Box anchors the DropdownMenu to the trailing icon button,
                // so the menu opens near the right side of the field.
                Box {
                    IconButton(
                        onClick = { menuExpanded = !menuExpanded },
                        modifier = Modifier.semantics {
                            contentDescription = changeCurrencyDesc
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${currentCurrency.flag} ${currentCurrency.symbol}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        Currency.entries.forEach { curr ->
                            val isSelected = curr.code == currency
                            DropdownMenuItem(
                                onClick = {
                                    onCurrencyChange(curr.code)
                                    menuExpanded = false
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
                                            text = "${curr.flag} ${curr.symbol}  ${curr.code}",
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal
            ),
            isError = isError,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium
        )

        // Live preview (only when the value parses to a number > 0)
        val parsedAmount = value.toDoubleOrNull()
        if (parsedAmount != null && parsedAmount > 0.0) {
            Text(
                text = Money(parsedAmount, currentCurrency).format(),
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
 * - commas become dots
 * - only digits and '.' are kept
 * - a single decimal separator is enforced (everything after the 2nd '.' is dropped)
 * - at most 2 decimal places
 */
private fun sanitizeAmountInput(input: String): String {
    val cleaned = input.replace(',', '.').filter { it.isDigit() || it == '.' }
    val firstDot = cleaned.indexOf('.')
    if (firstDot == -1) return cleaned
    val intPart = cleaned.substring(0, firstDot)
    val fracPart = cleaned.substring(firstDot + 1).replace(".", "").take(2)
    return if (intPart.isEmpty() && fracPart.isEmpty()) "" else "$intPart.$fracPart"
}