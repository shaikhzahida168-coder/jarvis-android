package com.jarvis.assistant

import com.jarvis.assistant.brain.Lang
import com.jarvis.assistant.brain.LocalCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LangAndLocalCommandsTest {

    @Test fun detectsHinglish() {
        assertEquals(Lang.HINGLISH, Lang.detect("WhatsApp kholo"))
        assertEquals(Lang.HINGLISH, Lang.detect("mummy ko call karo"))
        assertEquals(Lang.HINGLISH, Lang.detect("torch on kar do"))
        assertEquals(Lang.HINGLISH, Lang.detect("kal subah 6 baje ka alarm laga do"))
        assertEquals(Lang.HINGLISH, Lang.detect("व्हाट्सएप खोलो"))
    }

    @Test fun detectsEnglish() {
        assertEquals(Lang.ENGLISH, Lang.detect("Open WhatsApp"))
        assertEquals(Lang.ENGLISH, Lang.detect("What's the time?"))
        assertEquals(Lang.ENGLISH, Lang.detect("Turn on the torch"))
        assertEquals(Lang.ENGLISH, Lang.detect("Set a timer for 5 minutes"))
    }

    @Test fun torch() {
        val on = LocalCommands.parseFast("torch on kar do")!!
        assertEquals("torch", on.intent)
        assertEquals(true, on.params.getBoolean("on"))
        val off = LocalCommands.parseFast("Torch band karo")!!
        assertEquals(false, off.params.getBoolean("on"))
        assertEquals("torch", LocalCommands.parseFast("turn on the flashlight")!!.intent)
    }

    @Test fun volume() {
        assertEquals("up", LocalCommands.parseFast("volume badhao")!!.params.getString("action"))
        assertEquals("down", LocalCommands.parseFast("awaaz kam karo")!!.params.getString("action"))
        assertEquals("mute", LocalCommands.parseFast("mute the volume")!!.params.getString("action"))
    }

    @Test fun timeDateBattery() {
        assertEquals("tell_time", LocalCommands.parseFast("time kya hua hai")!!.intent)
        assertEquals("tell_time", LocalCommands.parseFast("What's the time?")!!.intent)
        assertEquals("tell_date", LocalCommands.parseFast("aaj date kya hai")!!.intent)
        assertEquals("tell_battery", LocalCommands.parseFast("battery kitni hai")!!.intent)
        // An alarm is not a time question
        assertNull(LocalCommands.parseFast("6 baje ka alarm laga do"))
    }

    @Test fun openApp() {
        val r = LocalCommands.parseFast("WhatsApp kholo")!!
        assertEquals("open_app", r.intent)
        assertEquals("whatsapp", r.params.getString("app"))
        assertEquals("youtube", LocalCommands.parseFast("YouTube khol do")!!.params.getString("app"))
        assertEquals("instagram", LocalCommands.parseFast("open Instagram")!!.params.getString("app"))
    }

    @Test fun complexCommandsGoToGemini() {
        assertNull(LocalCommands.parseFast("mummy ko call karo"))
        assertNull(LocalCommands.parseFast("WhatsApp pe Rahul ko bolo main 5 minute mein aa raha hoon"))
    }

    @Test fun offlineFallbackCallAndAlarm() {
        val call = LocalCommands.parseOffline("mummy ko call karo")!!
        assertEquals("call", call.intent)
        assertEquals("mummy", call.params.getString("contact"))

        val alarm = LocalCommands.parseOffline("kal subah 6 baje ka alarm laga do")!!
        assertEquals("set_alarm", alarm.intent)
        assertEquals(6, alarm.params.getInt("hour"))
        assertEquals(0, alarm.params.getInt("minute"))

        val evening = LocalCommands.parseOffline("shaam 7 baje alarm lagao")!!
        assertEquals(19, evening.params.getInt("hour"))
        assertNotNull(LocalCommands.parseOffline("torch on"))
    }
}
