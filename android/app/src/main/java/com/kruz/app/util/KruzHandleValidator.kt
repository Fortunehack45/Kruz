package com.kruz.app.util

import java.util.Locale

data class HandleValidationResult(
    val valid: Boolean,
    val handle: String,
    val code: String,
    val error: String?,
)

/**
 * Canonical Kruz username validator (v93).
 * Mirrors Postgres `private.validate_kruz_handle` 1:1:
 * - Strict ASCII lowercase letters (`a-z`), digits (`0-9`), and single internal underscores (`_`) only.
 * - Rejects spaces, dashes, dots, emojis, accented Unicode, and all other signs.
 * - Trims outer whitespace and strips at most ONE leading `@`.
 */
object KruzHandleValidator {
    const val MIN_LEN = 4
    const val MAX_LEN = 15

    private val ALLOWED_ASCII_REGEX = Regex("^[a-z0-9_]+$")
    private val HAS_ASCII_LETTER_REGEX = Regex("[a-z]")

    fun normalizeRaw(raw: String): String {
        val trimmed = raw.trim()
        val stripped = if (trimmed.startsWith("@")) trimmed.substring(1) else trimmed
        return stripped.lowercase(Locale.US)
    }

    fun validate(raw: String): HandleValidationResult {
        val handle = normalizeRaw(raw)
        if (handle.isEmpty()) {
            return HandleValidationResult(
                valid = false,
                handle = "",
                code = "empty",
                error = "Enter a username.",
            )
        }
        if (!ALLOWED_ASCII_REGEX.matches(handle)) {
            return HandleValidationResult(
                valid = false,
                handle = handle,
                code = "invalid_chars",
                error = "Only letters, numbers, and underscores (_) are allowed — no spaces or signs.",
            )
        }
        if (handle.startsWith("_") || handle.endsWith("_")) {
            return HandleValidationResult(
                valid = false,
                handle = handle,
                code = "edge_underscore",
                error = "Username cannot start or end with an underscore.",
            )
        }
        if (handle.contains("__")) {
            return HandleValidationResult(
                valid = false,
                handle = handle,
                code = "double_underscore",
                error = "Username cannot contain consecutive underscores.",
            )
        }
        if (handle.length !in MIN_LEN..MAX_LEN) {
            return HandleValidationResult(
                valid = false,
                handle = handle,
                code = "invalid_length",
                error = "Username must be 4 to 15 characters.",
            )
        }
        if (!HAS_ASCII_LETTER_REGEX.containsMatchIn(handle)) {
            return HandleValidationResult(
                valid = false,
                handle = handle,
                code = "needs_letter",
                error = "Username must include at least one letter.",
            )
        }
        return HandleValidationResult(
            valid = true,
            handle = handle,
            code = "ok",
            error = null,
        )
    }
}
