package com.kruz.app

import com.kruz.app.media.injectFmp4SidxIfMissing
import com.kruz.app.media.requiresWebAudioFallback
import com.kruz.app.media.resolveReplayDurationMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class KruzSpaceReplayTest {

    @Test
    fun detectsOpusInFragmentedMp4Header() {
        // Real signature observed in live Space recording "Holla": ftyp isom/vp09 + stsd Opus + dOps
        val header = buildString {
            append("\u0000\u0000\u0000\u0020ftypisom\u0000\u0000\u0002\u0000isomiso6iso2vp09mp41")
            append("\u0000\u0000\u0000\u0020stsd\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0001")
            append("Opus")
            append("\u0000\u0000\u0000\u0013dOps")
        }.toByteArray(Charsets.ISO_8859_1)

        assertTrue(
            requiresWebAudioFallback(
                header,
                "https://zdtajtdueppkadhjqvgb.supabase.co/storage/v1/object/public/kruz-media/user/spaces/holla.m4a",
            ),
        )
    }

    @Test
    fun detectsWebmEbmlOggAndExtensionFallbacks() {
        val ebml = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x01, 0x00, 0x00, 0x00)
        assertTrue(requiresWebAudioFallback(ebml, "https://example.com/audio.m4a"))

        val ogg = "OggS\u0000\u0002\u0000\u0000\u0000\u0000OpusHead".toByteArray(Charsets.ISO_8859_1)
        assertTrue(requiresWebAudioFallback(ogg, "https://example.com/audio.bin"))

        assertTrue(requiresWebAudioFallback(ByteArray(0), "https://example.com/space.webm?token=abc"))
        assertTrue(requiresWebAudioFallback(ByteArray(0), "https://example.com/space.ogg"))
    }

    @Test
    fun keepsNativeMediaPlayerForStandardAacMp4() {
        val aacHeader = "    ftypM4A     M4A mp42isom    stsd    mp4a    esds"
            .toByteArray(Charsets.ISO_8859_1)
        assertFalse(requiresWebAudioFallback(aacHeader, "https://example.com/space.m4a"))
    }

    @Test
    fun preservesServerDurationWhenContainerReportsZeroOrOneSecond() {
        assertEquals(23_000L, resolveReplayDurationMs(0L, 23))
        assertEquals(23_000L, resolveReplayDurationMs(1_000L, 23))
        assertEquals(25_000L, resolveReplayDurationMs(25_000L, 23))
        assertEquals(0L, resolveReplayDurationMs(-500L, null))
    }

    private fun box(type: String, vararg children: ByteArray): ByteArray {
        val payloadLen = children.sumOf { it.size }
        val bb = ByteBuffer.allocate(8 + payloadLen)
        bb.putInt(8 + payloadLen)
        bb.put(type.toByteArray(Charsets.ISO_8859_1))
        for (c in children) bb.put(c)
        return bb.array()
    }

    @Test
    fun synthesizesSidxBoxForFragmentedMp4WithoutSidx() {
        val ftyp = box("ftyp", ByteArray(8))
        val tkhdPayload = ByteBuffer.allocate(24).apply {
            putInt(0) // v0 + flags
            putInt(0); putInt(0) // create/mod
            putInt(1) // track_id = 1
        }.array()
        val mdhdPayload = ByteBuffer.allocate(20).apply {
            putInt(0)
            putInt(0); putInt(0)
            putInt(48_000) // timescale = 48000
        }.array()
        val moov = box("moov", box("trak", box("tkhd", tkhdPayload), box("mdia", box("mdhd", mdhdPayload))))

        fun frag(tfdt: Int, mdatLen: Int, trunSampleDur: Int): ByteArray {
            val tfhd = box("tfhd", ByteBuffer.allocate(8).putInt(0x020020).putInt(1).array())
            val tfdtBox = box("tfdt", ByteBuffer.allocate(8).putInt(0).putInt(tfdt).array())
            val trun = box("trun", ByteBuffer.allocate(16).putInt(0x000101).putInt(1).putInt(0).putInt(trunSampleDur).array())
            val moof = box("moof", box("traf", tfhd, tfdtBox, trun))
            val mdat = box("mdat", ByteArray(mdatLen))
            return moof + mdat
        }

        val f1 = frag(0, 100, 48_000)
        val f2 = frag(48_000, 120, 48_000)
        val f3 = frag(96_000, 80, 24_000)
        val raw = ftyp + moov + f1 + f2 + f3

        val patched = injectFmp4SidxIfMissing(raw)
        assertEquals(raw.size + 40 + 12 * 3, patched.size)

        val sidxOff = ftyp.size + moov.size
        val bb = ByteBuffer.wrap(patched, sidxOff, 40 + 12 * 3)
        assertEquals(40 + 12 * 3, bb.int)
        val typeBytes = ByteArray(4).also { bb.get(it) }
        assertEquals("sidx", String(typeBytes, Charsets.ISO_8859_1))
        assertEquals(1 shl 24, bb.int) // version 1
        assertEquals(1, bb.int) // track_id
        assertEquals(48_000, bb.int) // timescale
        assertEquals(0L, bb.long) // earliest_presentation_time
        assertEquals(0L, bb.long) // first_offset
        assertEquals(0, bb.short.toInt()) // reserved
        assertEquals(3, bb.short.toInt()) // reference_count
        assertEquals(f1.size, bb.int and 0x7FFFFFFF)
        assertEquals(48_000, bb.int)
        bb.int // SAP
        assertEquals(f2.size, bb.int and 0x7FFFFFFF)
        assertEquals(48_000, bb.int)
        bb.int // SAP
        assertEquals(f3.size, bb.int and 0x7FFFFFFF)
        assertEquals(24_000, bb.int)

        // Idempotent when called again on already-indexed data
        val twice = injectFmp4SidxIfMissing(patched)
        assertTrue(twice === patched)
    }
}
