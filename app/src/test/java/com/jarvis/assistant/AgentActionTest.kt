package com.jarvis.assistant

import com.jarvis.assistant.agent.AgentAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentActionTest {

    @Test fun parsesActions() {
        val tap = AgentAction.parse("""{"action":"tap","id":7,"say":"WhatsApp khol raha hoon"}""")
        assertEquals("tap", tap.action)
        assertEquals(7, tap.id)
        assertEquals("WhatsApp khol raha hoon", tap.say)

        val type = AgentAction.parse("```json\n{\"action\":\"type\",\"id\":3,\"text\":\"hello\"}\n```")
        assertEquals("type", type.action)
        assertEquals("hello", type.text)

        val open = AgentAction.parse("""{"action":"open_app","app":"YouTube"}""")
        assertEquals("YouTube", open.name)

        val send = AgentAction.parse("""{"action":"tap","id":2,"sensitive":true}""")
        assertTrue(send.sensitive)

        assertEquals(5000L, AgentAction.parse("""{"action":"wait","ms":99999}""").ms)
    }

    @Test fun brokenRepliesStopSafely() {
        assertEquals("done", AgentAction.parse("not json at all").action)
        assertEquals("done", AgentAction.parse("""{"action":"format_phone"}""").action)
    }
}
