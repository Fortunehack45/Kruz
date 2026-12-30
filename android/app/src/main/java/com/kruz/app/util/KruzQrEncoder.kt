package com.kruz.app.util

/**
 * Pure zero-dependency ISO/IEC 18004 Byte-mode QR Code encoder (Versions 1–6, ECC Level M).
 * Matches `web/src/utils/qrCode.ts` identically for scannable Kruz Pass QR codes.
 */
object KruzQrEncoder {
    data class QrMatrix(
        val version: Int,
        val size: Int,
        val modules: Array<BooleanArray>,
    )

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataBytes: Int,
        val ecPerBlock: Int,
        val blocks: Int,
        val alignmentCenters: IntArray,
    )

    private val VERSION_SPECS = arrayOf(
        VersionSpec(1, 21, 16, 10, 1, intArrayOf()),
        VersionSpec(2, 25, 28, 16, 1, intArrayOf(6, 18)),
        VersionSpec(3, 29, 44, 26, 1, intArrayOf(6, 22)),
        VersionSpec(4, 33, 64, 18, 2, intArrayOf(6, 26)),
        VersionSpec(5, 37, 86, 24, 2, intArrayOf(6, 30)),
        VersionSpec(6, 41, 108, 16, 4, intArrayOf(6, 34)),
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11d
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    val FORMAT_INFO_M: IntArray = IntArray(8) { mask -> encodeFormatInfoBits(mask) }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            val factor = GF_EXP[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], factor)
            }
            poly = next
        }
        return poly
    }

    private fun rsComputeEcc(data: IntArray, ecCount: Int): IntArray {
        val gen = rsGeneratorPoly(ecCount)
        val rem = IntArray(ecCount)
        for (i in data.indices) {
            val factor = data[i] xor rem[0]
            for (k in 0 until ecCount - 1) rem[k] = rem[k + 1]
            rem[ecCount - 1] = 0
            for (j in 0 until ecCount) {
                rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return rem
    }

    private fun encodeFormatInfoBits(mask: Int): Int {
        val data = mask and 0x07 // ECC Level M = 0b00
        var bits = data shl 10
        val gen = 0x537
        for (i in 14 downTo 10) {
            if (((bits shr i) and 1) != 0) {
                bits = bits xor (gen shl (i - 10))
            }
        }
        return ((data shl 10) or bits) xor 0x5412
    }

    private fun selectVersion(byteLength: Int): VersionSpec {
        for (spec in VERSION_SPECS) {
            if (byteLength + 2 <= spec.dataBytes) return spec
        }
        error("QR payload too long ($byteLength bytes; max 106 bytes for Version 6 ECC M)")
    }

    private fun encodeDataCodewords(bytes: ByteArray, spec: VersionSpec): IntArray {
        val totalBits = spec.dataBytes * 8
        val bitBuf = ArrayList<Int>(totalBits)
        fun pushBits(value: Int, len: Int) {
            for (i in len - 1 downTo 0) {
                bitBuf.add((value shr i) and 1)
            }
        }

        pushBits(0b0100, 4) // Byte mode
        pushBits(bytes.size, 8)
        for (b in bytes) pushBits(b.toInt() and 0xFF, 8)

        val terminatorLen = minOf(4, totalBits - bitBuf.size)
        repeat(terminatorLen) { bitBuf.add(0) }
        while (bitBuf.size % 8 != 0) bitBuf.add(0)

        val out = IntArray(spec.dataBytes)
        val byteCount = bitBuf.size / 8
        for (i in 0 until byteCount) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or bitBuf[i * 8 + b]
            }
            out[i] = v
        }
        val pads = intArrayOf(0xEC, 0x11)
        for (i in byteCount until spec.dataBytes) {
            out[i] = pads[(i - byteCount) and 1]
        }
        return out
    }

    private fun buildFinalCodewords(data: IntArray, spec: VersionSpec): IntArray {
        val blockLen = spec.dataBytes / spec.blocks
        val dataBlocks = Array(spec.blocks) { b ->
            data.copyOfRange(b * blockLen, (b + 1) * blockLen)
        }
        val ecBlocks = Array(spec.blocks) { b ->
            rsComputeEcc(dataBlocks[b], spec.ecPerBlock)
        }
        val out = IntArray(spec.dataBytes + spec.blocks * spec.ecPerBlock)
        var pos = 0
        for (i in 0 until blockLen) {
            for (b in 0 until spec.blocks) out[pos++] = dataBlocks[b][i]
        }
        for (i in 0 until spec.ecPerBlock) {
            for (b in 0 until spec.blocks) out[pos++] = ecBlocks[b][i]
        }
        return out
    }

    private fun maskMatches(mask: Int, r: Int, c: Int): Boolean = when (mask) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> ((r / 2) + (c / 3)) % 2 == 0
        5 -> ((r * c) % 2) + ((r * c) % 3) == 0
        6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        else -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
    }

    private fun writeFormatInfo(modules: Array<BooleanArray>, size: Int, mask: Int) {
        val fmt = FORMAT_INFO_M[mask]
        val tlRows = intArrayOf(8, 8, 8, 8, 8, 8, 8, 8, 7, 5, 4, 3, 2, 1, 0)
        val tlCols = intArrayOf(0, 1, 2, 3, 4, 5, 7, 8, 8, 8, 8, 8, 8, 8, 8)
        for (i in 0 until 15) {
            val bit = ((fmt shr (14 - i)) and 1) == 1
            modules[tlRows[i]][tlCols[i]] = bit
            if (i < 7) {
                modules[size - 1 - i][8] = bit
            } else {
                modules[8][size - 8 + (i - 7)] = bit
            }
        }
    }

    private fun penaltyScore(modules: Array<BooleanArray>, size: Int): Int {
        var score = 0
        for (r in 0 until size) {
            var runColor = modules[r][0]
            var runLen = 1
            for (c in 1 until size) {
                if (modules[r][c] == runColor) runLen++ else {
                    if (runLen >= 5) score += 3 + (runLen - 5)
                    runColor = modules[r][c]
                    runLen = 1
                }
            }
            if (runLen >= 5) score += 3 + (runLen - 5)
        }
        for (c in 0 until size) {
            var runColor = modules[0][c]
            var runLen = 1
            for (r in 1 until size) {
                if (modules[r][c] == runColor) runLen++ else {
                    if (runLen >= 5) score += 3 + (runLen - 5)
                    runColor = modules[r][c]
                    runLen = 1
                }
            }
            if (runLen >= 5) score += 3 + (runLen - 5)
        }
        for (r in 0 until size - 1) {
            for (c in 0 until size - 1) {
                val v = modules[r][c]
                if (v == modules[r][c + 1] && v == modules[r + 1][c] && v == modules[r + 1][c + 1]) {
                    score += 3
                }
            }
        }
        val patA = intArrayOf(1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0)
        val patB = intArrayOf(0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1)
        fun matchAt(line: BooleanArray, start: Int, pat: IntArray): Boolean {
            for (i in pat.indices) {
                if ((if (line[start + i]) 1 else 0) != pat[i]) return false
            }
            return true
        }
        for (r in 0 until size) {
            for (c in 0..size - 11) {
                if (matchAt(modules[r], c, patA) || matchAt(modules[r], c, patB)) score += 40
            }
        }
        val colBuf = BooleanArray(size)
        for (c in 0 until size) {
            for (r in 0 until size) colBuf[r] = modules[r][c]
            for (r in 0..size - 11) {
                if (matchAt(colBuf, r, patA) || matchAt(colBuf, r, patB)) score += 40
            }
        }
        var dark = 0
        for (r in 0 until size) for (c in 0 until size) if (modules[r][c]) dark++
        val pct = (dark * 100.0) / (size * size)
        val k = (kotlin.math.abs(pct - 50.0) / 5.0).toInt()
        score += k * 10
        return score
    }

    fun encode(text: String): QrMatrix {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val spec = selectVersion(bytes.size)
        val data = encodeDataCodewords(bytes, spec)
        val codewords = buildFinalCodewords(data, spec)
        val size = spec.size
        val base = Array(size) { BooleanArray(size) }
        val isFunc = Array(size) { BooleanArray(size) }

        fun setFunc(r: Int, c: Int, dark: Boolean) {
            if (r !in 0 until size || c !in 0 until size) return
            base[r][c] = dark
            isFunc[r][c] = true
        }

        val finderOrigins = arrayOf(0 to 0, 0 to (size - 7), (size - 7) to 0)
        for ((or, oc) in finderOrigins) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = or + dr
                    val c = oc + dc
                    if (r !in 0 until size || c !in 0 until size) continue
                    val inside = dr in 0..6 && dc in 0..6
                    val ring = inside && (dr == 0 || dr == 6 || dc == 0 || dc == 6 || (dr in 2..4 && dc in 2..4))
                    setFunc(r, c, ring)
                }
            }
        }
        for (i in 8..size - 9) {
            val dark = i % 2 == 0
            setFunc(6, i, dark)
            setFunc(i, 6, dark)
        }
        val centers = spec.alignmentCenters
        for (i in centers.indices) {
            for (j in centers.indices) {
                val isCorner = (i == 0 && j == 0) ||
                    (i == 0 && j == centers.lastIndex) ||
                    (i == centers.lastIndex && j == 0)
                if (isCorner) continue
                val cr = centers[i]
                val cc = centers[j]
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc))
                        setFunc(cr + dr, cc + dc, dist == 2 || dist == 0)
                    }
                }
            }
        }
        for (i in 0..8) {
            if (!isFunc[8][i]) setFunc(8, i, false)
            if (!isFunc[i][8]) setFunc(i, 8, false)
        }
        for (i in size - 8 until size) if (!isFunc[8][i]) setFunc(8, i, false)
        for (i in size - 7 until size) if (!isFunc[i][8]) setFunc(i, 8, false)
        setFunc(size - 8, 8, true)

        val totalDataBits = codewords.size * 8
        var bitIdx = 0
        var upward = true
        var rightCol = size - 1
        while (rightCol > 0) {
            if (rightCol == 6) rightCol = 5
            for (step in 0 until size) {
                val r = if (upward) size - 1 - step else step
                for (dx in 0..1) {
                    val c = rightCol - dx
                    if (isFunc[r][c]) continue
                    val bit = if (bitIdx < totalDataBits) {
                        ((codewords[bitIdx shr 3] shr (7 - (bitIdx and 7))) and 1) == 1
                    } else false
                    base[r][c] = bit
                    bitIdx++
                }
            }
            upward = !upward
            rightCol -= 2
        }

        var bestScore = Int.MAX_VALUE
        var bestModules = base
        for (mask in 0 until 8) {
            val cand = Array(size) { r -> base[r].copyOf() }
            for (r in 0 until size) {
                for (c in 0 until size) {
                    if (!isFunc[r][c] && maskMatches(mask, r, c)) {
                        cand[r][c] = !cand[r][c]
                    }
                }
            }
            writeFormatInfo(cand, size, mask)
            val sc = penaltyScore(cand, size)
            if (sc < bestScore) {
                bestScore = sc
                bestModules = cand
            }
        }
        return QrMatrix(spec.version, size, bestModules)
    }

    /** Deterministic tabular Pass ID (`KRZ-XXXXXXXX`) matching Web and iOS. */
    fun formatKruzPassId(idOrHandle: String): String {
        val clean = idOrHandle.ifBlank { "kruz" }.trim().removePrefix("@")
        val hexOnly = clean.replace(Regex("[^a-fA-F0-9]"), "")
        if (clean.contains("-") && hexOnly.length >= 8) {
            return "KRZ-${hexOnly.take(8).uppercase()}"
        }
        var h: UInt = 2166136261u
        for (ch in clean.lowercase()) {
            h = (h xor ch.code.toUInt()) * 16777619u
        }
        return "KRZ-${h.toString(16).uppercase().padStart(8, '0').take(8)}"
    }
}
