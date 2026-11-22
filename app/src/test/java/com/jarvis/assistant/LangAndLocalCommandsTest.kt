package com.jarvis.assistant

import com.jarvis.assistant.brain.JarvisBrain
import com.jarvis.assistant.brain.Lang
import com.jarvis.assistant.brain.LocalCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LangAndLocalCommandsTest {

    private fun p(text: String) = LocalCommands.parse(text)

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

    @Test fun torchAndVolume() {
        assertEquals(true, p("torch on kar do")!!.params.getBoolean("on"))
        assertEquals(false, p("Torch band karo")!!.params.getBoolean("on"))
        assertEquals("torch", p("turn on the flashlight")!!.intent)
        assertEquals("up", p("volume badhao")!!.params.getString("action"))
        assertEquals("down", p("awaaz kam karo")!!.params.getString("action"))
        assertEquals("mute", p("mute the volume")!!.params.getString("action"))
        assertEquals("max", p("volume full kar do")!!.params.getString("action"))
    }

    @Test fun timeDateBattery() {
        assertEquals("tell_time", p("time kya hua hai")!!.intent)
        assertEquals("tell_time", p("What's the time?")!!.intent)
        assertEquals("tell_date", p("aaj date kya hai")!!.intent)
        assertEquals("tell_battery", p("battery kitni hai")!!.intent)
    }

    @Test fun openApp() {
        assertEquals("whatsapp", p("WhatsApp kholo")!!.params.getString("app").lowercase())
        assertEquals("youtube", p("YouTube khol do")!!.params.getString("app").lowercase())
        assertEquals("open_app", p("YouTube kholo")!!.intent)
        assertEquals("instagram", p("open Instagram")!!.params.getString("app").lowercase())
        assertEquals("camera", p("camera chalu karo")!!.params.getString("app").lowercase())
    }

    @Test fun calls() {
        assertEquals("mummy", p("mummy ko call karo")!!.params.getString("contact"))
        assertEquals("papa", p("call papa")!!.params.getString("contact"))
        assertEquals("Bhaiya", p("Bhaiya ko phone lagao")!!.params.getString("contact"))
        assertNull(p("mummy ko video call karo")) // AI decides (WhatsApp video?)
    }

    @Test fun messages() {
        val wa = p("Papa ko WhatsApp karo ki main late aaunga")!!
        assertEquals("send_whatsapp", wa.intent)
        assertEquals("Papa", wa.params.getString("contact"))
        assertEquals("main late aaunga", wa.params.getString("message"))

        val wa2 = p("WhatsApp pe Rahul ko message bhejo ki kal milte hain")!!
        assertEquals("Rahul", wa2.params.getString("contact"))
        assertEquals("kal milte hain", wa2.params.getString("message"))

        val sms = p("send sms to Priya saying I am on my way")!!
        assertEquals("send_sms", sms.intent)
        assertEquals("Priya", sms.params.getString("contact"))
        assertEquals("I am on my way", sms.params.getString("message"))

        // No message yet -> Jarvis will ask
        assertEquals("", p("Rahul ko message bhejo")!!.params.getString("message"))
        // Too complex for the instant engine -> AI
        assertNull(p("WhatsApp pe Rahul ko bolo main 5 minute mein aa raha hoon"))
    }

    @Test fun alarmsAndClock() {
        val a = p("kal subah 6 baje ka alarm laga do")!!
        assertEquals("set_alarm", a.intent)
        assertEquals(6, a.params.getInt("hour"))
        assertEquals(0, a.params.getInt("minute"))
        assertEquals(19, p("shaam 7 baje alarm lagao")!!.params.getInt("hour"))
        assertEquals(6 to 30, LocalCommands.parseClock("saade 6 baje"))
        assertEquals(6 to 30, LocalCommands.parseClock("saade chhe baje"))
        assertEquals(8 to 15, LocalCommands.parseClock("sava 8 baje"))
        assertEquals(8 to 45, LocalCommands.parseClock("paune 9 baje"))
        assertEquals(19 to 30, LocalCommands.parseClock("alarm for 7:30 pm"))
        assertEquals(22 to 0, LocalCommands.parseClock("raat 10 baje"))
        assertEquals(14 to 0, LocalCommands.parseClock("dopahar 2 baje"))
        assertEquals(2 to 30, LocalCommands.parseClock("dhai baje"))
        assertNull(p("alarm laga do")) // no time -> AI asks "kitne baje?"
    }

    @Test fun timers() {
        assertEquals(300, p("5 minute ka timer laga do")!!.params.getInt("seconds"))
        assertEquals(30, p("set a timer for 30 seconds")!!.params.getInt("seconds"))
        assertEquals(1800, p("aadha ghanta ka timer")!!.params.getInt("seconds"))
        assertEquals(3900, LocalCommands.parseDuration("1 ghanta 5 minute"))
    }

    @Test fun youtubeAndSearch() {
        val yt = p("Arijit Singh ka gaana chalao")!!
        assertEquals("play_youtube", yt.intent)
        assertEquals("arijit singh", yt.params.getString("query"))
        assertTrue(yt.params.getBoolean("play"))
        assertEquals("despacito", p("play despacito on youtube")!!.params.getString("query"))
        assertFalse(p("YouTube pe cooking videos search karo")!!.params.getBoolean("play"))

        val ig = p("Instagram pe virat kohli search karo")!!
        assertEquals("app_search", ig.intent)
        assertEquals("instagram", ig.params.getString("app"))
        assertEquals("virat kohli", ig.params.getString("query"))

        assertEquals("web_search", p("google pe weather search karo")!!.intent)
        assertEquals("best phones under 20000", p("search best phones under 20000")!!.params.getString("query"))
    }

    @Test fun socialTasksNeedScreenControl() {
        val f = p("Virat ko Instagram pe follow karo")!!
        assertEquals("screen_task", f.intent)
        assertTrue(f.params.getString("goal").contains("Follow"))
        assertTrue(f.params.getString("goal").contains("Virat"))
        assertEquals("screen_task", p("MrBeast ko subscribe karo")!!.intent)
        assertNull(p("follow karo"))
    }

    @Test fun navigationAndMemory() {
        assertEquals("India Gate", p("India Gate ka rasta dikhao")!!.params.getString("place"))
        assertEquals("airport", p("navigate to airport")!!.params.getString("place"))
        val m = p("yaad rakhna ki mera birthday 5 June ko hai")!!
        assertEquals("remember", m.intent)
        assertEquals("mera birthday 5 June ko hai", m.params.getString("fact"))
        assertEquals("recall", p("tumhe mere baare mein kya yaad hai")!!.intent)
    }

    @Test fun multiCommands() {
        assertEquals(listOf("torch on karo", "volume full karo"), LocalCommands.splitMulti("torch on karo aur volume full karo"))
        assertEquals(3, LocalCommands.splitMulti("WhatsApp kholo, torch on karo and volume badhao").size)
        // "aur" inside a message must NOT split
        assertEquals(1, LocalCommands.splitMulti("Papa ko WhatsApp karo ki main aur bhaiya aa rahe hain").size)
    }

    @Test fun quickPartialAccept() {
        assertTrue(LocalCommands.isCompleteQuickCommand("torch on karo"))
        assertTrue(LocalCommands.isCompleteQuickCommand("WhatsApp kholo"))
        assertFalse(LocalCommands.isCompleteQuickCommand("WhatsApp"))
        assertFalse(LocalCommands.isCompleteQuickCommand("mummy ko call"))
    }

    @Test fun bugsFoundInRealSentences() {
        // "WhatsApp kholo" must OPEN WhatsApp, not message someone called "kholo"
        assertEquals("open_app", p("WhatsApp kholo")!!.intent)
        assertEquals("WhatsApp", p("Jarvis WhatsApp kholo")!!.params.getString("app"))
        // "phone silent kar do" must not call anyone
        assertEquals("volume", p("phone silent kar do")!!.intent)
        // Play Store is not YouTube
        val ps = p("play store pe free fire search karo")!!
        assertEquals("app_search", ps.intent)
        assertEquals("free fire", ps.params.getString("query"))
        // Person's name without "Instagram pe"
        assertTrue(p("Instagram pe cristiano ko follow karo")!!.params.getString("goal").contains("\"cristiano\""))
        assertEquals(listOf("open chrome", "search cricket score"), LocalCommands.splitMulti("open chrome and search cricket score"))
    }

    @Test fun remindersMessagesAndLive() {
        val r = p("5 baje yaad dilana ki mummy ko call karna hai")!!
        assertEquals("remind", r.intent)
        assertEquals(5, r.params.getInt("hour"))
        assertTrue(r.params.getBoolean("guess_pm"))
        assertEquals("mummy ko call karna hai", r.params.getString("text"))
        assertEquals(600, p("10 minute baad yaad dilana ki chai bana lo")!!.params.getInt("in_seconds"))
        assertEquals(18, p("remind me at 6 pm to call papa")!!.params.getInt("hour"))
        assertEquals("tomorrow", p("kal subah 8 baje yaad dilana ki gym jaana hai")!!.params.getString("day"))

        assertEquals("read_messages", p("naye messages padho")!!.intent)
        assertEquals("read_messages", p("read my messages")!!.intent)
        val rep = p("Rahul ko reply karo ki main 5 minute mein aaunga")!!
        assertEquals("reply_message", rep.intent)
        assertEquals("Rahul", rep.params.getString("contact"))
        assertEquals("Priya", p("reply to Priya saying see you soon")!!.params.getString("contact"))
        // sending a NEW message is still WhatsApp, not "read messages"
        assertEquals("send_whatsapp", p("Rahul ko message bhejo ki kal milte hain")!!.intent)

        assertEquals("live_answer", p("aaj Delhi ka mausam kaisa hai")!!.intent)
        assertEquals("live_answer", p("India ka match score kya hai")!!.intent)
        assertEquals("live_answer", p("petrol ka rate kya hai")!!.intent)
        assertEquals("play_youtube", p("youtube pe news chalao")!!.intent)
    }

    @Test fun questionsGoToAI() {
        assertNull(p("who is the prime minister of India"))
        assertNull(p("mujhe ek joke sunao"))
    }

    @Test fun aiPlanParsing() {
        val plan = JarvisBrain.parsePlan(
            """{"lang":"hinglish","reply":"Ho gaya sir.","actions":[{"intent":"torch","params":{"on":true}},{"intent":"open_app","params":{"app":"YouTube"}}],"remember":[]}""",
        )
        assertEquals(2, plan.steps.size)
        assertEquals("open_app", plan.steps[1].intent)
        assertEquals("Ho gaya sir.", plan.reply)

        val chat = JarvisBrain.parsePlan("""```json {"lang":"english","reply":"Hello sir.","actions":[]} ```""")
        assertEquals("chat", chat.steps.single().intent)
        assertEquals("Hello sir.", chat.steps.single().reply)

        val ask = JarvisBrain.parsePlan("""{"lang":"hinglish","reply":"Kisko call karun?","actions":[],"ask":true}""")
        assertEquals("unclear", ask.steps.single().intent)
        assertNotNull(JarvisBrain.parsePlan("not json").steps.single())
    }
}
