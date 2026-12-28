package com.kruz.app

import com.kruz.app.media.requiresWebAudioFallback
import com.kruz.app.media.resolveReplayDurationMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
