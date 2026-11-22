package com.jarvis.assistant

import com.jarvis.assistant.actions.Matching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchingTest {

    private val contacts = listOf("Mom ❤", "Papa Jio", "Rahul Sharma", "Rahul Office", "Bhaiya", "Priya Didi", "Dr Mehta")

    private fun best(q: String) = Matching.bestMatches(q, contacts) { it }

    @Test fun nicknames() {
        assertEquals(listOf("Mom ❤"), best("mummy"))
        assertEquals(listOf("Mom ❤"), best("maa"))
        assertEquals(listOf("Papa Jio"), best("papa"))
        assertEquals(listOf("Papa Jio"), best("dad"))
        assertEquals(listOf("Bhaiya"), best("bhaiya"))
        assertEquals(listOf("Bhaiya"), best("bhai"))
        assertEquals(listOf("Priya Didi"), best("didi"))
    }

    @Test fun names() {
        assertEquals(listOf("Rahul Sharma"), best("Rahul Sharma"))
        assertEquals(listOf("Dr Mehta"), best("mehta ji"))
        // two Rahuls -> ambiguous, Jarvis asks which one
        assertEquals(2, best("rahul").size)
        assertTrue(best("xyz").isEmpty())
    }

    @Test fun spellingMistakes() {
        assertEquals(listOf("Rahul Sharma"), best("rahul sharmaa"))
    }

    @Test fun apps() {
        assertTrue(Matching.appScore("whatsapp", "WhatsApp") >= 90)
        assertTrue(Matching.appScore("you tube", "YouTube") >= 90)
        assertTrue(Matching.appScore("insta", "Instagram") >= 70)
        assertTrue(Matching.appScore("calculator", "Calculator") >= 90)
        assertEquals(0, Matching.appScore("whatsapp", "Settings"))
    }

    @Test fun whatsappNumbers() {
        assertEquals("919876543210", Matching.waNumber("98765 43210"))
        assertEquals("919876543210", Matching.waNumber("098765-43210"))
        assertEquals("919876543210", Matching.waNumber("+91 98765 43210"))
        assertEquals("15551234567", Matching.waNumber("+1 (555) 123-4567"))
    }
}
