package com.kruz.app

import com.kruz.app.data.KruzContactsManager
import com.kruz.app.push.KruzNotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KruzContactsAndCallTest {
    @Test
    fun normalizePhoneE164_handlesNigerianAndInternationalFormats() {
        assertEquals("+2348031234567", KruzContactsManager.normalizePhoneE164("0803 123 4567", "+234"))
        assertEquals("+2348031234567", KruzContactsManager.normalizePhoneE164("+234 803-123-4567", "+234"))
        assertEquals("+2348031234567", KruzContactsManager.normalizePhoneE164("002348031234567", "+234"))
        assertEquals("+14155552671", KruzContactsManager.normalizePhoneE164("(415) 555-2671", "+1"))
        assertNull(KruzContactsManager.normalizePhoneE164("123", "+234"))
    }

    @Test
    fun looksLikePhoneNumber_distinguishesPhoneFromEmailAndHandle() {
        assertTrue(KruzContactsManager.looksLikePhoneNumber("+234 803 123 4567"))
        assertTrue(KruzContactsManager.looksLikePhoneNumber("08031234567"))
        assertFalse(KruzContactsManager.looksLikePhoneNumber("fortune@kruzsocial.xyz"))
        assertFalse(KruzContactsManager.looksLikePhoneNumber("@fortune"))
    }

    @Test
    fun hashPhoneE164_isDeterministicSha256() {
        val h1 = KruzContactsManager.hashPhoneE164("+2348031234567")
        val h2 = KruzContactsManager.hashPhoneE164("+2348031234567")
        assertEquals(64, h1.length)
        assertEquals(h1, h2)
        assertEquals("7ca7df8b6f353dc0f8a2b29f05192e859115fc703962e175d48148815b4452c8", h1)
    }

    @Test
    fun callChannel_usesUpdatedRingtoneChannelV4() {
        assertEquals("kruz_calls_v4", KruzNotificationHelper.CHANNEL_CALLS)
        assertEquals("kruz_calls_v4", KruzNotificationHelper.channelForKind("call"))
    }
}
