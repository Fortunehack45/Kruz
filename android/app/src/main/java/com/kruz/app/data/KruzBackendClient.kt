package com.kruz.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Android client integration for the Railway Rust WASM backend & standalone Kruz Supabase project.
 * Never embeds service_role keys; gracefully falls back to on-device KruzRustEngine when unconfigured.
 */
object KruzBackendClient {
    var apiBaseUrl: String = "https://kruz-production.up.railway.app"
    var supabaseUrl: String = KruzSupabaseClient.SUPABASE_URL
    var supabasePublishableKey: String = KruzSupabaseClient.PUBLISHABLE_KEY

    val isConfigured: Boolean
        get() = apiBaseUrl.isNotBlank() && supabaseUrl.isNotBlank() && supabasePublishableKey.isNotBlank()

    suspend fun healthCheck(): String? = withContext(Dispatchers.IO) {
        if (apiBaseUrl.isBlank()) return@withContext null
        runCatching {
            val conn = (URL("${apiBaseUrl.trimEnd('/')}/health").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4_000
                readTimeout = 4_000
            }
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        }.getOrNull()
    }

    suspend fun postJson(path: String, jsonBody: String, bearerToken: String? = null): String? =
        withContext(Dispatchers.IO) {
            if (apiBaseUrl.isBlank()) return@withContext null
            runCatching {
                val conn = (URL("${apiBaseUrl.trimEnd('/')}$path").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 5_000
                    readTimeout = 6_000
                    setRequestProperty("Content-Type", "application/json")
                    if (!bearerToken.isNullOrBlank()) {
                        setRequestProperty("Authorization", "Bearer $bearerToken")
                    }
                }
                conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
            }.getOrNull()
        }
}
