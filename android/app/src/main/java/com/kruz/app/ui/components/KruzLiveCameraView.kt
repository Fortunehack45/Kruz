package com.kruz.app.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat

/**
 * Native Camera2 highest-quality live viewfinder (selects the largest supported SurfaceTexture
 * output resolution for the requested front/back lens with zero distortion).
 */
@SuppressLint("MissingPermission")
@Composable
fun KruzLiveCameraView(
    frontCamera: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    var hasPerm by remember {
        mutableStateOf(
            !isRobolectric && ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPerm = granted
    }

    if (isRobolectric || !hasPerm) {
        Box(
            modifier = modifier.background(Color(0xFF0C0C0E)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 28.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF141418))
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(Color(0xFF1E1E24)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.VideoCameraFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Text("Enable Camera", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Allow Kruz to access your camera at full HD / 4K quality.",
                    color = Color(0xFF9CA3AF),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
                if (!isRobolectric) {
                    Text(
                        "Allow Camera",
                        color = Color.Black,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { permLauncher.launch(Manifest.permission.CAMERA) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }
        }
        return
    }

    val stateHolder = remember {
        object {
            var cameraDevice: CameraDevice? = null
            var session: CameraCaptureSession? = null
            var thread: HandlerThread? = null
            var handler: Handler? = null
        }
    }

    DisposableEffect(frontCamera) {
        onDispose {
            runCatching { stateHolder.session?.close() }
            runCatching { stateHolder.cameraDevice?.close() }
            runCatching { stateHolder.thread?.quitSafely() }
            stateHolder.session = null
            stateHolder.cameraDevice = null
            stateHolder.thread = null
            stateHolder.handler = null
        }
    }

    key(frontCamera) {
        AndroidView(
            modifier = modifier.background(Color.Black),
            factory = { context ->
                TextureView(context).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                            openBestCamera(context, this@apply, surface, width, height, frontCamera, stateHolder)
                        }
                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            runCatching { stateHolder.session?.close() }
                            runCatching { stateHolder.cameraDevice?.close() }
                            return true
                        }
                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                    }
                }
            },
        )
    }
}

@SuppressLint("MissingPermission")
private fun openBestCamera(
    context: Context,
    tv: TextureView,
    st: SurfaceTexture,
    viewW: Int,
    viewH: Int,
    frontCamera: Boolean,
    holder: Any,
) {
    runCatching {
        val mgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val desiredFacing = if (frontCamera) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val camId = mgr.cameraIdList.firstOrNull { id ->
            mgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == desiredFacing
        } ?: mgr.cameraIdList.firstOrNull() ?: return

        val chars = mgr.getCameraCharacteristics(camId)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(SurfaceTexture::class.java) ?: emptyArray()
        // Pick highest resolution up to 3840x2160 (4K)
        val best: Size = sizes
            .filter { it.width <= 3840 && it.height <= 2160 }
            .maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: Size(1920, 1080)

        st.setDefaultBufferSize(best.width, best.height)

        // Center-crop transform for full-bleed distortion-free preview
        if (viewW > 0 && viewH > 0) {
            val matrix = Matrix()
            val bufW = best.height.toFloat()
            val bufH = best.width.toFloat()
            val scale = maxOf(viewW / bufW, viewH / bufH)
            val sx = (bufW * scale) / viewW
            val sy = (bufH * scale) / viewH
            matrix.setScale(sx, sy, viewW / 2f, viewH / 2f)
            tv.post { tv.setTransform(matrix) }
        }

        val thread = HandlerThread("kruz-cam2").apply { start() }
        val handler = Handler(thread.looper)

        mgr.openCamera(
            camId,
            object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    runCatching {
                        val surf = Surface(st)
                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(surf)
                        }
                        @Suppress("DEPRECATION")
                        camera.createCaptureSession(
                            listOf(surf),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(session: CameraCaptureSession) {
                                    runCatching { session.setRepeatingRequest(req.build(), null, handler) }
                                }
                                override fun onConfigureFailed(session: CameraCaptureSession) {}
                            },
                            handler,
                        )
                    }
                }
                override fun onDisconnected(camera: CameraDevice) { runCatching { camera.close() } }
                override fun onError(camera: CameraDevice, error: Int) { runCatching { camera.close() } }
            },
            handler,
        )
    }
}
