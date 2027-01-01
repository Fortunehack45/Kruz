package com.kruz.app.util

/**
 * Converts internal, server, network, or database error strings into clear,
 * everyday language meant for Kruz users — never exposing developer jargon.
 */
object KruzErrorFormatter {
    private val devLeakRegex = Regex(
        """(rpc\s+\w+|pgrst|postgrest|supabase|paystack|railway|sqlstate|row[- ]level security|\brls\b|postgres|syntax error|null value in column|violates\s+\w+|relation\s+"|record\s+"|has no field|column\s+"|pl/pgsql|cannot coerce|trigger\s+|function\s+public\.|stack\s*trace|jsonobject|jsonarray|illegalstate|oauth session verifier|\bpkce\b|env\s+var|service_role|monetization_config|http\s*[45]\d\d|\([45]\d\d\)|undefined|nullpointer|classcast|socketexception|connectexception|unknownhost|sslexception|\buuid\b|0x[0-9a-f]{4,})""",
        RegexOption.IGNORE_CASE,
    )

    fun friendly(
        raw: String?,
        fallback: String = "Something went wrong. Please try again.",
    ): String {
        val msg = raw?.trim().orEmpty()
        if (msg.isBlank()) return fallback
        val lower = msg.lowercase()
        return when {
            lower.contains("unable to resolve host") ||
                lower.contains("no address associated") ||
                lower.contains("network is unreachable") ||
                lower.contains("failed to connect") ||
                lower.contains("connection refused") ||
                lower.contains("connection reset") ->
                "Check your internet connection and try again."

            lower.contains("timed out") || lower.contains("timeout") ->
                "That took too long. Please try again."

            lower.contains("invalid login credentials") ||
                lower.contains("invalid_grant") ||
                lower.contains("wrong password") ->
                "Incorrect email or password."

            lower.contains("email not confirmed") ->
                "Unable to sign in right now. Please try again or reset your password."

            lower.contains("user already registered") ||
                lower.contains("email already") ||
                lower.contains("already exists") ||
                lower.contains("duplicate key") ||
                lower.contains("unique constraint") ->
                "That account or username is already taken."

            lower.contains("rate limit") ||
                lower.contains("too many requests") ||
                lower.contains("429") ->
                "Too many attempts. Please wait a moment and try again."

            lower.contains("jwt") ||
                lower.contains("token is expired") ||
                lower.contains("session expired") ||
                lower.contains("not authenticated") ||
                lower.contains("authentication required") ||
                lower.contains("invalid token") ->
                "Your session expired. Please sign in again."

            lower.contains("permission denied") || lower.contains("forbidden") ->
                "You don't have permission to do that."

            lower.contains("not found") && lower.contains("account") ->
                "We couldn't find that account."

            lower.contains("insufficient") ->
                "Your wallet balance is too low for this."

            lower.contains("incorrect pin") || lower.contains("invalid pin") ->
                "Incorrect wallet PIN. Please try again."

            lower.contains("dm_blocked") ->
                "You can't message this account."

            lower.contains("dm_closed") ->
                "This account isn't accepting new messages right now."

            lower.contains("dm_account_too_new") ->
                "This account only accepts messages from older accounts."

            lower.contains("dm_policy_following") ->
                "This person only accepts messages from people they follow."

            lower.contains("dm_policy_mutuals") ->
                "Only mutual followers can message this account."

            lower.contains("dm_policy_verified") ->
                "This person only accepts messages from verified accounts."

            lower.contains("dm_policy_campus") ->
                "This person only accepts messages from their campus."

            lower.contains("dm_policy_subscribers") ->
                "Only subscribers and people they follow can message this account."

            lower.contains("dm_request_media_disabled") ->
                "Wait for this person to accept your message request before sending media."

            lower.contains("account_unavailable") ->
                "This account isn't available right now."

            msg.length > 160 -> fallback
            devLeakRegex.containsMatchIn(msg) -> fallback
            else -> msg
        }
    }

    fun friendly(
        error: Throwable?,
        fallback: String = "Something went wrong. Please try again.",
    ): String {
        if (error == null) return fallback
        return when (error) {
            is java.net.UnknownHostException,
            is java.net.ConnectException,
            is javax.net.ssl.SSLException,
            -> "Check your internet connection and try again."
            is java.net.SocketTimeoutException -> "That took too long. Please try again."
            else -> friendly(error.message, fallback)
        }
    }
}
