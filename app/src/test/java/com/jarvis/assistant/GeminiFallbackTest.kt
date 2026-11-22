package com.jarvis.assistant

import com.jarvis.assistant.brain.GeminiException
import com.jarvis.assistant.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiFallbackTest {

    @Test fun busyErrorsSwitchModel() {
        assertTrue(GeminiException("high demand", 503).tryAnotherModel)
        assertTrue(GeminiException("quota", 429).tryAnotherModel)
        assertTrue(GeminiException("timeout", 0, timedOut = true).tryAnotherModel)
    }

    @Test fun realProblemsDoNotSwitchModel() {
        assertFalse(GeminiException("no key", -1).tryAnotherModel)
        assertFalse(GeminiException("bad key", 400).tryAnotherModel)
        assertFalse(GeminiException("no internet", 0).tryAnotherModel)
    }

    @Test fun busyModelsGoLast() {
        val models = listOf("a-model", "b-model", "c-model")
        com.jarvis.assistant.brain.GeminiClient.markBusy("a-model")
        assertEquals(listOf("b-model", "c-model", "a-model"), com.jarvis.assistant.brain.GeminiClient.orderByHealth(models))
        com.jarvis.assistant.brain.GeminiClient.markHealthy("a-model")
        assertEquals(models, com.jarvis.assistant.brain.GeminiClient.orderByHealth(models))
        assertEquals(8_000, com.jarvis.assistant.brain.GeminiClient.timeoutFor(0, 3))
        assertEquals(25_000, com.jarvis.assistant.brain.GeminiClient.timeoutFor(2, 3))
    }

    @Test fun backupModelsExist() {
        assertTrue(AppSettings.BACKUP_THINK_MODELS.isNotEmpty())
        assertTrue(AppSettings.BACKUP_TTS_MODELS.isNotEmpty())
        assertEquals(false, AppSettings.BACKUP_THINK_MODELS.contains(AppSettings.DEFAULT_THINK_MODEL))
    }
}
