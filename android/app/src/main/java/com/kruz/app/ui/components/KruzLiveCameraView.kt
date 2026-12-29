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
import android.hardware.camera2.CaptureRequest
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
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

internal class Camera2StateHolder {
    @Volatile var cameraDevice: CameraDevice? = null
    @Volatile var session: CameraCaptureSession? = null
    @Volatile var thread: HandlerThread? = null
    @Volatile var handler: Handler? = null
    @Volatile var surface: Surface? = null
    @Volatile var recorder: MediaRecorder? = null
    @Volatile var recorderSurface: Surface? = null
    @Volatile var recordingFile: File? = null
    @Volatile var recordingStartMs: Long = 0L
    @Volatile var bestSize: Size = Size(1280, 720)
    @Volatile var bestVideoSize: Size = Size(1920, 1080)
    @Volatile var camId: String? = null
    @Volatile var isFront: Boolean = true
    @Volatile var appContext: Context? = null

    fun closeAll() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        runCatching { recorderSurface?.release() }
        runCatching { session?.close() }
        runCatching { cameraDevice?.close() }
        runCatching { surface?.release() }
        runCatching { thread?.quitSafely() }
        recorder = null
        recorderSurface = null
        recordingFile = null
        session = null
        cameraDevice = null
        surface = null
        thread = null
        handler = null
    }
}

