package com.substrack.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.substrack.R

// Donation addresses (source of truth for this sheet).
private const val DONATION_BTC_ADDRESS = "bc1q32nshq5h9emly5xsxzaep2hdekpd3jhaanmqej"
private const val DONATION_LN_ADDRESS = "substrack@cake.cash"
private const val DONATION_LTC_ADDRESS = "ltc1q050h07p43t5rhsj8c8cj58tkh6687unxauyta2"
private const val DONATION_LTC_MWEB_ADDRESS =
    "ltcmweb1qqwekxeplfse64l36zfsx7l2vzr3j9ukm733e50t0dlw3awuw5lff7qhes730485u7fx9z8pz0aleus05x8at49rylal9t5ug7yh08d6yyu2afvql"
private const val DONATION_XMR_ADDRESS =
    "48Y7dMJsLrWdqZadZofoWhg3d8wUVkRxdDv8F3FpnvxRadtyPapRsUpf4KSuDQJcEaZX2MvhV1nSFApzu4EjJGEpMjaG5MY"

/**
 * Card shown in Settings above the About card: opens the donation
 * bottom sheet. Follows the same card styling as the other settings cards
 * (surfaceContainerHighest container, 0.dp elevation).
 */
@Composable
fun DonationCard(
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            ),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_donation_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_donation_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Bottom sheet listing donation options (Bitcoin, Lightning, Litecoin,
 * Litecoin MWEB, Monero) with copy-to-clipboard and QR codes where available.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DonationBottomSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_donation_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.settings_donation_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            DonationRow(
                icon = Icons.Default.CurrencyBitcoin,
                title = stringResource(R.string.settings_donation_btc_title),
                description = stringResource(R.string.settings_donation_btc_desc),
                address = DONATION_BTC_ADDRESS,
                qrRes = R.drawable.ic_donation_qr_btc
            )

            DonationRow(
                icon = Icons.Default.Bolt,
                title = stringResource(R.string.settings_donation_ln_title),
                description = stringResource(R.string.settings_donation_ln_desc),
                address = DONATION_LN_ADDRESS,
                qrRes = null
            )

            DonationRow(
                icon = Icons.Default.Stars,
                title = stringResource(R.string.settings_donation_ltc_title),
                description = stringResource(R.string.settings_donation_ltc_desc),
                address = DONATION_LTC_ADDRESS,
                qrRes = R.drawable.ic_donation_qr_ltc
            )

            DonationRow(
                icon = Icons.Default.Lock,
                title = stringResource(R.string.settings_donation_ltc_mweb_title),
                description = stringResource(R.string.settings_donation_ltc_mweb_desc),
                address = DONATION_LTC_MWEB_ADDRESS,
                qrRes = null
            )

            DonationRow(
                icon = Icons.Default.Shield,
                title = stringResource(R.string.settings_donation_xmr_title),
                description = stringResource(R.string.settings_donation_xmr_desc),
                address = DONATION_XMR_ADDRESS,
                qrRes = R.drawable.ic_donation_qr_xmr
            )
        }
    }
}

/**
 * Single donation option: icon + title/description, truncated monospace
 * address (tap to copy full address) and an optional QR code (white
 * background for scanner contrast).
 */
@Composable
private fun DonationRow(
    icon: ImageVector,
    title: String,
    description: String,
    address: String,
    qrRes: Int?
) {
    val context = LocalContext.current
    var showQr by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = shortAddress(address),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = androidx.compose.material3.ripple()
                        ) { copyAddress(context, address) }
                )
            }
            if (qrRes != null) {
                IconButton(onClick = { showQr = true }) {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = stringResource(R.string.settings_donation_qr_description),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(onClick = { copyAddress(context, address) }) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = stringResource(R.string.settings_donation_copy),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    if (showQr && qrRes != null) {
        QrDialog(address = address, qrRes = qrRes, onDismiss = { showQr = false })
    }
}

/**
 * Dialog showing the full QR code and address for a donation option,
 * opened on demand from the QR icon button in [DonationRow].
 */
@Composable
private fun QrDialog(
    address: String,
    qrRes: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_donation_qr_description)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painter = painterResource(qrRes),
                    contentDescription = stringResource(R.string.settings_donation_qr_description),
                    tint = Color.Unspecified,
                    modifier = Modifier
                        .size(280.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = address,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    copyAddress(context, address)
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.settings_donation_copy))
            }
        }
    )
}

/** Truncate an address to its first 12 and last 8 characters. */
private fun shortAddress(address: String): String {
    return if (address.length > 24) {
        address.take(12) + "…" + address.takeLast(8)
    } else {
        address
    }
}

/** Copy [address] to the clipboard and confirm with a toast. */
private fun copyAddress(context: Context, address: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("donation address", address))
    Toast.makeText(
        context,
        context.getString(R.string.settings_donation_copied),
        Toast.LENGTH_SHORT
    ).show()
}