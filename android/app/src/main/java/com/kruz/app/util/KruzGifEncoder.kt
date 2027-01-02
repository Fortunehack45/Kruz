package com.kruz.app.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure-Kotlin GIF89a + LZW animated emoji encoder (128x128 looping GIFs).
 * Supports Discord-style motion presets: static, bounce, spin, shake, wiggle, pulse, party.
 */
object KruzGifEncoder {
    val MOTION_PRESETS = listOf(
        "static" to "Static",
        "bounce" to "Bounce",
        "spin" to "Spin",
        "shake" to "Shake",
        "wiggle" to "Wiggle",
        "pulse" to "Pulse",
        "party" to "Party",
    )

    /** Returns (bytes, mimeType, isAnimated). */
    fun encodeMotionEmoji(source: Bitmap, preset: String): Triple<ByteArray, String, Boolean> {
        val size = 128
        val scaled = fitCenterSquare(source, size)
        val clean = preset.trim().lowercase()
        if (clean == "static" || clean.isBlank()) {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
            return Triple(out.toByteArray(), "image/png", false)
        }
        val frameCount = if (clean == "party") 12 else 12
        val delayCs = when (clean) {
            "shake" -> 4
            "party" -> 7
            "spin" -> 6
            else -> 6
        }
        val frames = ArrayList<Bitmap>(frameCount)
        for (i in 0 until frameCount) {
            val t = i.toFloat() / frameCount.toFloat()
            frames.add(renderFrame(scaled, size, clean, t))
        }
        val gifBytes = encodeAnimatedGif(frames, size, size, delayCs)
        frames.forEach { if (it !== scaled) it.recycle() }
        if (scaled !== source) scaled.recycle()
        return Triple(gifBytes, "image/gif", true)
    }

    /**
     * Memory-safe streaming GIF89a encoder with 2x2 Bayer ordered dithering.
     * Reuses a single pixel/index buffer so long (up to 10s) animated video stickers
     * stay well under 3 MB peak RAM.
     */
    fun encodeStreamingAnimatedGif(
        width: Int,
        height: Int,
        frameCount: Int,
        delayCs: Int,
        onProgress: ((Int) -> Unit)? = null,
        renderFrameAt: (Int) -> Bitmap?,
    ): ByteArray? {
        if (width <= 0 || height <= 0 || frameCount <= 0) return null
        val safeDelay = delayCs.coerceIn(2, 200)
        val out = ByteArrayOutputStream(64 * 1024)
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(out, width)
        writeShort(out, height)
        out.write(0xF7) // Global Color Table flag, 256 colors
        out.write(0)    // Background color index (transparent)
        out.write(0)    // Pixel aspect ratio

        val palette = IntArray(256)
        palette[0] = Color.TRANSPARENT
        var idx = 1
        for (r in 0..5) {
            for (g in 0..5) {
                for (b in 0..5) {
                    if (idx < 256) palette[idx++] = Color.rgb(r * 51, g * 51, b * 51)
                }
            }
        }
        while (idx < 256) {
            val v = ((idx - 217).coerceAtLeast(0) * 255) / 38
            palette[idx++] = Color.rgb(v, v, v)
        }
        for (c in palette) {
            out.write(Color.red(c))
            out.write(Color.green(c))
            out.write(Color.blue(c))
        }

        // Netscape 2.0 infinite loop extension
        out.write(0x21)
        out.write(0xFF)
        out.write(11)
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(3)
        out.write(1)
        writeShort(out, 0)
        out.write(0)

        val pixels = IntArray(width * height)
        val indexed = ByteArray(width * height)
        val bayer2x2 = floatArrayOf(0f, 2f, 3f, 1f)
        var writtenFrames = 0

        for (f in 0 until frameCount) {
            val frame = renderFrameAt(f)
            if (frame != null && !frame.isRecycled && frame.width == width && frame.height == height) {
                frame.getPixels(pixels, 0, width, 0, 0, width, height)
                var pi = 0
                for (y in 0 until height) {
                    val rowOff = (y and 1) * 2
                    for (x in 0 until width) {
                        val p = pixels[pi]
                        if (Color.alpha(p) < 96) {
                            indexed[pi] = 0
                        } else {
                            val d = (bayer2x2[rowOff + (x and 1)] - 1.5f) * 12f
                            val r = ((Color.red(p) + d + 25f) / 51f).toInt().coerceIn(0, 5)
                            val g = ((Color.green(p) + d + 25f) / 51f).toInt().coerceIn(0, 5)
                            val b = ((Color.blue(p) + d + 25f) / 51f).toInt().coerceIn(0, 5)
                            indexed[pi] = (1 + (r * 36) + (g * 6) + b).toByte()
                        }
                        pi++
                    }
                }

                out.write(0x21)
                out.write(0xF9)
                out.write(4)
                out.write(0x09) // disposal=2 (restore bg), transparent flag=1
                writeShort(out, safeDelay)
                out.write(0)
                out.write(0)

                out.write(0x2C)
                writeShort(out, 0)
                writeShort(out, 0)
                writeShort(out, width)
                writeShort(out, height)
                out.write(0)

                out.write(8)
                writeLzwSubBlocks(out, indexed, 8)
                out.write(0)
                writtenFrames++
            }
            onProgress?.invoke(((f + 1) * 100) / frameCount)
        }

        if (writtenFrames == 0) return null
        out.write(0x3B)
        return out.toByteArray()
    }