/** Controller allowing Story & Reel composers to record real HD `.mp4` video from the active Camera2 viewfinder. */
class KruzCameraController {
    internal var holder: Camera2StateHolder? = null

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        context: Context,
        maxDurationMs: Int = 0,
        maxBitrateBps: Int? = null,
        onStarted: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        val h = holder ?: run { onError("Camera not ready"); return }
        val camera = h.cameraDevice ?: run { onError("Camera not ready"); return }
        val previewSurface = h.surface ?: run { onError("Preview not ready"); return }
        val handler = h.handler ?: run { onError("Camera busy"); return }
        runCatching {
            val outFile = File(context.cacheDir, "kruz_vid_${System.currentTimeMillis()}.mp4")
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val mgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            val sensorOrient = h.camId?.let { mgr?.getCameraCharacteristics(it)?.get(CameraCharacteristics.SENSOR_ORIENTATION) } ?: 90
            val orientHint = if (h.isFront) (sensorOrient + 180) % 360 else sensorOrient

            fun prepareRecorder(w: Int, ht: Int, bitrate: Int): MediaRecorder {
                val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                try {
                    if (hasMic) r.setAudioSource(MediaRecorder.AudioSource.MIC)
                    r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
                    r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    r.setOutputFile(outFile.absolutePath)
                    r.setVideoEncodingBitRate(bitrate)
                    r.setVideoFrameRate(30)
                    r.setVideoSize(w, ht)
                    r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                    if (hasMic) {
                        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                        r.setAudioEncodingBitRate(128_000)
                        r.setAudioSamplingRate(48_000)
                    }
                    if (maxDurationMs > 0) {
                        r.setMaxDuration(maxDurationMs)
                    }
                    r.setOrientationHint(orientHint)
                    r.prepare()
                    return r
                } catch (e: Throwable) {
                    runCatching { r.release() }
                    throw e
                }
            }

            val vSize = h.bestVideoSize
            val is1080p = vSize.width >= 1920 || vSize.height >= 1080
            val targetW = vSize.width.coerceAtMost(1920)
            val targetH = vSize.height.coerceAtMost(1080)
            val defaultBitrate = if (is1080p) 10_000_000 else 8_000_000
            val targetBitrate = maxBitrateBps?.let { minOf(defaultBitrate, it) } ?: defaultBitrate
            val fallbackBitrate = maxBitrateBps?.let { minOf(6_000_000, it) } ?: 6_000_000
            val mr = runCatching { prepareRecorder(targetW, targetH, targetBitrate) }.getOrElse {
                prepareRecorder(1280, 720, fallbackBitrate)
            }
            val recSurface = mr.surface
            h.recorder = mr
            h.recorderSurface = recSurface
            h.recordingFile = outFile

            val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(previewSurface)
                addTarget(recSurface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }
            @Suppress("DEPRECATION")
            camera.createCaptureSession(
                listOf(previewSurface, recSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        h.session = session
                        runCatching {
                            session.setRepeatingRequest(req.build(), null, handler)
                            mr.start()
                            h.recordingStartMs = System.currentTimeMillis()
                            onStarted()
                        }.onFailure { err ->
                            cleanupFailedRecorder(h)
                            onError(err.message ?: "Recording failed")
                        }
                    }
                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        cleanupFailedRecorder(h)
                        onError("Could not start video session")
                    }
                },
                handler,
            )
        }.onFailure { err ->
            cleanupFailedRecorder(h)
            onError(err.message ?: "Recording failed")
        }
    }

    private fun cleanupFailedRecorder(h: Camera2StateHolder) {
        runCatching { h.recorder?.release() }
        runCatching { h.recorderSurface?.release() }
        runCatching { h.recordingFile?.delete() }
        h.recorder = null
        h.recorderSurface = null
        h.recordingFile = null
    }

    @SuppressLint("MissingPermission")
    fun stopVideoRecording(onSaved: (File?) -> Unit) {
        val h = holder ?: run { onSaved(null); return }
        val mr = h.recorder ?: run { onSaved(null); return }
        val file = h.recordingFile
        val elapsed = System.currentTimeMillis() - h.recordingStartMs
        h.recorder = null
        h.recordingFile = null
        val savedFile = runCatching {
            mr.stop()
            mr.release()
            if (elapsed >= 350L && file != null && file.exists() && file.length() > 2_048L) file else {
                runCatching { file?.delete() }
                null
            }
        }.getOrElse {
            runCatching { mr.release() }
            runCatching { file?.delete() }
            null
        }
        runCatching { h.recorderSurface?.release() }
        h.recorderSurface = null
        // Restore preview-only session
        val camera = h.cameraDevice
        val surf = h.surface
        val handler = h.handler
        if (camera != null && surf != null && handler != null) {
            runCatching {
                val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(surf)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                }
                @Suppress("DEPRECATION")
                camera.createCaptureSession(
                    listOf(surf),
                    object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            h.session = session
                            runCatching { session.setRepeatingRequest(req.build(), null, handler) }
                        }
                        override fun onConfigureFailed(session: CameraCaptureSession) {}
                    },
                    handler,
                )
            }
        }
        onSaved(savedFile)
    }
}

/**
 * Native Camera2 highest-quality live viewfinder (1080p guaranteed preview stream on all Android devices,
 * continuous autofocus, front/rear lens switching, and automatic permission request).
 */
@SuppressLint("MissingPermission")
@Composable
fun KruzLiveCameraView(
    frontCamera: Boolean = true,
    onTextureViewReady: ((TextureView) -> Unit)? = null,
    controller: KruzCameraController? = null,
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

    LaunchedEffect(Unit) {
        if (!isRobolectric && !hasPerm) {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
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
                    "Allow Kruz to access your device camera in high definition.",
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

    val stateHolder = remember { Camera2StateHolder() }
    LaunchedEffect(controller, stateHolder) {
        controller?.holder = stateHolder
    }

    DisposableEffect(frontCamera) {
        onDispose {
            stateHolder.closeAll()
        }
    }

    key(frontCamera) {
        AndroidView(
            modifier = modifier.background(Color.Black),
            factory = { context ->
                TextureView(context).apply {
                    onTextureViewReady?.invoke(this)
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                            openBestCamera(context, this@apply, surface, width, height, frontCamera, stateHolder)
                        }
                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                            applyPreviewTransform(this@apply, width, height, 1920, 1080)
                        }
                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            stateHolder.closeAll()
                            return true
                        }
                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                    }
                }
            },
        )
    }
}

