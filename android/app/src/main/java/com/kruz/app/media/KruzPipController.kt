package com.kruz.app.media

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

const val ACTION_KRUZ_PIP_TOGGLE_PLAY = "com.kruz.app.PIP_TOGGLE_PLAY"

@Immutable
data class ActivePipVideo(
    val id: String,
    val title: String,
    val subtitle: String,
    val isPlaying: Boolean,
    val aspectW: Int = 9,
    val aspectH: Int = 16,
    val onTogglePlayPause: () -> Unit,
)

class KruzPipHostState {
    var isInPipMode by mutableStateOf(false)
    var activeVideo by mutableStateOf<ActivePipVideo?>(null)
    var onRequestEnterPip: (() -> Unit)? = null

    fun enterPip() {
        onRequestEnterPip?.invoke()
    }
}

val LocalKruzPipHost = staticCompositionLocalOf { KruzPipHostState() }

/** Clamps PiP ratio strictly within [9/16, 16/9] so Android never throws IllegalArgumentException. */
private fun clampPipRational(rawW: Int, rawH: Int): Rational {
    val w = rawW.coerceAtLeast(1)
    val h = rawH.coerceAtLeast(1)
    val ratio = w.toFloat() / h.toFloat()
    val minR = 9f / 16f
    val maxR = 16f / 9f
    return when {
        ratio < minR -> Rational(9, 16)
        ratio > maxR -> Rational(16, 9)
        else -> Rational(w, h)
    }
}

fun buildKruzPipParams(context: Context, video: ActivePipVideo?): PictureInPictureParams? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    val builder = PictureInPictureParams.Builder()
    val ratio = clampPipRational(video?.aspectW ?: 9, video?.aspectH ?: 16)
    builder.setAspectRatio(ratio)

    if (video != null) {
        val toggleIntent = Intent(ACTION_KRUZ_PIP_TOGGLE_PLAY).apply {
            setPackage(context.packageName)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            901,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = Icon.createWithResource(
            context,
            if (video.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
        )
        val title = if (video.isPlaying) "Pause" else "Play"
        builder.setActions(listOf(RemoteAction(icon, title, title, pi)))
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        builder.setAutoEnterEnabled(video != null && video.isPlaying)
        builder.setSeamlessResizeEnabled(true)
    }
    return builder.build()
}
