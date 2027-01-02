package com.kruz.app

import com.kruz.app.util.KruzMediaDownloader
import org.junit.Assert.assertEquals
import org.junit.Test

class KruzMediaDownloadAndRepostTest {

    @Test
    fun resolveMediaFormat_prefersContentTypeAndExtension() {
        assertEquals(
            "video/mp4" to "mp4",
            KruzMediaDownloader.resolveMediaFormat("https://cdn.kruzsocial.xyz/reel/abc", "video/mp4; charset=binary", false),
        )
        assertEquals(
            "video/quicktime" to "mov",
            KruzMediaDownloader.resolveMediaFormat("https://cdn.kruzsocial.xyz/clip.MOV?token=123", null, false),
        )
        assertEquals(
            "image/png" to "png",
            KruzMediaDownloader.resolveMediaFormat("https://cdn.kruzsocial.xyz/img/123.png", null, false),
        )
        assertEquals(
            "image/webp" to "webp",
            KruzMediaDownloader.resolveMediaFormat("https://cdn.kruzsocial.xyz/img/abc", "image/webp", false),
        )
        assertEquals(
            "image/gif" to "gif",
            KruzMediaDownloader.resolveMediaFormat("https://media.giphy.com/media/xyz/giphy.gif", null, false),
        )
        assertEquals(
            "video/mp4" to "mp4",
            KruzMediaDownloader.resolveMediaFormat("https://cdn.kruzsocial.xyz/blob/123", null, true),
        )
        assertEquals(
            "image/jpeg" to "jpg",
            KruzMediaDownloader.resolveMediaFormat("https://cdn.kruzsocial.xyz/blob/123", null, false),
        )
    }

    @Test
    fun buildFileName_sanitizesHandleAndSupportsBatchIndex() {
        val single = KruzMediaDownloader.buildFileName(
            creatorHandle = "@Kruz.Labs! 99",
            extension = ".MP4",
            index = null,
            timestampMs = 1735800000000L,
        )
        assertEquals("Kruz_KruzLabs99_1735800000000.mp4", single)

        val indexed = KruzMediaDownloader.buildFileName(
            creatorHandle = "   ",
            extension = "",
            index = 3,
            timestampMs = 1735800000000L,
        )
        assertEquals("Kruz_kruz_1735800000000_3.jpg", indexed)
    }
}