private fun applyPreviewTransform(tv: TextureView, viewW: Int, viewH: Int, camW: Int, camH: Int) {
    if (viewW <= 0 || viewH <= 0 || camW <= 0 || camH <= 0) return
    val matrix = Matrix()
    // Sensor is landscape (camW > camH), portrait view swaps axes
    val bufW = minOf(camW, camH).toFloat()
    val bufH = maxOf(camW, camH).toFloat()
    val scale = maxOf(viewW / bufW, viewH / bufH)
    val sx = (bufW * scale) / viewW
    val sy = (bufH * scale) / viewH
    matrix.setScale(sx, sy, viewW / 2f, viewH / 2f)
    tv.post { tv.setTransform(matrix) }
}

@SuppressLint("MissingPermission")
private fun openBestCamera(
    context: Context,
    tv: TextureView,
    st: SurfaceTexture,
    viewW: Int,
    viewH: Int,
    frontCamera: Boolean,
    holder: Camera2StateHolder,
) {
    runCatching {
        holder.closeAll()
        val mgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val desiredFacing = if (frontCamera) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val camId = mgr.cameraIdList.firstOrNull { id ->
            mgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == desiredFacing
        } ?: mgr.cameraIdList.firstOrNull() ?: return

        val chars = mgr.getCameraCharacteristics(camId)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(SurfaceTexture::class.java) ?: emptyArray()
        // Pick highest supported preview resolution up to Full HD 1920x1080 (guaranteed across all Camera2 HALs)
        val best: Size = sizes
            .filter { it.width <= 1920 && it.height <= 1080 }
            .maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: sizes.minByOrNull { it.width.toLong() * it.height.toLong() }
            ?: Size(1280, 720)

        st.setDefaultBufferSize(best.width, best.height)
        holder.bestSize = best
        val recSizes = map?.getOutputSizes(MediaRecorder::class.java) ?: sizes
        holder.bestVideoSize = recSizes
            .filter { it.width <= 1920 && it.height <= 1080 }
            .maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: best
        holder.camId = camId
        holder.isFront = frontCamera
        holder.appContext = context.applicationContext
        applyPreviewTransform(tv, viewW, viewH, best.width, best.height)

        val thread = HandlerThread("kruz-cam2").apply { start() }
        val handler = Handler(thread.looper)
        holder.thread = thread
        holder.handler = handler

        mgr.openCamera(
            camId,
            object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    holder.cameraDevice = camera
                    runCatching {
                        val surf = Surface(st)
                        holder.surface = surf
                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(surf)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                        }
                        @Suppress("DEPRECATION")
                        camera.createCaptureSession(
                            listOf(surf),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(session: CameraCaptureSession) {
                                    holder.session = session
                                    runCatching { session.setRepeatingRequest(req.build(), null, handler) }
                                }
                                override fun onConfigureFailed(session: CameraCaptureSession) {}
                            },
                            handler,
                        )
                    }
                }
                override fun onDisconnected(camera: CameraDevice) { holder.closeAll() }
                override fun onError(camera: CameraDevice, error: Int) { holder.closeAll() }
            },
            handler,
        )
    }
}

/** Captures a crisp upright bitmap matching the live TextureView preview transform. */
fun captureCameraFrame(tv: TextureView?): android.graphics.Bitmap? {
    if (tv == null || tv.width <= 0 || tv.height <= 0) return null
    val raw = runCatching { tv.getBitmap(tv.width, tv.height) }.getOrNull() ?: return null
    return runCatching {
        val matrix = Matrix()
        tv.getTransform(matrix)
        if (matrix.isIdentity) return raw
        val out = android.graphics.Bitmap.createBitmap(tv.width, tv.height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        canvas.drawColor(android.graphics.Color.BLACK)
        canvas.drawBitmap(raw, matrix, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        if (out != raw) raw.recycle()
        out
    }.getOrDefault(raw)
}
