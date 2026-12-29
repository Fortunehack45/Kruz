package com.kruz.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

data class CountryDialCode(
    val code: String,
    val dial: String,
    val label: String,
)

data class HashedContactEntry(
    val phoneHash: String,
    val contactName: String,
)

data class MatchedContactFriend(
    val id: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String?,
    val avatarShape: String,
    val accountTier: String,
    val contactName: String,
    val isFollowing: Boolean,
)

/**
 * Privacy-preserving E.164 normalization, SHA-256 contact hashing (identical `kruz_phone_v1:` salt
 * across Postgres, Node, Kotlin, Swift & Web), and device ContactsContract reader.
 */
object KruzContactsManager {
    private const val HASH_PREFIX = "kruz_phone_v1:"
    private const val PREFS_NAME = "kruz_contacts_prefs"
    private const val KEY_SYNC_ENABLED = "contacts_sync_enabled"
    private const val KEY_LAST_SYNC_MS = "contacts_last_sync_ms"
    private val E164_REGEX = Regex("^\\+[1-9][0-9]{6,14}$")

    fun isContactsSyncEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SYNC_ENABLED, true)

    fun setContactsSyncEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SYNC_ENABLED, enabled)
            .apply()
    }

    fun shouldAutoSyncNow(context: Context, minIntervalMs: Long = 12L * 60L * 60L * 1000L): Boolean {
        val last = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_SYNC_MS, 0L)
        return System.currentTimeMillis() - last >= minIntervalMs
    }

    fun markSyncedNow(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis())
            .apply()
    }

    val COUNTRY_DIAL_CODES: List<CountryDialCode> = listOf(
        CountryDialCode("NG", "+234", "NG +234"),
        CountryDialCode("GH", "+233", "GH +233"),
        CountryDialCode("KE", "+254", "KE +254"),
        CountryDialCode("ZA", "+27", "ZA +27"),
        CountryDialCode("GB", "+44", "UK +44"),
        CountryDialCode("US", "+1", "US +1"),
        CountryDialCode("CA", "+1", "CA +1"),
        CountryDialCode("IN", "+91", "IN +91"),
        CountryDialCode("DE", "+49", "DE +49"),
        CountryDialCode("FR", "+33", "FR +33"),
    )

    fun hasContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun normalizePhoneE164(raw: String, defaultDialCode: String = "+234"): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val cleaned = trimmed.replace(Regex("[^0-9+]"), "")
        val candidate = when {
            cleaned.startsWith("00") -> "+${cleaned.substring(2)}"
            cleaned.startsWith("+") -> "+${cleaned.substring(1).replace(Regex("\\D"), "")}"
            else -> {
                val dialDigits = defaultDialCode.replace(Regex("\\D"), "").ifEmpty { "234" }
                var local = cleaned.replace(Regex("\\D"), "")
                if (local.startsWith("0")) local = local.substring(1)
                if (local.startsWith(dialDigits) && local.length > dialDigits.length + 6) {
                    "+$local"
                } else {
                    "+$dialDigits$local"
                }
            }
        }
        return candidate.takeIf { E164_REGEX.matches(it) }
    }

    fun hashPhoneE164(e164: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("$HASH_PREFIX$e164".toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    fun looksLikePhoneNumber(input: String): Boolean {
        val t = input.trim()
        if (t.isEmpty() || t.contains('@')) return false
        val digits = t.replace(Regex("\\D"), "")
        return digits.length in 7..15 && t.all { it.isDigit() || it == '+' || it == ' ' || it == '-' || it == '(' || it == ')' }
    }

    suspend fun readDeviceContacts(
        context: Context,
        defaultDialCode: String = "+234",
        limit: Int = 2000,
    ): List<HashedContactEntry> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission(context)) return@withContext emptyList()
        val dedup = LinkedHashMap<String, String>()
        runCatching {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null,
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && dedup.size < limit) {
                    val rawName = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                    val rawNum = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                    if (rawName.isEmpty() || rawNum.isEmpty()) continue
                    val e164 = normalizePhoneE164(rawNum, defaultDialCode) ?: continue
                    val hash = hashPhoneE164(e164)
                    if (!dedup.containsKey(hash)) {
                        dedup[hash] = rawName.take(80)
                    }
                }
            }
        }
        dedup.entries.map { HashedContactEntry(it.key, it.value) }
    }
}
