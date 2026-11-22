package com.jarvis.assistant

import com.jarvis.assistant.actions.Safety
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyTest {

    @Test fun blocksBankingAndUpiApps() {
        assertTrue(Safety.isBlockedApp("com.google.android.apps.nbu.paisa.user", "Google Pay"))
        assertTrue(Safety.isBlockedApp("com.phonepe.app", "PhonePe"))
        assertTrue(Safety.isBlockedApp("net.one97.paytm", "Paytm"))
        assertTrue(Safety.isBlockedApp("com.sbi.lotusintouch", "YONO SBI"))
        assertTrue(Safety.isBlockedApp("com.example.unknown", "XYZ Bank"))
        assertTrue(Safety.isBlockedApp("in.org.npci.upiapp", "BHIM"))
    }

    @Test fun allowsNormalApps() {
        assertFalse(Safety.isBlockedApp("com.whatsapp", "WhatsApp"))
        assertFalse(Safety.isBlockedApp("com.google.android.youtube", "YouTube"))
        assertFalse(Safety.isBlockedApp("com.android.vending", "Play Store"))
        assertFalse(Safety.isBlockedApp("com.spotify.music", "Spotify"))
        assertFalse(Safety.isBlockedApp("com.vivo.gallery", "Albums"))
    }

    @Test fun sensitiveButtons() {
        assertTrue(Safety.isSensitiveTarget("Send"))
        assertTrue(Safety.isSensitiveTarget("Voice call"))
        assertTrue(Safety.isSensitiveTarget("Delete for everyone"))
        assertTrue(Safety.isSensitiveTarget("Place order"))
        assertTrue(Safety.isSensitiveTarget("", "", "com.whatsapp:id/send"))
        assertFalse(Safety.isSensitiveTarget("Chats"))
        assertFalse(Safety.isSensitiveTarget("Search"))
        assertFalse(Safety.isSensitiveTarget("Rahul Sharma"))
    }

    @Test fun paymentScreen() {
        assertTrue(Safety.looksLikePaymentScreen("Enter UPI PIN to pay ₹500"))
        assertTrue(Safety.looksLikePaymentScreen("Proceed to Pay"))
        assertFalse(Safety.looksLikePaymentScreen("Chats Status Calls"))
    }

    @Test fun yesNo() {
        assertEquals(true, Safety.parseYesNo("haan"))
        assertEquals(true, Safety.parseYesNo("haan kar do"))
        assertEquals(true, Safety.parseYesNo("yes please"))
        assertEquals(true, Safety.parseYesNo("ji"))
        assertEquals(true, Safety.parseYesNo("haan na"))
        assertEquals(false, Safety.parseYesNo("nahi"))
        assertEquals(false, Safety.parseYesNo("mat karo"))
        assertEquals(false, Safety.parseYesNo("no"))
        assertEquals(false, Safety.parseYesNo("na"))
        assertEquals(false, Safety.parseYesNo("cancel"))
        assertNull(Safety.parseYesNo("banana"))
        assertNull(Safety.parseYesNo(null))
    }

    @Test fun stopCommands() {
        assertTrue(Safety.isStopCommand("stop"))
        assertTrue(Safety.isStopCommand("ruko"))
        assertTrue(Safety.isStopCommand("bas karo"))
        assertTrue(Safety.isStopCommand("Jarvis stop"))
        assertFalse(Safety.isStopCommand("torch band karo"))
        assertFalse(Safety.isStopCommand("stop the music on YouTube please now"))
    }
}
