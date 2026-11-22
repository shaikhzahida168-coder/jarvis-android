package com.jarvis.assistant

import com.jarvis.assistant.voice.GeminiTts
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsPromptTest {
    @Test fun styleIsNotesAndTextIsTranscript() {
        val p = GeminiTts.buildPrompt("Speak as a calm butler.", "Ji sir, bataiye.")
        val notes = p.indexOf("### DIRECTOR'S NOTES")
        val transcript = p.indexOf("#### TRANSCRIPT")
        assertTrue(notes in 0 until transcript)
        // Only the reply comes after the TRANSCRIPT header
        assertTrue(p.substring(transcript).trim().endsWith("Ji sir, bataiye."))
        assertTrue(p.indexOf("calm butler") in notes until transcript)
    }
}
