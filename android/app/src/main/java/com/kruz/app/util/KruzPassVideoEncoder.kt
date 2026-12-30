package com.kruz.app.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Hardware-safe H.264 MP4 encoder for Kruz Pass animated exports.
 *
 * Uses a 16-pixel-aligned HD resolution (`1088x1488`, fallback `784x1072`) with an
 * EGL14/GLES20 `COLOR_FormatSurface` input path so hardware encoders handle YUV color
 * conversion, stride alignment, and chroma padding internally (avoiding scanline shear
 * and green chroma corruption). Falls back cleanly to `MediaCodec.getInputImage()`
 * plane-stride-aware BT.709 YUV420 encoding if EGL surface setup fails.
 */
object KruzPassVideoEncoder {
    const val HD_VIDEO_WIDTH = 1088
    const val HD_VIDEO_HEIGHT = 1488
    const val FALLBACK_VIDEO_WIDTH = 784
    const val FALLBACK_VIDEO_HEIGHT = 1072
    const val HD_VIDEO_BITRATE = 10_000_000
    const val FALLBACK_VIDEO_BITRATE = 6_000_000

    private const val EGL_RECORDABLE_ANDROID = 0x3142
    private const val MAX_EOS_EMPTY_RETRIES = 250
    private const val MIN_OUTPUT_BYTES = 2048L

    private const val VERTEX_SHADER =
        "attribute vec4 aPos;\n" +
            "attribute vec2 aTex;\n" +
            "varying vec2 vTex;\n" +
            "void main() {\n" +
            "  gl_Position = aPos;\n" +
            "  vTex = aTex;\n" +
            "}\n"

    private const val FRAGMENT_SHADER =
        "precision mediump float;\n" +
            "varying vec2 vTex;\n" +
            "uniform sampler2D uTex;\n" +
            "void main() {\n" +
            "  gl_FragColor = texture2D(uTex, vTex);\n" +
            "}\n"

    // Full-screen strip mapping Android Bitmap top-left (0,0) upright to GL NDC (-1,1)
    private val QUAD_VERTS = floatArrayOf(
        -1f, -1f, 0f, 1f,
        1f, -1f, 1f, 1f,
        -1f, 1f, 0f, 0f,
        1f, 1f, 1f, 0f,
    )

    fun encodeMp4(
        outFile: File,
        fps: Int,
        totalFrames: Int,
        drawFrame: (canvas: Canvas, width: Int, height: Int, frameIndex: Int) -> Unit,
    ): Boolean {
        val attempts = listOf(
            Triple(HD_VIDEO_WIDTH, HD_VIDEO_HEIGHT, HD_VIDEO_BITRATE),
            Triple(FALLBACK_VIDEO_WIDTH, FALLBACK_VIDEO_HEIGHT, FALLBACK_VIDEO_BITRATE),
        )
        for ((w, h, bitrate) in attempts) {
            if (outFile.exists()) outFile.delete()
            val eglOk = runCatching {
                encodeWithEglSurface(outFile, w, h, bitrate, fps, totalFrames, drawFrame)
            }.getOrDefault(false)
            if (eglOk && outFile.exists() && outFile.length() > MIN_OUTPUT_BYTES) {
                return true
            }

            if (outFile.exists()) outFile.delete()
            val yuvOk = runCatching {
                encodeWithInputImageYuv(outFile, w, h, bitrate, fps, totalFrames, drawFrame)
            }.getOrDefault(false)
            if (yuvOk && outFile.exists() && outFile.length() > MIN_OUTPUT_BYTES) {
                return true
            }
        }
        if (outFile.exists()) outFile.delete()
        return false
    }

