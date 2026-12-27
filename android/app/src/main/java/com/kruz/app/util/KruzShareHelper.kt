package com.kruz.app.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import java.net.URLEncoder

object KruzShareHelper {
    const val PUBLIC_APP_URL = "https://app.kruzsocial.xyz"

    private fun enc(value: String): String =
        runCatching { URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20") }.getOrDefault(value.trim())

    fun postUrl(id: String): String = "$PUBLIC_APP_URL/post/${enc(id)}"

    fun profileUrl(handle: String): String {
        val clean = handle.trim().removePrefix("@")
        return "$PUBLIC_APP_URL/u/${enc(clean)}"
    }

    fun communityUrl(slug: String): String {
        val clean = slug.trim().removePrefix("k/").removePrefix("K/")
        return "$PUBLIC_APP_URL/k/${enc(clean)}"
    }

    fun groupUrl(codeOrId: String): String = "$PUBLIC_APP_URL/g/${enc(codeOrId)}"

    fun copyToClipboard(context: Context, label: String, url: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, url))
    }

    fun shareLink(context: Context, title: String, text: String, url: String) {
        val body = if (text.isNotBlank()) "${text.trim()}\n$url" else url
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val chooser = Intent.createChooser(send, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }
}