    private fun fitCenterSquare(src: Bitmap, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val scale = minOf(size.toFloat() / src.width.coerceAtLeast(1), size.toFloat() / src.height.coerceAtLeast(1)) * 0.88f
        val dw = src.width * scale
        val dh = src.height * scale
        val m = Matrix().apply {
            postScale(scale, scale)
            postTranslate((size - dw) / 2f, (size - dh) / 2f)
        }
        canvas.drawBitmap(src, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun renderFrame(base: Bitmap, size: Int, preset: String, t: Float): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cx = size / 2f
        val cy = size / 2f
        val rad = (t * 2.0 * PI).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.save()
        when (preset) {
            "bounce" -> {
                val dy = -abs(sin(rad)) * size * 0.14f
                val squash = if (abs(sin(rad)) < 0.2f) 1.06f else 0.96f
                canvas.translate(cx, cy + dy)
                canvas.scale(squash, 1f / squash)
                canvas.translate(-cx, -cy)
            }
            "spin" -> {
                canvas.rotate(t * 360f, cx, cy)
            }
            "shake" -> {
                val dx = sin(rad * 3f) * size * 0.08f
                val dy = cos(rad * 2f) * size * 0.03f
                canvas.translate(dx, dy)
            }
            "wiggle" -> {
                val deg = sin(rad) * 18f
                canvas.rotate(deg, cx, cy)
            }
            "pulse" -> {
                val s = 0.86f + 0.18f * (0.5f + 0.5f * sin(rad))
                canvas.scale(s, s, cx, cy)
            }
            "party" -> {
                val deg = sin(rad) * 14f
                val dy = -abs(sin(rad * 2f)) * size * 0.08f
                canvas.translate(cx, cy + dy)
                canvas.rotate(deg)
                canvas.translate(-cx, -cy)
                paint.colorFilter = ColorMatrixColorFilter(hueShiftMatrix(t * 360f))
            }
        }
        canvas.drawBitmap(base, 0f, 0f, paint)
        canvas.restore()
        return out
    }

    private fun hueShiftMatrix(degrees: Float): ColorMatrix {
        val a = Math.toRadians(degrees.toDouble())
        val cosA = cos(a).toFloat()
        val sinA = sin(a).toFloat()
        val cm = ColorMatrix(
            floatArrayOf(
                0.213f + cosA * 0.787f - sinA * 0.213f, 0.715f - cosA * 0.715f - sinA * 0.715f, 0.072f - cosA * 0.072f + sinA * 0.928f, 0f, 0f,
                0.213f - cosA * 0.213f + sinA * 0.143f, 0.715f + cosA * 0.285f + sinA * 0.140f, 0.072f - cosA * 0.072f - sinA * 0.283f, 0f, 0f,
                0.213f - cosA * 0.213f - sinA * 0.787f, 0.715f - cosA * 0.715f + sinA * 0.715f, 0.072f + cosA * 0.928f + sinA * 0.072f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        return cm
    }

    /**
     * Compact 256-color GIF89a encoder using a 3-3-2 RGB cube + index 0 reserved for transparency.
     */
    private fun encodeAnimatedGif(frames: List<Bitmap>, width: Int, height: Int, delayCs: Int): ByteArray {
        val out = ByteArrayOutputStream(32 * 1024)
        // Header
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(out, width)
        writeShort(out, height)
        out.write(0xF7) // Global Color Table flag (1), color res (7), sort (0), size (7 -> 256 colors)
        out.write(0)    // Background color index (transparent)
        out.write(0)    // Pixel aspect ratio

        // Global Color Table: index 0 = transparent, 1..255 = uniform 6x6x6 + grayscale fallback
        val palette = IntArray(256)
        palette[0] = Color.TRANSPARENT
        var idx = 1
        for (r in 0..5) {
            for (g in 0..5) {
                for (b in 0..5) {
                    if (idx < 256) {
                        palette[idx++] = Color.rgb(r * 51, g * 51, b * 51)
                    }
                }
            }
        }
        while (idx < 256) {
            val v = ((idx - 217).coerceAtLeast(0) * 255) / 38
            palette[idx++] = Color.rgb(v, v, v)
        }
        for (c in palette) {
            out.write(Color.red(c))
            out.write(Color.green(c))
            out.write(Color.blue(c))
        }

        // Netscape 2.0 infinite loop extension
        out.write(0x21)
        out.write(0xFF)
        out.write(11)
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(3)
        out.write(1)
        writeShort(out, 0) // loop forever
        out.write(0)

        val pixels = IntArray(width * height)
        val indexed = ByteArray(width * height)

        for (frame in frames) {
            frame.getPixels(pixels, 0, width, 0, 0, width, height)
            for (i in pixels.indices) {
                val p = pixels[i]
                if (Color.alpha(p) < 96) {
                    indexed[i] = 0
                } else {
                    val r = (Color.red(p) + 25) / 51
                    val g = (Color.green(p) + 25) / 51
                    val b = (Color.blue(p) + 25) / 51
                    indexed[i] = (1 + (r.coerceIn(0, 5) * 36) + (g.coerceIn(0, 5) * 6) + b.coerceIn(0, 5)).toByte()
                }
            }

            // Graphic Control Extension (dispose to background = 2, transparency = 1)
            out.write(0x21)
            out.write(0xF9)
            out.write(4)
            out.write(0x09) // disposal=2 (restore bg), transparent flag=1
            writeShort(out, delayCs)
            out.write(0) // transparent index 0
            out.write(0)

            // Image Descriptor
            out.write(0x2C)
            writeShort(out, 0)
            writeShort(out, 0)
            writeShort(out, width)
            writeShort(out, height)
            out.write(0) // no local color table

            // LZW Image Data (min code size = 8)
            out.write(8)
            writeLzwSubBlocks(out, indexed, 8)
            out.write(0) // block terminator
        }

        out.write(0x3B) // Trailer
        return out.toByteArray()
    }

    private fun writeShort(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v shr 8) and 0xFF)
    }

    private fun writeLzwSubBlocks(out: ByteArrayOutputStream, data: ByteArray, minCodeSize: Int) {
        val clearCode = 1 shl minCodeSize
        val endCode = clearCode + 1
        var codeSize = minCodeSize + 1
        var nextCode = endCode + 1
        val maxCode = 4096
        val table = IntArray(65536) { -1 }

        val block = ByteArray(255)
        var blockLen = 0
        var bitBuf = 0
        var bitCount = 0

        fun flushBlock() {
            if (blockLen > 0) {
                out.write(blockLen)
                out.write(block, 0, blockLen)
                blockLen = 0
            }
        }

        fun writeCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                block[blockLen++] = (bitBuf and 0xFF).toByte()
                if (blockLen == 255) flushBlock()
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        writeCode(clearCode)
        if (data.isNotEmpty()) {
            var prefix = data[0].toInt() and 0xFF
            for (i in 1 until data.size) {
                val ch = data[i].toInt() and 0xFF
                val key = ((prefix * 256) xor ch) and 0xFFFF
                val found = table[key]
                // Simple open-addressed collision-free check using packed encoding
                if (found != -1 && (found ushr 12) == ((prefix shl 8) or ch) and 0xFFFFF) {
                    prefix = found and 0xFFF
                } else {
                    writeCode(prefix)
                    if (nextCode < maxCode) {
                        val packed = (((prefix shl 8) or ch) and 0xFFFFF shl 12) or (nextCode and 0xFFF)
                        table[key] = packed
                        if (nextCode == (1 shl codeSize) && codeSize < 12) {
                            codeSize++
                        }
                        nextCode++
                    } else {
                        writeCode(clearCode)
                        java.util.Arrays.fill(table, -1)
                        nextCode = endCode + 1
                        codeSize = minCodeSize + 1
                    }
                    prefix = ch
                }
            }
            writeCode(prefix)
        }
        writeCode(endCode)
        if (bitCount > 0) {
            block[blockLen++] = (bitBuf and 0xFF).toByte()
        }
        flushBlock()
    }
}
