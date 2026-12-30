package com.kruz.app

import com.kruz.app.util.KruzQrEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KruzQrEncoderTest {
    private fun assertFinderAt(modules: Array<BooleanArray>, r0: Int, c0: Int) {
        for (r in 0 until 7) {
            for (c in 0 until 7) {
                val expected = r == 0 || r == 6 || c == 0 || c == 6 || (r in 2..4 && c in 2..4)
                assertEquals("Finder mismatch at (${r0 + r},${c0 + c})", expected, modules[r0 + r][c0 + c])
            }
        }
    }

    private fun assertQrInvariants(qr: KruzQrEncoder.QrMatrix, expectedVersion: Int, expectedSize: Int) {
        assertEquals(expectedVersion, qr.version)
        assertEquals(expectedSize, qr.size)
        assertFinderAt(qr.modules, 0, 0)
        assertFinderAt(qr.modules, 0, expectedSize - 7)
        assertFinderAt(qr.modules, expectedSize - 7, 0)

        for (i in 8..expectedSize - 9) {
            assertEquals(i % 2 == 0, qr.modules[6][i])
            assertEquals(i % 2 == 0, qr.modules[i][6])
        }
        assertTrue(qr.modules[expectedSize - 8][8])

        val tlRows = intArrayOf(8, 8, 8, 8, 8, 8, 8, 8, 7, 5, 4, 3, 2, 1, 0)
        val tlCols = intArrayOf(0, 1, 2, 3, 4, 5, 7, 8, 8, 8, 8, 8, 8, 8, 8)
        var word = 0
        for (i in 0 until 15) {
            word = (word shl 1) or if (qr.modules[tlRows[i]][tlCols[i]]) 1 else 0
            val mirror = if (i < 7) qr.modules[expectedSize - 1 - i][8] else qr.modules[8][expectedSize - 8 + (i - 7)]
            assertEquals(qr.modules[tlRows[i]][tlCols[i]], mirror)
        }
        assertTrue("Invalid format word 0x${word.toString(16)}", KruzQrEncoder.FORMAT_INFO_M.contains(word))

        var dark = 0
        for (row in qr.modules) for (cell in row) if (cell) dark++
        val density = dark.toDouble() / (expectedSize * expectedSize)
        assertTrue("Unexpected QR density $density", density in 0.35..0.65)
    }

    @Test
    fun encodesProfileUrlsWithIsoInvariants() {
        assertQrInvariants(KruzQrEncoder.encode("https://app.kruzsocial.xyz/u/fortune"), 3, 29)
        assertQrInvariants(KruzQrEncoder.encode("https://app.kruzsocial.xyz/u/therealadeoye_ng26"), 4, 33)
        assertQrInvariants(KruzQrEncoder.encode("kruz.app"), 1, 21)
    }

    @Test
    fun formatInfoMatchesIsoConstants() {
        assertEquals(0x5412, KruzQrEncoder.FORMAT_INFO_M[0])
        assertEquals(0x5125, KruzQrEncoder.FORMAT_INFO_M[1])
        assertEquals(0x5E7C, KruzQrEncoder.FORMAT_INFO_M[2])
        assertEquals(0x5B4B, KruzQrEncoder.FORMAT_INFO_M[3])
        assertEquals(0x45F9, KruzQrEncoder.FORMAT_INFO_M[4])
        assertEquals(0x40CE, KruzQrEncoder.FORMAT_INFO_M[5])
        assertEquals(0x4F97, KruzQrEncoder.FORMAT_INFO_M[6])
        assertEquals(0x4AA0, KruzQrEncoder.FORMAT_INFO_M[7])
    }

    @Test
    fun formatKruzPassIdIsDeterministic() {
        assertEquals("KRZ-B388EA86", KruzQrEncoder.formatKruzPassId("b388ea86-562a-4059-93e1-a396942860a1"))
        val a = KruzQrEncoder.formatKruzPassId("@Fortune")
        val b = KruzQrEncoder.formatKruzPassId("fortune")
        assertEquals(a, b)
        assertTrue(a.matches(Regex("^KRZ-[0-9A-F]{8}$")))
    }
}
