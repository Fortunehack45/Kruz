package com.kruz.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.CreatorSubPlanModel
import com.kruz.app.model.VirtualAccountModel
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                            "Prefer debit card? Pay securely by Card",
                            color = p.inkMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) {
                                val kobo = (amountNgn.toLongOrNull() ?: 0L) * 100L
                                if (kobo < 20_000L || kobo > 100_000_000L) { onToast("Deposit must be between ₦200 and ₦1,000,000"); return@clickable }
                                busy = true
                                scope.launch {
                                    KruzSupabaseClient.initializeWalletDeposit(kobo).onSuccess { res ->
                                        val url = res.optString("authorization_url")
                                        if (url.isNotBlank()) { onDismiss(); openBrowser(url) }
                                        else onToast("Checkout unavailable")
                                    }.onFailure { onToast(it.message ?: "Could not start card checkout") }
                                    busy = false
                                }
                            }.padding(top = 2.dp),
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
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var handle by remember { mutableStateOf(initialHandle.removePrefix("@")) }
    var amountNgn by remember { mutableStateOf("1000") }
    var note by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val kobo = (amountNgn.toLongOrNull() ?: 0L) * 100L

    KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Send Money (₦0 Fee)", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                Box(Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }
            Text("Available: ${fmtNgn(availableKobo)} · Instant transfer", color = p.emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            MonSheetField(handle, { handle = it.removePrefix("@") }, "Recipient @username")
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
                            .onSuccess { onToast("Sent ${fmtNgnShort(kobo)} to @${handle.trim()}!"); onSuccess(); onDismiss() }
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
    var method by remember { mutableStateOf(if (availableKobo >= 20_000L) "wallet" else "paystack") }
    var amountNgn by remember { mutableStateOf("500") }
    var note by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val kobo = (amountNgn.toLongOrNull() ?: 0L) * 100L

    KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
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
                listOf("wallet" to "Wallet (${fmtNgnShort(availableKobo)})", "paystack" to "Paystack").forEach { (id, lbl) ->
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
                        busy = true
                        scope.launch {
                            KruzSupabaseClient.initializePaystackCheckout("creator_tip", amountKobo = kobo, recipientId = creatorId)
                                .onSuccess { res -> val url = res.optString("authorization_url"); if (url.isNotBlank()) { onDismiss(); openBrowser(url) } }
                                .onFailure { onToast(it.message ?: "Could not open Paystack") }
                            busy = false
                        }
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
    var method by remember { mutableStateOf(if (availableKobo >= plan.monthlyPriceKobo) "wallet" else "paystack") }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                listOf("wallet" to "Wallet (${fmtNgnShort(availableKobo)})", "paystack" to "Paystack").forEach { (id, lbl) ->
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
                        busy = true
                        scope.launch {
                            KruzSupabaseClient.initializePaystackCheckout("creator_subscription", recipientId = creatorId)
                                .onSuccess { res -> val url = res.optString("authorization_url"); if (url.isNotBlank()) { onDismiss(); openBrowser(url) } }
                                .onFailure { onToast(it.message ?: "Could not open Paystack") }
                            busy = false
                        }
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
