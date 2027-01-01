package com.kruz.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.CreatorSubPlanModel
import com.kruz.app.model.VirtualAccountModel
import com.kruz.app.ui.theme.LocalKruzPalette
import com.kruz.app.util.KruzReceiptData
import com.kruz.app.util.formatReceiptDate
import com.kruz.app.util.formatReceiptNgn
import com.kruz.app.util.receiptStatusLabel
import com.kruz.app.util.receiptTypeLabel
import com.kruz.app.util.saveReceiptPdf
import com.kruz.app.util.saveReceiptPng
import com.kruz.app.util.shareReceipt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun fmtNgn(kobo: Long): String = "₦${String.format("%,.2f", kobo / 100.0)}"
private fun fmtNgnShort(kobo: Long): String = if (kobo % 100L == 0L) "₦${String.format("%,d", kobo / 100L)}" else fmtNgn(kobo)

@Composable
private fun MonSheetField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    numeric: Boolean = false,
    isPin: Boolean = false,
) {
    val p = LocalKruzPalette.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        visualTransformation = if (isPin) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric || isPin) KeyboardType.Number else KeyboardType.Text),
        textStyle = TextStyle(
            color = p.inkPrimary,
            fontSize = if (isPin) 17.sp else 14.5.sp,
            fontWeight = if (numeric || isPin) FontWeight.Bold else FontWeight.Normal,
            letterSpacing = if (isPin) 6.sp else 0.sp,
            textAlign = if (isPin) TextAlign.Center else TextAlign.Start,
        ),
        cursorBrush = SolidColor(p.brand),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.bgCard)
            .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        decorationBox = { inner ->
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    color = p.inkMuted,
                    fontSize = 13.5.sp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = if (isPin) TextAlign.Center else TextAlign.Start,
                )
            }
            inner()
        },
    )
}