    private fun encodeWithEglSurface(
        outFile: File,
        width: Int,
        height: Int,
        bitrate: Int,
        fps: Int,
        totalFrames: Int,
        drawFrame: (canvas: Canvas, width: Int, height: Int, frameIndex: Int) -> Unit,
    ): Boolean {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var inputSurface: Surface? = null
        var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        var muxer: MediaMuxer? = null
        var trackIndex = -1
        var muxerStarted = false
        var framesWritten = 0
        var program = 0
        var texId = 0
        var bmp: Bitmap? = null
        val bufferInfo = MediaCodec.BufferInfo()

        return try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = codec.createInputSurface()
            codec.start()

            // Initialize EGL14 recordable context bound to MediaCodec input Surface
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, configs.size, numConfigs, 0) ||
                numConfigs[0] <= 0 || configs[0] == null
            ) {
                return false
            }
            val config = configs[0]!!
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return false

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, inputSurface, surfaceAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return false
            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return false

            program = createQuadProgram()
            if (program == 0) return false
            val aPosLoc = GLES20.glGetAttribLocation(program, "aPos")
            val aTexLoc = GLES20.glGetAttribLocation(program, "aTex")
            val uTexLoc = GLES20.glGetUniformLocation(program, "uTex")

            val quadBuf: FloatBuffer = ByteBuffer
                .allocateDirect(QUAD_VERTS.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(QUAD_VERTS)
                    position(0)
                }

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            texId = textures[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val drain: (Boolean) -> Unit = { endOfStream ->
                var emptyRetries = 0
                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            emptyRetries += 1
                            if (emptyRetries >= MAX_EOS_EMPTY_RETRIES) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("format changed twice")
                            trackIndex = muxer!!.addTrack(codec.outputFormat)
                            muxer!!.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            emptyRetries = 0
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null) {
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                    bufferInfo.size = 0
                                }
                                if (bufferInfo.size > 0 && muxerStarted) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    muxer!!.writeSampleData(trackIndex, outBuf, bufferInfo)
                                    framesWritten += 1
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            GLES20.glUseProgram(program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glUniform1i(uTexLoc, 0)
            GLES20.glViewport(0, 0, width, height)

            quadBuf.position(0)
            GLES20.glEnableVertexAttribArray(aPosLoc)
            GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)

            quadBuf.position(2)
            GLES20.glEnableVertexAttribArray(aTexLoc)
            GLES20.glVertexAttribPointer(aTexLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)

            for (i in 0 until totalFrames) {
                drain(false)

                bmp.eraseColor(0xFF0B0B0E.toInt())
                drawFrame(canvas, width, height, i)

                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
                if (i == 0) {
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
                } else {
                    GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bmp)
                }

                GLES20.glClearColor(0.043f, 0.043f, 0.055f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                val ptsNs = i.toLong() * 1_000_000_000L / fps.toLong()
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            }

            codec.signalEndOfInputStream()
            drain(true)

            muxerStarted && framesWritten > 0 && outFile.exists() && outFile.length() > MIN_OUTPUT_BYTES
        } finally {
            runCatching {
                if (texId != 0) GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
            }
            runCatching {
                if (program != 0) GLES20.glDeleteProgram(program)
            }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                runCatching {
                    EGL14.eglMakeCurrent(
                        eglDisplay,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT,
                    )
                }
                if (eglSurface != EGL14.EGL_NO_SURFACE) {
                    runCatching { EGL14.eglDestroySurface(eglDisplay, eglSurface) }
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    runCatching { EGL14.eglDestroyContext(eglDisplay, eglContext) }
                }
                runCatching { EGL14.eglReleaseThread() }
                runCatching { EGL14.eglTerminate(eglDisplay) }
            }
            runCatching { inputSurface?.release() }
            runCatching { bmp?.recycle() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun encodeWithInputImageYuv(
        outFile: File,
        width: Int,
        height: Int,
        bitrate: Int,
        fps: Int,
        totalFrames: Int,
        drawFrame: (canvas: Canvas, width: Int, height: Int, frameIndex: Int) -> Unit,
    ): Boolean {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var muxer: MediaMuxer? = null
        var trackIndex = -1
        var muxerStarted = false
        var framesWritten = 0
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val argb = IntArray(width * height)
        val bufferInfo = MediaCodec.BufferInfo()

        return try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val inputFormat = runCatching { codec.inputFormat }.getOrNull()
            val fmtStride = if (inputFormat != null && inputFormat.containsKey(MediaFormat.KEY_STRIDE)) {
                inputFormat.getInteger(MediaFormat.KEY_STRIDE)
            } else width
            val fmtSliceH = if (inputFormat != null && inputFormat.containsKey(MediaFormat.KEY_SLICE_HEIGHT)) {
                inputFormat.getInteger(MediaFormat.KEY_SLICE_HEIGHT)
            } else height

            val drain: (Boolean) -> Unit = { endOfStream ->
                var emptyRetries = 0
                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            emptyRetries += 1
                            if (emptyRetries >= MAX_EOS_EMPTY_RETRIES) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("format changed twice")
                            trackIndex = muxer!!.addTrack(codec.outputFormat)
                            muxer!!.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            emptyRetries = 0
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null) {
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                    bufferInfo.size = 0
                                }
                                if (bufferInfo.size > 0 && muxerStarted) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    muxer!!.writeSampleData(trackIndex, outBuf, bufferInfo)
                                    framesWritten += 1
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            val baseQueueSize = maxOf(width * height * 3 / 2, fmtStride * fmtSliceH * 3 / 2)

            for (i in 0 until totalFrames) {
                bmp.eraseColor(0xFF0B0B0E.toInt())
                drawFrame(canvas, width, height, i)
                bmp.getPixels(argb, 0, width, 0, 0, width, height)

                val inIdx = codec.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val image = codec.getInputImage(inIdx)
                    if (image != null) {
                        val bufferCap = image.planes[0].buffer.limit()
                        fillImageYuv420Bt709(image, argb, width, height)
                        image.close()
                        val queueSize = if (bufferCap >= width * height * 3 / 2) {
                            minOf(bufferCap, baseQueueSize)
                        } else {
                            width * height * 3 / 2
                        }
                        val ptsUs = i.toLong() * 1_000_000L / fps.toLong()
                        codec.queueInputBuffer(inIdx, 0, queueSize, ptsUs, 0)
                    } else {
                        codec.queueInputBuffer(inIdx, 0, 0, i.toLong() * 1_000_000L / fps.toLong(), 0)
                    }
                }
                drain(false)
            }

            val eosIdx = codec.dequeueInputBuffer(10_000L)
            if (eosIdx >= 0) {
                codec.queueInputBuffer(
                    eosIdx,
                    0,
                    0,
                    totalFrames.toLong() * 1_000_000L / fps.toLong(),
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                )
            }
            drain(true)

            muxerStarted && framesWritten > 0 && outFile.exists() && outFile.length() > MIN_OUTPUT_BYTES
        } finally {
            bmp.recycle()
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun fillImageYuv420Bt709(
        image: android.media.Image,
        argb: IntArray,
        width: Int,
        height: Int,
    ) {
        val planes = image.planes
        if (planes.size < 3) return
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        // Full-res luma plane (BT.709 limited range: 16..235)
        for (y in 0 until height) {
            val rowOff = y * yRowStride
            val srcOff = y * width
            for (x in 0 until width) {
                val c = argb[srcOff + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val yVal = (((47 * r + 157 * g + 16 * b + 128) shr 8) + 16).coerceIn(16, 235)
                val dst = rowOff + x * yPixelStride
                if (dst in 0 until yBuf.limit()) {
                    yBuf.put(dst, yVal.toByte())
                }
            }
        }

        // Subsampled 4:2:0 chroma planes using 2x2 box averaging (BT.709 limited range: 16..240)
        val halfH = height / 2
        val halfW = width / 2
        for (cy in 0 until halfH) {
            val sy = cy * 2
            val uRowOff = cy * uRowStride
            val vRowOff = cy * vRowStride
            for (cx in 0 until halfW) {
                val sx = cx * 2
                val c00 = argb[sy * width + sx]
                val c01 = argb[sy * width + sx + 1]
                val c10 = argb[(sy + 1) * width + sx]
                val c11 = argb[(sy + 1) * width + sx + 1]

                val r = (((c00 shr 16) and 0xFF) + ((c01 shr 16) and 0xFF) + ((c10 shr 16) and 0xFF) + ((c11 shr 16) and 0xFF) + 2) shr 2
                val g = (((c00 shr 8) and 0xFF) + ((c01 shr 8) and 0xFF) + ((c10 shr 8) and 0xFF) + ((c11 shr 8) and 0xFF) + 2) shr 2
                val b = ((c00 and 0xFF) + (c01 and 0xFF) + (c10 and 0xFF) + (c11 and 0xFF) + 2) shr 2

                val uVal = (((-26 * r - 87 * g + 112 * b + 128) shr 8) + 128).coerceIn(16, 240)
                val vVal = (((112 * r - 102 * g - 10 * b + 128) shr 8) + 128).coerceIn(16, 240)

                val uDst = uRowOff + cx * uPixelStride
                val vDst = vRowOff + cx * vPixelStride
                if (uDst in 0 until uBuf.limit()) {
                    uBuf.put(uDst, uVal.toByte())
                }
                if (vDst in 0 until vBuf.limit()) {
                    vBuf.put(vDst, vVal.toByte())
                }
            }
        }
    }

    private fun createQuadProgram(): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        if (fs == 0) {
            GLES20.glDeleteShader(vs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        if (prog == 0) {
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            return 0
        }
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}
