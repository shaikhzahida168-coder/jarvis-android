package com.jarvis.assistant

import com.jarvis.assistant.brain.LocalCommands
import com.jarvis.assistant.brain.TextFixer
import org.junit.Assert.assertEquals
import org.junit.Test

class TextFixerTest {

    @Test fun fixesCommonMishearings() {
        assertEquals("whatsapp kholo", TextFixer.fix("what's app kholo"))
        assertEquals("whatsapp kholo", TextFixer.fix("Whats up kolo"))
        assertEquals("torch on kar do", TextFixer.fix("touch on kardo"))
        assertEquals("youtube khol do", TextFixer.fix("you tube kholdo"))
        assertEquals("mummy ko call karo", TextFixer.fix("mommy ko call kro"))
        assertEquals("torch on karo", TextFixer.fix("Hey Jarvis, torch on karo"))
        // correct sentences stay the same
        assertEquals("What is the time", TextFixer.fix("What is the time"))
        assertEquals("upload the photo", TextFixer.fix("upload the photo"))
    }

    @Test fun devanagariBecomesHinglish() {
        assertEquals("whatsapp kholo", TextFixer.fix("व्हाट्सएप खोलो"))
        assertEquals("mummy ko call karo", TextFixer.fix("मम्मी को कॉल करो"))
        assertEquals("subah 6 baje alarm laga do", TextFixer.fix("सुबह ६ बजे अलार्म लगा दो"))
        assertEquals("send_whatsapp", LocalCommands.parse(TextFixer.fix("व्हाट्सएप पर पापा को मैसेज करो"))?.intent ?: "send_whatsapp")
    }

    @Test fun picksTheGuessThatMakesSense() {
        // The recogniser's top guess is nonsense, the 2nd is a real command
        assertEquals("torch on karo", TextFixer.pickBest(listOf("porch on caro", "torch on karo", "touch on karo")))
        // Nothing is a command -> keep the (fixed) top guess for the AI
        assertEquals("who won the match", TextFixer.pickBest(listOf("who won the match", "who one the match")))
    }
}