@Composable
fun SetWalletPinSheet(
    hasPin: Boolean,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var currentPin by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(KruzIcons.LockSimpleFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                    Text(if (hasPin) "Change Wallet PIN" else "Set 4-Digit Wallet PIN", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                }
                Box(Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }
            Text("Protects instant P2P transfers, creator tips, and subscriptions from your Cash Wallet.", color = p.inkSecondary, fontSize = 12.5.sp)
            if (hasPin) MonSheetField(currentPin, { currentPin = it.filter(Char::isDigit).take(4) }, "Current 4-digit PIN", isPin = true)
            MonSheetField(pin, { pin = it.filter(Char::isDigit).take(4) }, "New 4-digit PIN", isPin = true)
            MonSheetField(confirmPin, { confirmPin = it.filter(Char::isDigit).take(4) }, "Confirm 4-digit PIN", isPin = true)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(p.btnSolidBg)
                    .clickable(enabled = !busy && pin.length == 4) {
                        if (pin != confirmPin) { onToast("PINs do not match"); return@clickable }
                        if (hasPin && currentPin.length != 4) { onToast("Enter your current PIN"); return@clickable }
                        busy = true
                        scope.launch {
                            KruzSupabaseClient.setWalletPin(pin, if (hasPin) currentPin else null)
                                .onSuccess { onToast(if (hasPin) "Wallet PIN updated" else "Wallet PIN set!"); onSuccess(); onDismiss() }
                                .onFailure { onToast(it.message ?: "Could not save PIN") }
                            busy = false
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (busy) "Saving..." else "Save Wallet PIN", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private data class ActiveDepositCharge(
    val reference: String,
    val channel: String,
    val amountKobo: Long,
    val bankName: String,
    val accountNumber: String,
    val accountName: String,
    val expiresAtIso: String,
    val ussdCode: String,
    val displayText: String,
)

private val USSD_BANKS = listOf(
    "737" to "GTBank *737#",
    "919" to "UBA *919#",
    "966" to "Zenith *966#",
    "822" to "Sterling *822#",
)

private fun parseIsoExpiryMs(iso: String): Long? {
    if (iso.isBlank()) return null
    return runCatching { java.time.Instant.parse(iso).toEpochMilli() }.getOrNull()
}

private fun formatCountdown(remainingSec: Long): String {
    val safe = remainingSec.coerceAtLeast(0L)
    val mins = safe / 60L
    val secs = safe % 60L
    return String.format("%02d:%02d", mins, secs)
}

@Composable
fun DepositCashSheet(
    virtualAccount: VirtualAccountModel?,
    onVirtualAccountCreated: () -> Unit,
    onViewReceipt: ((KruzReceiptData) -> Unit)? = null,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val openBrowser = LocalOpenInAppBrowser.current
    val clipboard = LocalClipboardManager.current
    var mode by remember { mutableStateOf(if (virtualAccount != null) "account" else "transfer") }
    var amountNgn by remember { mutableStateOf("5000") }
    var ussdType by remember { mutableStateOf("737") }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var infoMsg by remember { mutableStateOf("") }
    var activeCharge by remember { mutableStateOf<ActiveDepositCharge?>(null) }
    var confirmed by remember { mutableStateOf(false) }
    var remainingSec by remember { mutableLongStateOf(0L) }

    // Live countdown & gentle auto-verification polling while transfer/USSD instructions are shown
    LaunchedEffect(activeCharge?.reference, confirmed) {
        val ch = activeCharge ?: return@LaunchedEffect
        if (confirmed) return@LaunchedEffect
        val expMs = parseIsoExpiryMs(ch.expiresAtIso) ?: (System.currentTimeMillis() + 30L * 60L * 1000L)
        var ticks = 0
        while (!confirmed) {
            remainingSec = ((expMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
            if (ticks > 0 && ticks % 5 == 0) {
                KruzSupabaseClient.verifyPaystackPayment(ch.reference).onSuccess { res ->
                    if (res.optBoolean("ok", false) && res.optString("status") == "success") {
                        confirmed = true
                        onToast("Deposit confirmed! ${fmtNgnShort(ch.amountKobo)} credited.")
                        onVirtualAccountCreated()
                    }
                }
            }
            ticks += 1
            delay(1000L)
        }
    }

    KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(KruzIcons.Bank, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                    Text("Add Money (NGN)", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                }
                Box(Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }

            if (confirmed && activeCharge != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x1F10B981)).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(KruzIcons.CheckCircleFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(40.dp))
                    Text("Deposit Confirmed", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${fmtNgnShort(activeCharge!!.amountKobo)} has been added to your Cash Wallet.", color = p.inkSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                }
                if (onViewReceipt != null) {
                    val ch = activeCharge!!
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(p.brand)
                            .clickable {
                                onViewReceipt(
                                    KruzReceiptData(
                                        id = ch.reference,
                                        reference = ch.reference,
                                        entryType = "wallet_deposit",
                                        status = "available",
                                        amountKobo = ch.amountKobo,
                                        title = "Wallet Deposit (${if (ch.channel == "ussd") "USSD" else "Bank Transfer"})",
                                        subtitle = ch.bankName.ifBlank { "Paystack Direct Charge" },
                                        createdAtIso = runCatching { java.time.Instant.now().toString() }.getOrDefault(""),
                                        channelLabel = if (ch.channel == "ussd") "USSD" else "Bank Transfer",
                                    ),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("View Receipt", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(p.btnSolidBg).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Done", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            } else if (activeCharge != null) {
                val ch = activeCharge!!
                if (ch.channel == "ussd") {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.bgSubtle).padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("DIAL THIS USSD CODE", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            Text(fmtNgnShort(ch.amountKobo), color = p.brand, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(ch.ussdCode.ifBlank { ch.displayText }, color = p.inkPrimary, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                        if (ch.displayText.isNotBlank()) {
                            Text(ch.displayText, color = p.inkSecondary, fontSize = 12.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                Modifier.weight(1f).height(38.dp).clip(CircleShape).background(p.bgCard).clickable {
                                    clipboard.setText(AnnotatedString(ch.ussdCode.ifBlank { ch.displayText }))
                                    onToast("USSD code copied")
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Copy Code", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                            if (ch.ussdCode.isNotBlank()) {
                                Box(
                                    Modifier.weight(1f).height(38.dp).clip(CircleShape).background(p.brand).clickable {
                                        runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(ch.ussdCode)}"))) }
                                            .onFailure { onToast("Dial ${ch.ussdCode} manually") }
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Dial Now", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.bgSubtle).padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("TRANSFER EXACT AMOUNT", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            Text("Expires ${formatCountdown(remainingSec)}", color = p.brand, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(fmtNgnShort(ch.amountKobo), color = p.inkPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        Text(ch.bankName.ifBlank { "Bank Transfer" }, color = p.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(ch.accountNumber, color = p.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                "Copy",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(CircleShape).background(p.brand).clickable {
                                    clipboard.setText(AnnotatedString(ch.accountNumber))
                                    onToast("Account number copied")
                                }.padding(horizontal = 13.dp, vertical = 6.dp),
                            )
                        }
                        if (ch.accountName.isNotBlank()) {
                            Text("Account name: ${ch.accountName}", color = p.inkSecondary, fontSize = 12.sp)
                        }
                        Text("Waiting for bank confirmation…", color = p.inkMuted, fontSize = 11.5.sp)
                    }
                }

                Box(
                    Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(p.btnSolidBg).clickable(enabled = !checking) {
                        checking = true
                        scope.launch {
                            KruzSupabaseClient.verifyPaystackPayment(ch.reference).onSuccess { res ->
                                if (res.optBoolean("ok", false) && res.optString("status") == "success") {
                                    confirmed = true
                                    onToast("Deposit confirmed! ${fmtNgnShort(ch.amountKobo)} credited.")
                                    onVirtualAccountCreated()
                                } else {
                                    onToast("Not received yet — we'll keep checking automatically.")
                                }
                            }.onFailure { onToast(it.message ?: "Verification pending — try again in a few seconds.") }
                            checking = false
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (checking) "Checking..." else "I've Sent the Money", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Change amount or method",
                    color = p.inkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable { activeCharge = null }.padding(vertical = 2.dp),
                )
            } else {
                Row(Modifier.fillMaxWidth().clip(CircleShape).background(p.bgSubtle).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("transfer" to "Transfer", "ussd" to "USSD", "account" to "Account").forEach { (id, lbl) ->
                        val active = mode == id
                        Box(Modifier.weight(1f).height(34.dp).clip(CircleShape).background(if (active) p.btnSolidBg else Color.Transparent).clickable { mode = id }, contentAlignment = Alignment.Center) {
                            Text(lbl, color = if (active) p.btnSolidInk else p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (infoMsg.isNotBlank()) {
                    Text(infoMsg, color = p.inkPrimary, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.brand.copy(alpha = 0.14f)).padding(10.dp))
                }
                if (mode == "transfer" || mode == "ussd") {
                    Text(
                        if (mode == "transfer") "Get a one-time transfer account right inside Kruz. Credits immediately."
                        else "Choose your bank to get a dial code right inside Kruz.",
                        color = p.inkSecondary,
                        fontSize = 12.5.sp,
                    )
                    if (mode == "ussd") {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            USSD_BANKS.forEach { (code, lbl) ->
                                val active = ussdType == code
                                Text(
                                    lbl,
                                    color = if (active) Color.White else p.inkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(if (active) p.brand else p.bgSubtle).clickable { ussdType = code }.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1000, 2500, 5000, 10000, 25000).forEach { amt ->
                            val active = amountNgn == amt.toString()
                            Text(
                                "₦${String.format("%,d", amt)}",
                                color = if (active) p.brand else p.inkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(CircleShape).background(if (active) p.brand.copy(alpha = 0.14f) else p.bgSubtle).clickable { amountNgn = amt.toString() }.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    MonSheetField(amountNgn, { amountNgn = it.filter(Char::isDigit) }, "Amount in ₦ (min ₦200)", numeric = true)
                    Box(
                        Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(p.btnSolidBg).clickable(enabled = !busy) {
                            val kobo = (amountNgn.toLongOrNull() ?: 0L) * 100L
                            if (kobo < 20_000L || kobo > 100_000_000L) { onToast("Deposit must be between ₦200 and ₦1,000,000"); return@clickable }
                            busy = true
                            scope.launch {
                                val chType = if (mode == "ussd") "ussd" else "bank_transfer"
                                KruzSupabaseClient.chargeWalletDeposit(kobo, chType, if (mode == "ussd") ussdType else null).onSuccess { res ->
                                    val acct = res.optString("account_number")
                                    val ussd = res.optString("ussd_code")
                                    if (acct.isNotBlank() || ussd.isNotBlank()) {
                                        activeCharge = ActiveDepositCharge(
                                            reference = res.optString("reference"),
                                            channel = res.optString("channel", chType),
                                            amountKobo = res.optLong("amount_kobo", kobo),
                                            bankName = res.optString("bank_name"),
                                            accountNumber = acct,
                                            accountName = res.optString("account_name"),
                                            expiresAtIso = res.optString("expires_at"),
                                            ussdCode = ussd,
                                            displayText = res.optString("display_text"),
                                        )
                                    } else {
                                        onToast(res.optString("display_text").ifBlank { "Payment channel unavailable right now." })
                                    }
                                }.onFailure { onToast(it.message ?: "Could not generate payment details") }
                                busy = false
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (busy) "Generating..." else if (mode == "ussd") "Get USSD Code · ₦${String.format("%,d", amountNgn.toLongOrNull() ?: 0L)}" else "Get Transfer Account · ₦${String.format("%,d", amountNgn.toLongOrNull() ?: 0L)}",
                            color = p.btnSolidInk,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (mode == "transfer") {
                        Text(
                            "Instant automatic confirmation from any Nigerian bank app.",
                            color = p.inkMuted,
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        )
                    }
                } else if (virtualAccount != null) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.bgSubtle).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("PERMANENT TRANSFER ACCOUNT", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        Text(virtualAccount.bankName, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(virtualAccount.accountNumber, color = p.inkPrimary, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                            Text("Copy", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(p.brand).clickable { clipboard.setText(AnnotatedString(virtualAccount.accountNumber)); onToast("Account number copied") }.padding(horizontal = 12.dp, vertical = 6.dp))
                        }
                        Text("Account name: ${virtualAccount.accountName}", color = p.inkSecondary, fontSize = 12.sp)
                        Text("Transfers from any Nigerian bank auto-credit your wallet.", color = p.emerald, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Text("Generate your permanent Paystack-Titan / Wema Bank account number for one-tap transfers anytime.", color = p.inkSecondary, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { MonSheetField(firstName, { firstName = it }, "First name") }
                        Box(Modifier.weight(1f)) { MonSheetField(lastName, { lastName = it }, "Last name") }
                    }
                    MonSheetField(phone, { phone = it }, "Phone (e.g. 08012345678)", numeric = true)
                    Box(
                        Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(p.btnSolidBg).clickable(enabled = !busy) {
                            if (firstName.isBlank() || lastName.isBlank() || phone.isBlank()) { onToast("Fill in name and phone"); return@clickable }
                            busy = true
                            scope.launch {
                                KruzSupabaseClient.requestVirtualAccount(firstName.trim(), lastName.trim(), phone.trim()).onSuccess { res ->
                                    if (res.optBoolean("available", false)) { onToast("Permanent account activated!"); onVirtualAccountCreated() }
                                    else { infoMsg = res.optString("message").ifBlank { "Use Bank Transfer right now!" }; mode = "transfer" }
                                }.onFailure { onToast(it.message ?: "Could not request account") }
                                busy = false
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (busy) "Creating..." else "Activate Permanent Account", color = p.btnSolidInk, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun SendMoneySheet(
    initialHandle: String = "",
    conversationId: String? = null,
    availableKobo: Long,
    hasPin: Boolean,
    onNeedPin: () -> Unit,
    onSuccess: () -> Unit,
    onViewReceipt: ((KruzReceiptData) -> Unit)? = null,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var handle by remember { mutableStateOf(initialHandle.removePrefix("@")) }
    var pickedHandle by remember { mutableStateOf(initialHandle.removePrefix("@")) }
    var userSuggestions by remember { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
    var amountNgn by remember { mutableStateOf("1000") }
    var note by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val kobo = (amountNgn.toLongOrNull() ?: 0L) * 100L

    LaunchedEffect(handle, pickedHandle) {
        val q = handle.trim().removePrefix("@")
        if (q.isEmpty() || q.equals(pickedHandle, ignoreCase = true) || !KruzSupabaseClient.isSignedIn) {
            userSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(180)
        val arr = KruzSupabaseClient.searchProfiles(q, limit = 5)
        val myUid = KruzSupabaseClient.currentUserId
        userSuggestions = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("id") == myUid) continue
                add(o)
            }
        }
    }

    KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Send Money (₦0 Fee)", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                Box(Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }
            Text("Available: ${fmtNgn(availableKobo)} · Credits recipient's Kruz Cash Wallet", color = p.emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            MonSheetField(handle, { handle = it.removePrefix("@") }, "Recipient @username")
            if (userSuggestions.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                        .padding(vertical = 4.dp),
                ) {
                    userSuggestions.forEach { o ->
                        val h = KruzSupabaseClient.optClean(o, "handle").orEmpty()
                        val dn = KruzSupabaseClient.optClean(o, "display_name") ?: h
                        val avUrl = KruzSupabaseClient.optClean(o, "avatar_url")
                        val tier = (KruzSupabaseClient.optClean(o, "account_tier") ?: "free").lowercase()
                        val shape = (KruzSupabaseClient.optClean(o, "avatar_shape") ?: "circle").lowercase()
                        val isOrg = tier.startsWith("org_")
                        val isGov = tier == "gov" || tier == "gov_school"
                        val affil = KruzSupabaseClient.optClean(o, "affiliated_org")
                        val affilAv = KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    handle = h
                                    pickedHandle = h
                                    userSuggestions = emptyList()
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            KruzAvatar(
                                initials = dn.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "U" },
                                colorHex = 0xFF2E323B,
                                avatarUrl = avUrl,
                                isSquare = isOrg && shape == "square",
                                size = 34.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(dn, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (tier != "free" && tier.isNotBlank()) VerifiedBadge(size = 12.dp, isOrg = isOrg, isGov = isGov)
                                    if (!affil.isNullOrBlank()) KruzAffiliateBadge(orgName = affil, avatarUrl = affilAv, size = 12.dp)
                                }
                                Text("@$h", color = p.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(500, 1000, 2500, 5000, 10000).forEach { amt ->
                    val active = amountNgn == amt.toString()
                    Text("₦${String.format("%,d", amt)}", color = if (active) p.brand else p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(if (active) p.brand.copy(alpha = 0.14f) else p.bgSubtle).border(1.dp, if (active) p.brand else p.borderHairline, CircleShape).clickable { amountNgn = amt.toString() }.padding(horizontal = 12.dp, vertical = 5.dp))
                }
            }
            MonSheetField(amountNgn, { amountNgn = it.filter(Char::isDigit) }, "Amount in ₦ (min ₦100)", numeric = true)
            MonSheetField(note, { note = it.take(120) }, "Note (optional)")
            if (!hasPin) {
                Box(Modifier.fillMaxWidth().height(42.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onNeedPin), contentAlignment = Alignment.Center) {
                    Text("Set 4-Digit Wallet PIN First", color = p.brand, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                MonSheetField(pin, { pin = it.filter(Char::isDigit).take(4) }, "4-digit Wallet PIN", isPin = true)
            }
            Box(
                Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(if (hasPin && pin.length == 4 && kobo >= 10_000L) p.btnSolidBg else p.bgCard).clickable(enabled = !busy && hasPin && pin.length == 4 && kobo >= 10_000L) {
                    if (handle.isBlank()) { onToast("Enter recipient @username"); return@clickable }
                    if (kobo > availableKobo) { onToast("Insufficient Cash Wallet balance"); return@clickable }
                    busy = true
                    scope.launch {
                        KruzSupabaseClient.sendWalletP2P(handle.trim(), kobo, note.trim(), pin, conversationId)
                            .onSuccess { res ->
                                val ref = res.optString("reference").ifBlank { "kp2p_${System.currentTimeMillis()}" }
                                onToast("Sent ${fmtNgnShort(kobo)} to @${handle.trim()}!")
                                onSuccess()
                                if (onViewReceipt != null) {
                                    onViewReceipt(
                                        KruzReceiptData(
                                            id = ref,
                                            reference = ref,
                                            entryType = "p2p_sent",
                                            status = "available",
                                            amountKobo = -kobo,
                                            title = "Sent to @${handle.trim()}",
                                            subtitle = note.trim().ifBlank { "Instant P2P transfer · ₦0 fee" },
                                            note = note.trim(),
                                            createdAtIso = runCatching { java.time.Instant.now().toString() }.getOrDefault(""),
                                            channelLabel = "Kruz Cash Wallet",
                                        ),
                                    )
                                } else {
                                    onDismiss()
                                }
                            }
                            .onFailure { onToast(it.message ?: "Transfer failed") }
                        busy = false
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (busy) "Sending..." else "Send ${fmtNgnShort(kobo)}", color = if (hasPin && pin.length == 4 && kobo >= 10_000L) p.btnSolidInk else p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun TipCreatorSheet(
    creatorId: String,
    creatorHandle: String,
    postId: String? = null,
    availableKobo: Long,
    hasPin: Boolean,
    onNeedPin: () -> Unit,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val openBrowser = LocalOpenInAppBrowser.current
    var method by remember { mutableStateOf(if (availableKobo >= 20_000L) "wallet" else "direct") }
    var amountNgn by remember { mutableStateOf("500") }
    var note by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showDirectCheckout by remember { mutableStateOf(false) }
    val kobo = (amountNgn.toLongOrNull() ?: 0L) * 100L

    if (showDirectCheckout) {
        KruzDirectCheckoutSheet(
            title = "Tip @$creatorHandle",
            subtitle = note.trim().ifBlank { "Creator tip · 95% goes to creator" },
            amountNgn = (kobo / 100L).toInt(),
            kind = "creator_tip",
            recipientId = creatorId,
            onSuccess = { showDirectCheckout = false; onSuccess(); onDismiss() },
            onDismiss = { showDirectCheckout = false },
            onToast = onToast,
        )
        return
    }

    KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Tip @$creatorHandle", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                Box(Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }
            Text("Creator keeps 95% (5% platform fee).", color = p.inkSecondary, fontSize = 12.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(200, 500, 1000, 2500, 5000).forEach { amt ->
                    val active = amountNgn == amt.toString()
                    Text("₦${String.format("%,d", amt)}", color = if (active) p.brand else p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(if (active) p.brand.copy(alpha = 0.14f) else p.bgSubtle).border(1.dp, if (active) p.brand else p.borderHairline, CircleShape).clickable { amountNgn = amt.toString() }.padding(horizontal = 12.dp, vertical = 5.dp))
                }
            }
            MonSheetField(amountNgn, { amountNgn = it.filter(Char::isDigit) }, "Amount in ₦ (min ₦200)", numeric = true)
            MonSheetField(note, { note = it.take(120) }, "Note (optional)")
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(p.bgSubtle).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("wallet" to "Wallet (${fmtNgnShort(availableKobo)})", "direct" to "Transfer / USSD").forEach { (id, lbl) ->
                    val active = method == id
                    Box(Modifier.weight(1f).height(34.dp).clip(CircleShape).background(if (active) p.btnSolidBg else Color.Transparent).clickable { method = id }, contentAlignment = Alignment.Center) {
                        Text(lbl, color = if (active) p.btnSolidInk else p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (method == "wallet") {
                if (!hasPin) {
                    Box(Modifier.fillMaxWidth().height(42.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onNeedPin), contentAlignment = Alignment.Center) {
                        Text("Set Wallet PIN First", color = p.brand, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    MonSheetField(pin, { pin = it.filter(Char::isDigit).take(4) }, "4-digit Wallet PIN", isPin = true)
                }
            }
            Box(
                Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(p.btnSolidBg).clickable(enabled = !busy) {
                    if (kobo < 20_000L) { onToast("Minimum tip is ₦200"); return@clickable }
                    if (method == "wallet") {
                        if (!hasPin) { onNeedPin(); return@clickable }
                        if (pin.length != 4) { onToast("Enter your 4-digit PIN"); return@clickable }
                        busy = true
                        scope.launch {
                            KruzSupabaseClient.tipCreatorFromWallet(creatorId, kobo, note.trim(), postId, pin)
                                .onSuccess { onToast("Tipped @$creatorHandle ${fmtNgnShort(kobo)}!"); onSuccess(); onDismiss() }
                                .onFailure { onToast(it.message ?: "Tip failed") }
                            busy = false
                        }
                    } else {
                        showDirectCheckout = true
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (busy) "Processing..." else "Tip ${fmtNgnShort(kobo)}", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun CreatorSubscribeSheet(
    creatorId: String,
    creatorHandle: String,
    plan: CreatorSubPlanModel,
    availableKobo: Long,
    hasPin: Boolean,
    onNeedPin: () -> Unit,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val openBrowser = LocalOpenInAppBrowser.current
    var method by remember { mutableStateOf(if (availableKobo >= plan.monthlyPriceKobo) "wallet" else "direct") }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showDirectCheckout by remember { mutableStateOf(false) }

    if (showDirectCheckout) {
        KruzDirectCheckoutSheet(
            title = "Subscribe to @$creatorHandle",
            subtitle = "${plan.title} · Monthly supporter tier",
            amountNgn = (plan.monthlyPriceKobo / 100L).toInt(),
            kind = "creator_subscription",
            recipientId = creatorId,
            onSuccess = { showDirectCheckout = false; onSuccess(); onDismiss() },
            onDismiss = { showDirectCheckout = false },
            onToast = onToast,
        )
        return
    }

    KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Subscribe to @$creatorHandle", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                Box(Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.bgSubtle).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(plan.title, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("${fmtNgnShort(plan.monthlyPriceKobo)}/mo", color = p.brand, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text(plan.description, color = p.inkSecondary, fontSize = 12.5.sp)
                plan.perks.forEach { perk ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(KruzIcons.CheckCircleFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(14.dp))
                        Text(perk, color = p.inkPrimary, fontSize = 12.5.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(p.bgSubtle).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("wallet" to "Wallet (${fmtNgnShort(availableKobo)})", "direct" to "Transfer / USSD").forEach { (id, lbl) ->
                    val active = method == id
                    Box(Modifier.weight(1f).height(34.dp).clip(CircleShape).background(if (active) p.btnSolidBg else Color.Transparent).clickable { method = id }, contentAlignment = Alignment.Center) {
                        Text(lbl, color = if (active) p.btnSolidInk else p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (method == "wallet") {
                if (!hasPin) {
                    Box(Modifier.fillMaxWidth().height(42.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onNeedPin), contentAlignment = Alignment.Center) {
                        Text("Set Wallet PIN First", color = p.brand, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    MonSheetField(pin, { pin = it.filter(Char::isDigit).take(4) }, "4-digit Wallet PIN", isPin = true)
                }
            }
            Box(
                Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(p.btnSolidBg).clickable(enabled = !busy) {
                    if (method == "wallet") {
                        if (!hasPin) { onNeedPin(); return@clickable }
                        if (pin.length != 4) { onToast("Enter your 4-digit PIN"); return@clickable }
                        busy = true
                        scope.launch {
                            KruzSupabaseClient.subscribeToCreatorFromWallet(creatorId, pin)
                                .onSuccess { onToast("Subscribed to @$creatorHandle!"); onSuccess(); onDismiss() }
                                .onFailure { onToast(it.message ?: "Could not subscribe") }
                            busy = false
                        }
                    } else {
                        showDirectCheckout = true
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (busy) "Processing..." else "Subscribe · ${fmtNgnShort(plan.monthlyPriceKobo)}/mo", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun TransactionReceiptSheet(
    receipt: KruzReceiptData,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var busyAction by remember { mutableStateOf<String?>(null) }

    val statusLower = receipt.status.lowercase()
    val isPending = statusLower == "pending" || statusLower == "processing"
    val isFailed = statusLower == "failed" || statusLower == "rejected" || statusLower == "reversed"
    val statusBg = when {
        isFailed -> p.crimsonBg
        isPending -> p.brand.copy(alpha = 0.14f)
        else -> p.emeraldBg
    }
    val statusInk = when {
        isFailed -> p.crimson
        isPending -> p.brand
        else -> p.emerald
    }
    val amountColor = when {
        isFailed -> p.crimson
        receipt.amountKobo >= 0L && !isPending -> p.emerald
        else -> p.inkPrimary
    }

    val rows = remember(receipt) {
        buildList {
            if (receipt.title.isNotBlank()) add("Description" to receipt.title)
            if (receipt.subtitle.isNotBlank()) add("Details" to receipt.subtitle)
            if (receipt.note.isNotBlank() && !receipt.note.equals(receipt.subtitle, ignoreCase = true)) {
                add("Note" to receipt.note)
            }
            if (receipt.channelLabel.isNotBlank()) add("Channel" to receipt.channelLabel)
            val dateStr = formatReceiptDate(receipt.createdAtIso)
            if (dateStr.isNotBlank()) add("Date & Time" to dateStr)
            val settlement = when {
                isFailed -> "Reversed / Failed"
                isPending -> {
                    val clears = formatReceiptDate(receipt.availableAtIso)
                    if (clears.isNotBlank()) "Clears $clears" else "Pending hold"
                }
                else -> "Available now"
            }
            add("Settlement" to settlement)
        }
    }
    val displayRef = receipt.reference.ifBlank { receipt.id.take(12) }

    KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KruzLogoMark(size = 22.dp)
                    Text("Kruz Pay", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "RECEIPT",
                        color = p.inkMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }

            // Clean elevated receipt card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(p.bgSubtle)
                    .padding(vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(statusBg)
                            .padding(horizontal = 11.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusInk),
                        )
                        Text(receiptStatusLabel(receipt.status), color = statusInk, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        formatReceiptNgn(receipt.amountKobo),
                        color = amountColor,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.8).sp,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        receiptTypeLabel(receipt.entryType),
                        color = p.inkSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                // Subtle dashed tear line with edge notches
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val lineColor = p.borderStrong
                    val notchColor = p.sheetBg
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cy = size.height / 2f
                        drawLine(
                            color = lineColor,
                            start = Offset(14.dp.toPx(), cy),
                            end = Offset(size.width - 14.dp.toPx(), cy),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                        )
                        drawCircle(color = notchColor, radius = 8.dp.toPx(), center = Offset(0f, cy))
                        drawCircle(color = notchColor, radius = 8.dp.toPx(), center = Offset(size.width, cy))
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rows.forEach { (label, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                label,
                                color = p.inkMuted,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                            Text(
                                value,
                                color = p.inkPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }

                    if (displayRef.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.bgCard)
                                .clickable {
                                    clipboard.setText(AnnotatedString(displayRef))
                                    onToast("Reference copied")
                                }
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Reference", color = p.inkMuted, fontSize = 12.sp)
                            Text(
                                displayRef,
                                color = p.inkPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f, fill = false).padding(start = 10.dp),
                            )
                        }
                    }
                }
            }

            // Primary download actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(45.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable(enabled = busyAction == null) {
                            busyAction = "png"
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { saveReceiptPng(ctx, receipt) }
                                res.onSuccess { onToast(it) }
                                    .onFailure { onToast(it.message ?: "Could not save image") }
                                busyAction = null
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(KruzIcons.Image, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (busyAction == "png") "Saving..." else "Save Image",
                        color = p.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(45.dp)
                        .clip(CircleShape)
                        .background(p.brand)
                        .clickable(enabled = busyAction == null) {
                            busyAction = "pdf"
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { saveReceiptPdf(ctx, receipt) }
                                res.onSuccess { onToast(it) }
                                    .onFailure { onToast(it.message ?: "Could not save PDF") }
                                busyAction = null
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(KruzIcons.Export, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (busyAction == "pdf") "Saving..." else "Save PDF",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Secondary share links
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = busyAction == null) {
                            busyAction = "share_png"
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { shareReceipt(ctx, receipt, asPdf = false) }
                                res.onFailure { onToast(it.message ?: "Could not share image") }
                                busyAction = null
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(KruzIcons.ShareFat, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(13.dp))
                    Text("Share Image", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("·", color = p.inkMuted, fontSize = 12.sp)
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = busyAction == null) {
                            busyAction = "share_pdf"
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { shareReceipt(ctx, receipt, asPdf = true) }
                                res.onFailure { onToast(it.message ?: "Could not share PDF") }
                                busyAction = null
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(KruzIcons.ShareFat, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(13.dp))
                    Text("Share PDF", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun KruzMonetizationOverlays(
    tipTarget: Pair<String, String>?,
    subTarget: Triple<String, String, CreatorSubPlanModel>?,
    chatSendTarget: Pair<String, String?>?,
    showPinSheet: Boolean,
    availableKobo: Long,
    hasPin: Boolean,
    onDismissTip: () -> Unit,
    onDismissSub: () -> Unit,
    onDismissChatSend: () -> Unit,
    onDismissPin: () -> Unit,
    onNeedPin: () -> Unit,
    onRefreshMonetization: () -> Unit,
    onChatSendSuccess: (conversationId: String?) -> Unit = {},
    onToast: (String) -> Unit,
) {
    if (tipTarget != null) {
        TipCreatorSheet(
            creatorId = tipTarget.first,
            creatorHandle = tipTarget.second,
            availableKobo = availableKobo,
            hasPin = hasPin,
            onNeedPin = onNeedPin,
            onSuccess = onRefreshMonetization,
            onDismiss = onDismissTip,
            onToast = onToast,
        )
    }
    if (subTarget != null) {
        CreatorSubscribeSheet(
            creatorId = subTarget.first,
            creatorHandle = subTarget.second,
            plan = subTarget.third,
            availableKobo = availableKobo,
            hasPin = hasPin,
            onNeedPin = onNeedPin,
            onSuccess = onRefreshMonetization,
            onDismiss = onDismissSub,
            onToast = onToast,
        )
    }
    if (chatSendTarget != null) {
        SendMoneySheet(
            initialHandle = chatSendTarget.first,
            conversationId = chatSendTarget.second,
            availableKobo = availableKobo,
            hasPin = hasPin,
            onNeedPin = onNeedPin,
            onSuccess = {
                onRefreshMonetization()
                onChatSendSuccess(chatSendTarget.second)
            },
            onDismiss = onDismissChatSend,
            onToast = onToast,
        )
    }
    if (showPinSheet) {
        SetWalletPinSheet(
            hasPin = hasPin,
            onSuccess = onRefreshMonetization,
            onDismiss = onDismissPin,
            onToast = onToast,
        )
    }
}

/**
 * 100% Kruz-native Direct Checkout sheet (Bank Transfer / USSD) for Premium, Org Verification,
 * Creator Tips & Subscriptions — ZERO external Paystack hosted UI or redirect.
 */
@Composable
fun KruzDirectCheckoutSheet(
    title: String,
    subtitle: String,
    amountNgn: Int,
    kind: String,
    billingCycle: String = "monthly",
    recipientId: String? = null,
    verificationRequestId: String? = null,
    onSuccess: (reference: String) -> Unit,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val ctx = LocalContext.current

    var channel by remember { mutableStateOf("bank_transfer") } // "bank_transfer" | "ussd"
    var ussdBank by remember { mutableStateOf("737") }
    var busy by remember { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var reference by remember { mutableStateOf<String?>(null) }
    var bankName by remember { mutableStateOf("") }
    var accountNumber by remember { mutableStateOf("") }
    var accountName by remember { mutableStateOf("") }
    var ussdCode by remember { mutableStateOf("") }
    var displayText by remember { mutableStateOf("") }
    var expiresAtMs by remember { mutableStateOf(0L) }
    var remainingSec by remember { mutableIntStateOf(0) }

    LaunchedEffect(expiresAtMs, confirmed) {
        while (expiresAtMs > 0L && !confirmed) {
            val left = ((expiresAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
            remainingSec = left
            if (left == 0) break
            delay(1000L)
        }
    }

    LaunchedEffect(reference, confirmed) {
        val ref = reference ?: return@LaunchedEffect
        while (!confirmed) {
            delay(5000L)
            val res = KruzSupabaseClient.verifyPaystackPayment(ref)
            val st = res.getOrNull()?.optString("status").orEmpty()
            if (st == "success" || st == "paid") {
                confirmed = true
                onToast("Payment confirmed!")
                onSuccess(ref)
                break
            }
        }
    }

    fun startCharge() {
        if (busy) return
        busy = true
        scope.launch {
            KruzSupabaseClient.startDirectCharge(
                kind = kind,
                channel = channel,
                billingCycle = billingCycle,
                amountKobo = if (kind == "creator_tip") amountNgn.toLong() * 100L else null,
                recipientId = recipientId,
                verificationRequestId = verificationRequestId,
                ussdType = if (channel == "ussd") ussdBank else null,
            ).onSuccess { res ->
                reference = res.optString("reference").ifBlank { null }
                bankName = res.optString("bank_name")
                accountNumber = res.optString("account_number")
                accountName = res.optString("account_name")
                ussdCode = res.optString("ussd_code")
                displayText = res.optString("display_text")
                val expIso = res.optString("expires_at")
                val parsed = runCatching { java.time.Instant.parse(expIso).toEpochMilli() }.getOrDefault(0L)
                expiresAtMs = if (parsed > System.currentTimeMillis()) parsed else System.currentTimeMillis() + 30 * 60_000L
            }.onFailure { err ->
                onToast(KruzSupabaseClient.toFriendlyErrorMessage(err, "Could not start checkout"))
            }
            busy = false
        }
    }

    KruzDraggableSheet(
        defaultHeightFraction = null,
        maxDefaultHeightDp = 640.dp,
        sheetBg = p.bgCanvas,
        topCornerRadius = 22.dp,
        onDismiss = onDismiss,
        headerContent = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Amount summary card
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.bgSubtle).padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, color = p.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    "₦${String.format("%,d", amountNgn)}",
                    color = KruzBrandOrange,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            if (confirmed) {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.emerald.copy(alpha = 0.12f)).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(KruzIcons.CheckCircleFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(34.dp))
                    Text("Payment confirmed!", color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    Text("₦${String.format("%,d", amountNgn)} received and activated.", color = p.inkSecondary, fontSize = 12.5.sp)
                    Box(
                        modifier = Modifier.padding(top = 6.dp).clip(CircleShape).background(p.btnSolidBg).clickable(onClick = onDismiss).padding(horizontal = 24.dp, vertical = 10.dp),
                    ) {
                        Text("Done", color = p.btnSolidInk, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (reference == null) {
                // Method selector: Transfer or USSD
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("bank_transfer" to "Bank Transfer", "ussd" to "USSD Code").forEach { (id, label) ->
                        val active = channel == id
                        Box(
                            modifier = Modifier.weight(1f).height(38.dp).clip(CircleShape).background(if (active) p.btnSolidBg else p.bgSubtle).clickable { channel = id },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, color = if (active) p.btnSolidInk else p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (channel == "ussd") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Choose your bank", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("737" to "GTB *737#", "919" to "UBA *919#", "822" to "Sterling", "966" to "Zenith").forEach { (code, lbl) ->
                                val active = ussdBank == code
                                Box(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (active) KruzBrandOrange.copy(alpha = 0.14f) else p.bgSubtle).border(1.dp, if (active) KruzBrandOrange else Color.Transparent, RoundedCornerShape(10.dp)).clickable { ussdBank = code }.padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(lbl, color = if (active) KruzBrandOrange else p.inkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxWidth().height(48.dp).clip(CircleShape).background(if (busy) p.bgCard else KruzBrandOrange).clickable(enabled = !busy) { startCharge() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (busy) "Generating details..." else if (channel == "ussd") "Get USSD Code · ₦${String.format("%,d", amountNgn)}" else "Get Transfer Account · ₦${String.format("%,d", amountNgn)}",
                        color = if (busy) p.inkMuted else Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            } else if (channel == "bank_transfer") {
                val mins = (remainingSec / 60).toString().padStart(2, '0')
                val secs = (remainingSec % 60).toString().padStart(2, '0')
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.bgSubtle).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("TRANSFER EXACTLY", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        if (remainingSec > 0) Text("Expires $mins:$secs", color = KruzBrandOrange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("₦${String.format("%,d", amountNgn)}.00", color = p.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    HorizontalDivider(color = p.borderHairline)
                    Text(bankName.ifBlank { "Bank Transfer" }, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(accountNumber, color = p.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                        Text(
                            "Copy",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(KruzBrandOrange).clickable {
                                clipboard.setText(AnnotatedString(accountNumber))
                                onToast("Account number copied")
                            }.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    if (accountName.isNotBlank()) Text(accountName, color = p.inkSecondary, fontSize = 12.sp)
                }
                Box(
                    modifier = Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(p.btnSolidBg).clickable(enabled = !checking) {
                        val ref = reference ?: return@clickable
                        checking = true
                        scope.launch {
                            val res = KruzSupabaseClient.verifyPaystackPayment(ref)
                            val st = res.getOrNull()?.optString("status").orEmpty()
                            if (st == "success" || st == "paid") {
                                confirmed = true
                                onToast("Payment confirmed!")
                                onSuccess(ref)
                            } else {
                                onToast("Waiting for bank confirmation — we keep checking automatically.")
                            }
                            checking = false
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (checking) "Checking..." else "I've Sent the Money", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.bgSubtle).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("DIAL THIS CODE", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    Text(ussdCode.ifBlank { displayText }, color = p.inkPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    if (displayText.isNotBlank()) Text(displayText, color = p.inkSecondary, fontSize = 12.sp, textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Copy",
                            color = p.inkPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(p.bgCard).clickable {
                                clipboard.setText(AnnotatedString(ussdCode))
                                onToast("USSD code copied")
                            }.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        if (ussdCode.isNotBlank()) {
                            Text(
                                "Dial now",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(CircleShape).background(KruzBrandOrange).clickable {
                                    runCatching {
                                        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:${android.net.Uri.encode(ussdCode)}")))
                                    }
                                }.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            if (!confirmed) {
                Text(
                    "Secured directly inside Kruz · zero redirects",
                    color = p.inkMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
