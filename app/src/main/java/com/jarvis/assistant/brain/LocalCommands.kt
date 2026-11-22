package com.jarvis.assistant.brain

import org.json.JSONObject

/**
 * Jarvis's INSTANT command engine. It understands most phone commands in
 * Hinglish and English directly on the phone (no internet, ~0.01 s), so the
 * action starts immediately. Only real questions/conversation go to the AI.
 *
 * Pure Kotlin (no Android) so everything here is covered by unit tests.
 */
object LocalCommands {

    // ------------------------------------------------------------------ helpers

    private fun result(intent: String, lang: String, reply: String = "", params: JSONObject = JSONObject()) =
        BrainResult(intent, params, reply, lang)

    /** Lower-case words joined by single spaces, with spaces at both ends for easy " word " checks. */
    private fun norm(text: String) = " " + Lang.words(text).joinToString(" ") + " "

    private fun String.hasAny(vararg words: String) = words.any { this.contains(" $it ") }

    /** Removes filler words at the start/end ("please", "jarvis", "zara"...). */
    private fun clean(s: String): String {
        val filler = setOf("please", "jarvis", "zara", "jara", "plz", "pls", "ek", "the", "a", "ok", "okay", "hey", "bhai", "yaar", "sir")
        val w = s.trim().split(Regex("\\s+")).toMutableList()
        while (w.isNotEmpty() && w.first().lowercase() in filler) w.removeAt(0)
        while (w.isNotEmpty() && w.last().lowercase() in filler) w.removeAt(w.size - 1)
        return w.joinToString(" ").trim()
    }

    // Words that end a command ("karo", "kar do", "kholo"...)
    private const val DO = "(?:karo|kar do|kardo|kar dijiye|kijiye|karna|kar|do|dijiye|na|please)"

    // ------------------------------------------------------------------ multi-command

    /**
     * "torch on karo aur volume full karo" -> ["torch on karo", "volume full karo"].
     * Only splits when EVERY part is a command we understand, so a WhatsApp
     * message like "... main aur papa aa rahe hain" is never broken.
     */
    fun splitMulti(text: String): List<String> {
        val parts = text.split(Regex("\\s+(?:aur|and|and then|then|phir|fir|uske baad|uske bad|also|,)\\s+|\\s*,\\s*", RegexOption.IGNORE_CASE))
            .map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return listOf(text)
        return if (parts.all { parse(it) != null }) parts else listOf(text)
    }

    /**
     * True when a PARTIAL speech result is already a complete simple command,
     * so Jarvis can act without waiting for you to finish the silence.
     */
    fun isCompleteQuickCommand(partial: String): Boolean {
        val r = parse(partial) ?: return false
        if (r.intent !in setOf("torch", "volume", "open_app", "tell_time", "tell_date", "tell_battery", "open_settings", "stop")) return false
        // Must end with a "finishing" word, so "WhatsApp kholo aur..." isn't cut off.
        val last = Lang.words(partial).lastOrNull() ?: return false
        return last in setOf(
            "kholo", "khol", "do", "karo", "open", "on", "off", "band", "full", "max", "badhao", "mute",
            "unmute", "hai", "batao", "time", "battery", "date", "kam", "chalao", "lagao", "stop", "ruko",
        )
    }

    // ------------------------------------------------------------------ main parser

    /** Understands one command. Returns null when unsure (then the AI decides). */
    fun parse(raw: String): BrainResult? {
        val text = raw.trim().trimEnd('.', '!', '?')
        if (text.isEmpty()) return null
        val lang = Lang.detect(text)
        val t = norm(text)
        val words = Lang.words(text)
        fun say(h: String, e: String) = Lang.pick(lang, h, e)
        val lower = text.lowercase()

        // ---- stop ----
        if (com.jarvis.assistant.actions.Safety.isStopCommand(text)) return result("stop", lang)

        // ---- reminders: "5 baje yaad dilana ki ...", "remind me in 10 minutes to ..." ----
        parseReminder(text)?.let { return it.copy(lang = lang) }

        // ---- notifications: read / reply ----
        if (Regex("(?i)\\b(?:messages?|msgs?|notifications?|sandesh)\\b").containsMatchIn(text) &&
            Regex("(?i)\\b(?:padho|padh|sunao|suna do|read|batao|bata|dikhao|aaye|aaya|kya|kisne|new|naye|nayi|latest|check)\\b").containsMatchIn(text) &&
            !Regex("(?i)\\b(?:bhejo|send|karo ki|likho)\\b").containsMatchIn(text)
        ) {
            return result("read_messages", lang)
        }
        Regex("^reply\\s+to\\s+(.+?)\\s+(?:saying|that|with)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            return result("reply_message", lang, params = JSONObject().put("contact", clean(it.groupValues[1])).put("message", it.groupValues[2].trim()))
        }
        Regex("^(?:(.+?)\\s+(?:ko|ku)\\s+)?(?:reply|jawab|jawaab)\\s+(?:karo|kar do|kardo|do|de do|bhejo)?\\s*(?:ki|that|:)?\\s*(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            val msg = it.groupValues[2].trim()
            if (msg.isNotEmpty()) return result("reply_message", lang, params = JSONObject().put("contact", clean(it.groupValues[1])).put("message", msg))
        }

        // ---- live info: weather, scores, news, prices -> answered from the internet ----
        if (Regex("(?i)\\b(?:weather|mausam|mosam|temperature|tapman|barish|baarish|rain|forecast|score|match|news|khabar|khabren|headlines|price|rate|bhav|stock|share price|sensex|nifty|bitcoin|petrol)\\b").containsMatchIn(text) &&
            !Regex("(?i)\\b(?:search|youtube|kholo|open|alarm|timer)\\b").containsMatchIn(text)
        ) {
            return result("live_answer", lang, say("Ek second sir, check karta hoon.", "One moment sir, checking."), JSONObject().put("query", text))
        }

        // ---- memory: "yaad rakhna ki ..." / "remember that ..." ----
        Regex("^(?:jarvis\\s+)?(?:yaad rakhna|yaad rakho|yaad rakh lo|yad rakhna|remember that|remember|note karo|note kar lo)\\s+(?:ki\\s+|that\\s+)?(.+)$", RegexOption.IGNORE_CASE)
            .find(text)?.let {
                val fact = it.groupValues[1].trim()
                if (fact.length > 2) return result("remember", lang, say("Theek hai sir, yaad rakhunga.", "Got it, I'll remember that."), JSONObject().put("fact", fact))
            }
        if (t.hasAny("kya yaad hai", "what do you remember", "kya kya yaad", "mere baare mein kya jaante", "what do you know about me")) {
            return result("recall", lang)
        }

        // ---- torch ----
        if (t.hasAny("torch", "flashlight", "flash light", "flash", "tourch")) {
            val off = t.hasAny("off", "band", "bandh", "bujha", "bujhao", "hatao", "close", "of")
            val on = t.hasAny("on", "chalu", "jala", "jalao", "kholo", "start", "laga", "lagao")
            if (off || on) {
                return result("torch", lang, if (off) say("Torch band.", "Torch off.") else say("Torch on.", "Torch on."), JSONObject().put("on", !off))
            }
        }

        // ---- silent / vibrate mode ----
        if (t.hasAny("silent", "vibrate", "vibration") && !t.hasAny("off", "hatao", "band")) {
            return result("volume", lang, say("Phone silent kar diya.", "Phone is on silent."), JSONObject().put("action", "mute"))
        }

        // ---- volume ----
        if (t.hasAny("volume", "awaaz", "awaz", "aawaz", "aavaz", "avaaz", "sound")) {
            val action = when {
                t.hasAny("unmute") -> "unmute"
                t.hasAny("mute", "silent", "band", "bandh") -> "mute"
                t.hasAny("full", "max", "maximum", "poora", "pura", "puri", "poori", "sabse zyada") -> "max"
                t.hasAny("up", "badhao", "badha", "badhaao", "increase", "zyada", "jyada", "tez", "louder", "upar", "high") -> "up"
                t.hasAny("down", "kam", "ghatao", "decrease", "lower", "dheere", "dheema", "neeche", "niche", "low", "slow") -> "down"
                else -> null
            }
            if (action != null) {
                val reply = when (action) {
                    "up" -> say("Volume badha diya.", "Volume up.")
                    "down" -> say("Volume kam kar diya.", "Volume down.")
                    "mute" -> say("Mute kar diya.", "Muted.")
                    "unmute" -> say("Unmute kar diya.", "Unmuted.")
                    else -> say("Volume full.", "Volume at maximum.")
                }
                return result("volume", lang, reply, JSONObject().put("action", action))
            }
        }

        // ---- time / date / battery (reply filled with real values later) ----
        val asks = t.hasAny("kya", "kitne", "kitna", "kitni", "what", "whats", "tell", "batao", "bata", "hua", "hai", "is", "abhi", "current")
        if (t.hasAny("time", "samay", "waqt", "baje", "bajje", "bja") && asks && !t.hasAny("alarm", "timer", "reminder", "laga", "lagao", "set")) {
            if (words.size <= 7) return result("tell_time", lang)
        }
        if (t.hasAny("date", "tarikh", "tareekh", "din", "day", "aaj") && t.hasAny("kya", "kaun", "kaunsa", "what", "whats", "tell", "batao", "hai", "is") &&
            !t.hasAny("alarm", "reminder", "calendar", "kal", "kaisa", "weather", "mausam") && words.size <= 7
        ) {
            if (t.hasAny("date", "tarikh", "tareekh", "din", "day")) return result("tell_date", lang)
        }
        if (t.hasAny("battery", "charge", "charging") && t.hasAny("kitni", "kitna", "how", "much", "what", "whats", "batao", "level", "percent", "status", "hai", "kya")) {
            return result("tell_battery", lang)
        }

        // ---- Wi-Fi / Bluetooth / settings pages ----
        if (t.hasAny("wifi", "wi fi") && !t.hasAny("password")) {
            return result("open_settings", lang, say("Wi-Fi settings khol raha hoon.", "Opening Wi-Fi settings."), JSONObject().put("page", "wifi"))
        }
        if (t.hasAny("bluetooth", "blue tooth", "bluetuth")) {
            return result("open_settings", lang, say("Bluetooth settings khol raha hoon.", "Opening Bluetooth settings."), JSONObject().put("page", "bluetooth"))
        }

        // ---- timer: "5 minute ka timer", "timer for 30 seconds" ----
        if (t.hasAny("timer")) {
            val secs = parseDuration(lower)
            if (secs != null && secs > 0) return result("set_timer", lang, params = JSONObject().put("seconds", secs))
        }

        // ---- alarm: "kal subah 6 baje ka alarm", "alarm 7:30 pm", "saade chhe baje alarm" ----
        if (t.hasAny("alarm", "alarams", "alaram", "uthana", "utha dena", "jagana", "jaga dena", "wake me")) {
            val time = parseClock(lower)
            if (time != null) {
                return result("set_alarm", lang, params = JSONObject().put("hour", time.first).put("minute", time.second).put("label", "Jarvis"))
            }
        }

        // ---- call: "mummy ko call karo", "call papa", "bhaiya ko phone lagao" ----
        Regex("^(.+?)\\s+(?:ko|ku)\\s+(?:call|phone|fone|kol)\\b.*$", RegexOption.IGNORE_CASE).find(text)?.let {
            val who = clean(it.groupValues[1])
            if (who.isNotEmpty() && !who.contains(" pe ") && !lower.contains("whatsapp") && !lower.contains("video")) {
                return result("call", lang, params = JSONObject().put("contact", who))
            }
        }
        Regex("^(?:call|dial|ring)\\s+(?:to\\s+)?(.+?)(?:\\s+(?:please|now|abhi))?$", RegexOption.IGNORE_CASE).find(text)?.let {
            val who = clean(it.groupValues[1])
            if (who.isNotEmpty() && !lower.contains("whatsapp")) return result("call", lang, params = JSONObject().put("contact", who))
        }

        // ---- WhatsApp / SMS message ----
        parseMessage(text)?.let { (intent, rawWho, msg) ->
            // "WhatsApp pe Rahul" -> "Rahul"; long "names" mean we misunderstood: let the AI handle it.
            val who = clean(rawWho.replace(Regex("^(?:whats\\s?app|watsapp|sms|message)\\s+(?:pe|par|pr|me|mein|on)\\s+", RegexOption.IGNORE_CASE), ""))
            if (who.isNotEmpty() && Lang.words(who).size <= 3) {
                return result(intent, lang, params = JSONObject().put("contact", who).put("message", msg))
            }
        }

        // ---- follow / subscribe / like (needs screen control) ----
        parseSocialTask(text)?.let { goal ->
            return result("screen_task", lang, say("Ji sir, kar raha hoon.", "On it, sir."), JSONObject().put("goal", goal))
        }

        // ---- navigation: "India Gate ka rasta dikhao", "navigate to airport" ----
        Regex("^(?:navigate to|directions to|take me to|route to)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            return result("navigate", lang, say("Rasta dikha raha hoon.", "Starting navigation."), JSONObject().put("place", clean(it.groupValues[1])))
        }
        Regex("^(.+?)\\s+(?:ka|ki|ke)\\s+(?:rasta|raasta|route|direction|directions|location)\\s+(?:dikhao|batao|dikha do|bata do|kholo|chahiye).*$", RegexOption.IGNORE_CASE).find(text)?.let {
            return result("navigate", lang, say("Rasta dikha raha hoon.", "Starting navigation."), JSONObject().put("place", clean(it.groupValues[1])))
        }

        // ---- YouTube / music ----
        parseYoutube(text)?.let { (query, playIt) ->
            return result(
                "play_youtube", lang,
                if (playIt) say("YouTube pe $query chala raha hoon.", "Playing $query on YouTube.") else say("YouTube pe $query search kar raha hoon.", "Searching YouTube for $query."),
                JSONObject().put("query", query).put("play", playIt),
            )
        }

        // ---- search inside an app: "Instagram pe virat kohli search karo" ----
        Regex("^(.+?)\\s+(?:pe|par|mein|me|on|in)\\s+(.+?)\\s+(?:search|dhundo|dhoondo|find|khojo)(?:\\s+$DO)*$", RegexOption.IGNORE_CASE).find(text)?.let {
            val app = clean(it.groupValues[1]).lowercase()
            val q = clean(it.groupValues[2])
            if (q.isNotEmpty()) {
                return when (app) {
                    "google", "chrome", "internet", "net", "browser" -> result("web_search", lang, say("$q search kar raha hoon.", "Searching for $q."), JSONObject().put("query", q))
                    "youtube", "yt", "you tube" -> result("play_youtube", lang, say("YouTube pe $q search kar raha hoon.", "Searching YouTube for $q."), JSONObject().put("query", q).put("play", false))
                    else -> result("app_search", lang, say("$app pe $q search kar raha hoon.", "Searching $app for $q."), JSONObject().put("app", app).put("query", q))
                }
            }
        }
        Regex("^(?:search for|search|google)\\s+(.+?)(?:\\s+on\\s+(\\w+))?$", RegexOption.IGNORE_CASE).find(text)?.let {
            val q = clean(it.groupValues[1])
            val app = it.groupValues[2].lowercase()
            if (q.isNotEmpty()) {
                return if (app.isNotEmpty() && app !in setOf("google", "chrome", "internet")) {
                    if (app == "youtube") result("play_youtube", lang, "Searching YouTube for $q.", JSONObject().put("query", q).put("play", false))
                    else result("app_search", lang, "Searching $app for $q.", JSONObject().put("app", app).put("query", q))
                } else result("web_search", lang, say("$q search kar raha hoon.", "Searching for $q."), JSONObject().put("query", q))
            }
        }
        Regex("^(.+?)\\s+(?:google\\s+)?(?:search|dhundo|dhoondo|khojo)\\s*(?:$DO\\s*)*$", RegexOption.IGNORE_CASE).find(text)?.let {
            val q = clean(it.groupValues[1].replace(Regex("\\s+(?:google|ko)$", RegexOption.IGNORE_CASE), ""))
            if (q.isNotEmpty()) return result("web_search", lang, say("$q search kar raha hoon.", "Searching for $q."), JSONObject().put("query", q))
        }

        // ---- open app: "WhatsApp kholo", "open Instagram", "camera chalu karo" ----
        Regex("^(?:open|launch|start|kholo|khol)\\s+(?:the\\s+)?(.+?)(?:\\s+app)?(?:\\s+(?:please|now|abhi))?$", RegexOption.IGNORE_CASE).find(text)?.let {
            val app = clean(it.groupValues[1])
            if (app.isNotEmpty() && Lang.words(app).size <= 3) return result("open_app", lang, say("$app khol raha hoon.", "Opening $app."), JSONObject().put("app", app))
        }
        Regex("^(.+?)\\s+(?:app\\s+)?(?:kholo|khol do|khol de|kholna|khol dijiye|open karo|open kar do|open|chalu karo|chalu kar do|start karo|launch karo|chalao|on karo)(?:\\s+$DO)*$", RegexOption.IGNORE_CASE).find(text)?.let {
            val app = clean(it.groupValues[1].replace(Regex("\\s+(?:app|ko)$", RegexOption.IGNORE_CASE), ""))
            if (app.isNotEmpty() && Lang.words(app).size <= 3 && !t.hasAny("gaana", "song", "video", "music")) {
                return result("open_app", lang, say("$app khol raha hoon.", "Opening $app."), JSONObject().put("app", app))
            }
        }
        return null
    }

    // ------------------------------------------------------------------ pieces

    /** WhatsApp/SMS: returns (intent, contact, message) or null. */
    private fun parseMessage(text: String): Triple<String, String, String>? {
        val lower = text.lowercase()
        val isWa = Regex("whats\\s?app|watsapp|whatsap|wp\\b").containsMatchIn(lower)
        val isSms = Regex("\\bsms\\b|\\btext\\b").containsMatchIn(lower)
        val isMsg = Regex("\\bmessage\\b|\\bmsg\\b|\\bmessej\\b|\\bmesage\\b|\\bmassage\\b").containsMatchIn(lower)
        if (!isWa && !isSms && !isMsg) return null
        // "WhatsApp kholo" / "open messages" = open the app, not send a message
        val openWords = setOf(
            "whatsapp", "whats", "app", "watsapp", "whatsap", "wp", "sms", "message", "messages", "msg", "text",
            "kholo", "khol", "do", "de", "open", "karo", "start", "launch", "chalu", "chalao", "please", "jarvis", "zara",
        )
        if (Lang.words(lower).all { it in openWords }) return null
        val intent = if (isSms && !isWa) "send_sms" else "send_whatsapp"

        // "Rahul ko WhatsApp karo ki main late aaunga"  /  "Rahul ko message bhejo ki ..."
        Regex(
            "^(.+?)\\s+(?:ko|ku)\\s+(?:whats\\s?app|watsapp|whatsap|wp|sms|text|message|msg|mesage|massage)" +
                "(?:\\s+(?:pe|par|pr|me|mein))?(?:\\s+(?:message|msg|sms|mesage))?" +
                "(?:\\s+(?:karo|kar do|kardo|kar|bhejo|bhej do|bhejdo|send karo|send kar do|send|likho|bolo))*" +
                "(?:\\s+(?:ki|that|ke|bolo|likho|saying)\\s+(.+))?$",
            RegexOption.IGNORE_CASE,
        ).find(text)?.let { return Triple(intent, clean(it.groupValues[1]), it.groupValues[2].trim()) }

        // "send WhatsApp to Rahul saying hello" / "message Rahul that I'm late"
        Regex(
            "^(?:send\\s+)?(?:a\\s+)?(?:whats\\s?app|sms|text|message|msg)(?:\\s+message)?\\s+(?:to\\s+)?(.+?)(?:\\s+(?:saying|that|ki|:)\\s+(.+))?$",
            RegexOption.IGNORE_CASE,
        ).find(text)?.let { return Triple(intent, clean(it.groupValues[1]), it.groupValues[2].trim()) }
        return null
    }

    /** "Virat ko Instagram pe follow karo", "MrBeast ko subscribe karo" -> agent goal. */
    private fun parseSocialTask(text: String): String? {
        val lower = text.lowercase()
        val verb = when {
            Regex("\\bfollow\\b").containsMatchIn(lower) -> "follow"
            Regex("\\bsubscribe\\b|\\bsubscribe karo\\b").containsMatchIn(lower) -> "subscribe"
            Regex("\\blike\\b").containsMatchIn(lower) && Regex("post|video|reel|photo").containsMatchIn(lower) -> "like"
            else -> return null
        }
        val app = when {
            lower.contains("insta") -> "Instagram"
            lower.contains("youtube") || verb == "subscribe" -> "YouTube"
            lower.contains("twitter") || Regex("\\bx\\b").containsMatchIn(lower) -> "X (Twitter)"
            lower.contains("facebook") || lower.contains("fb") -> "Facebook"
            else -> "Instagram"
        }
        val found = Regex("^(.+?)\\s+(?:ko|ka|ke|ki)\\s+", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)
            ?: Regex("(?:follow|subscribe to|subscribe)\\s+(.+?)(?:\\s+on\\s+\\w+)?$", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)
            ?: return null
        // "Instagram pe cristiano" -> "cristiano"
        val who = clean(found.replace(Regex("^(?:instagram|insta|youtube|twitter|facebook|fb|x)\\s+(?:pe|par|pr|me|mein|on)\\s+", RegexOption.IGNORE_CASE), ""))
        if (who.isBlank() || who.lowercase() in setOf("karo", "kar", "do", "kar do", "me", "mujhe", "this", "isko", "usko", "ise", "use")) return null
        return when (verb) {
            "follow" -> "Open $app, search for \"$who\", open the matching profile and tap Follow. Then finish."
            "subscribe" -> "Open YouTube, search for the channel \"$who\", open the channel and tap Subscribe (if it already says Subscribed, don't tap). Then finish."
            else -> "In $app, like the $who post/video currently open or find it, then tap the Like button once. Then finish."
        }
    }

    /** YouTube/music: returns (query, play?) or null. */
    private fun parseYoutube(text: String): Pair<String, Boolean>? {
        val lower = text.lowercase()
        val mentionsYt = lower.contains("youtube") || lower.contains("you tube") || Regex("\\byt\\b").containsMatchIn(lower)
        val music = Regex("\\bgaana\\b|\\bgana\\b|\\bgaane\\b|\\bsong\\b|\\bsongs\\b|\\bmusic\\b|\\bvideo\\b|\\bbhajan\\b").containsMatchIn(lower)
        val playVerb = Regex("\\b(?:chalao|chala do|lagao|laga do|bajao|baja do|play|sunao|suna do|dikhao|chalaao)\\b").containsMatchIn(lower)
        val startsPlay = lower.startsWith("play ") && !lower.startsWith("play store")
        if (!(mentionsYt || (music && playVerb) || startsPlay)) return null
        val search = Regex("\\bsearch\\b|\\bdhundo\\b").containsMatchIn(lower)
        // "YouTube kholo" / "open YouTube" = just open the app
        val openOnly = Lang.words(lower).all { it in setOf("youtube", "you", "tube", "yt", "kholo", "khol", "do", "open", "start", "launch", "karo", "app", "please", "jarvis", "chalao", "chalu") }
        if (openOnly) return null
        var q = lower
            .replace(Regex("\\b(?:on|pe|par|mein|me)\\s+(?:youtube|you tube|yt)\\b"), " ")
            .replace(Regex("\\b(?:youtube|you tube|yt)\\s+(?:pe|par|mein|me|on)\\b"), " ")
            .replace(Regex("\\b(?:youtube|you tube|yt)\\b"), " ")
            .replace(Regex("\\b(?:play|chalao|chala do|lagao|laga do|bajao|baja do|sunao|suna do|dikhao|chalaao|search|dhundo|karo|kar do|please|jarvis|zara|mujhe|ek|koi)\\b"), " ")
            .replace(Regex("\\b(?:ka|ki|ke)\\s+(?:gaana|gana|gaane|song|songs|video|music)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (q.isEmpty() || q in setOf("gaana", "song", "music", "video", "gana")) q = "trending songs"
        return q to !search
    }

    private val NUM_WORDS = mapOf(
        "ek" to 1, "one" to 1, "do" to 2, "two" to 2, "teen" to 3, "three" to 3, "char" to 4, "chaar" to 4, "four" to 4,
        "paanch" to 5, "panch" to 5, "five" to 5, "chhe" to 6, "chhah" to 6, "chah" to 6, "che" to 6, "six" to 6,
        "saat" to 7, "seven" to 7, "aath" to 8, "eight" to 8, "nau" to 9, "nine" to 9, "das" to 10, "dus" to 10, "ten" to 10,
        "gyarah" to 11, "gyara" to 11, "eleven" to 11, "barah" to 12, "baarah" to 12, "bara" to 12, "twelve" to 12,
        "pandrah" to 15, "fifteen" to 15, "bees" to 20, "twenty" to 20, "tees" to 30, "thirty" to 30, "pachas" to 50,
        "pachaas" to 50, "fifty" to 50, "chalis" to 40, "forty" to 40,
    )

    private fun numberAt(words: List<String>, i: Int): Int? = words.getOrNull(i)?.let { it.toIntOrNull() ?: NUM_WORDS[it] }

    /**
     * Understands a clock time in Hinglish/English. Returns (hour 0-23, minute) or null.
     * "6 baje", "subah 6", "shaam 7 baje", "7:30 pm", "saade chhe", "sava 8", "paune 9", "dhai baje", "6 baj kar 15 minute".
     */
    fun parseClock(text: String): Pair<Int, Int>? {
        val lower = text.lowercase()
        var hour: Int? = null
        var minute = 0

        Regex("(\\d{1,2})[:.](\\d{2})").find(lower)?.let {
            hour = it.groupValues[1].toInt(); minute = it.groupValues[2].toInt()
        }
        val w = Lang.words(lower)
        if (hour == null) {
            for (i in w.indices) {
                when (w[i]) {
                    "saade", "sade", "saadhe", "sadhe" -> numberAt(w, i + 1)?.let { hour = it; minute = 30 }
                    "sava", "sawa" -> numberAt(w, i + 1)?.let { hour = it; minute = 15 }
                    "paune", "pone" -> numberAt(w, i + 1)?.let { hour = (it - 1 + 12) % 12; minute = 45 }
                    "dhai", "dhaai" -> { hour = 2; minute = 30 }
                    "dedh", "derh" -> { hour = 1; minute = 30 }
                }
                if (hour != null) break
            }
        }
        if (hour == null) {
            // a number next to "baje"/"am"/"pm"/"o'clock"/"bajkar", or the first number in an alarm sentence
            val idx = w.indexOfFirst { it in setOf("baje", "bje", "bajkar", "baj", "am", "pm", "oclock", "o") }
            // (fallback uses digits only: "do"/"ek" are also normal words, "alarm laga do" != 2 o'clock)
            hour = (if (idx > 0) numberAt(w, idx - 1) else null) ?: w.firstNotNullOfOrNull { it.toIntOrNull() }
            // "6 baj kar 15 minute"
            val m = Regex("baj\\s*kar\\s+(\\d{1,2})").find(lower)?.groupValues?.get(1)?.toIntOrNull()
            if (m != null) minute = m
        }
        var h = hour ?: return null
        if (h !in 0..23 || minute !in 0..59) return null
        val t = " " + w.joinToString(" ") + " "
        val pm = listOf(" pm ", " p m ", " shaam ", " sham ", " raat ", " evening ", " night ", " dopahar ", " dopehar ", " afternoon ").any { t.contains(it) }
        val am = listOf(" am ", " a m ", " subah ", " morning ", " savere ", " sawere ").any { t.contains(it) }
        if (pm && h in 1..11) h += 12
        if (am && h == 12) h = 0
        // "raat 12 baje" = midnight
        if (t.contains(" raat ") && h == 24) h = 0
        return h to minute
    }

    /** "5 minute", "30 second", "1 ghanta", "dedh ghanta", "aadha ghanta" -> seconds. */
    fun parseDuration(text: String): Int? {
        val lower = text.lowercase()
        if (Regex("\\b(?:aadha|adha|half)\\s+(?:ghanta|hour)").containsMatchIn(lower)) return 30 * 60
        if (Regex("\\b(?:dedh|derh)\\s+(?:ghanta|ghante|hour)").containsMatchIn(lower)) return 90 * 60
        var total = 0
        val w = Lang.words(lower)
        for (i in w.indices) {
            val n = numberAt(w, i) ?: continue
            val unit = w.getOrNull(i + 1) ?: continue
            total += when {
                unit.startsWith("sec") || unit == "second" -> n
                unit.startsWith("min") || unit == "minat" || unit == "mint" -> n * 60
                unit.startsWith("hour") || unit.startsWith("ghant") || unit == "hr" -> n * 3600
                else -> 0
            }
        }
        return total.takeIf { it > 0 }
    }

    /** "5 baje yaad dilana ki X", "10 minute baad yaad dilana ki X", "remind me at 6 pm to X", "remind me in 20 minutes to X". */
    fun parseReminder(text: String): BrainResult? {
        val lower = text.lowercase()
        if (!Regex("yaad dila|yad dila|yaad dilana|remind me|reminder|yaad karwa|yaad kara").containsMatchIn(lower)) return null
        // What to remind: after "ki / to / that / about"
        val what = Regex("(?:\\s(?:ki|ke|to|that|about)\\s|:\\s*)(.+)$", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotBlank() } ?: return null
        val whenPart = lower.substringBefore(what.lowercase())
        val p = JSONObject().put("text", what)
        val inSecs = if (Regex("baad|later|\\bin\\s+\\d|\\bmein\\b|\\bme\\b").containsMatchIn(whenPart)) parseDuration(whenPart) else null
        if (inSecs != null) {
            p.put("in_seconds", inSecs)
        } else {
            val clock = parseClock(whenPart) ?: return BrainResult("remind", p, "", Lang.detect(text)) // time missing -> Jarvis asks
            p.put("hour", clock.first).put("minute", clock.second)
            // No subah/shaam/am/pm said: Jarvis picks the next sensible time ("5 baje" at 2 PM = 5 PM)
            val explicit = Regex("subah|savere|morning|\\bam\\b|\\bpm\\b|shaam|sham|raat|night|evening|dopahar|afternoon").containsMatchIn(whenPart)
            if (!explicit) p.put("guess_pm", true)
            if (Regex("\\bkal\\b|tomorrow").containsMatchIn(whenPart)) p.put("day", "tomorrow")
        }
        return BrainResult("remind", p, "", Lang.detect(text))
    }

    // ------------------------------------------------------------------ compatibility

    /** Old names, kept for the rest of the app. */
    fun parseFast(text: String): BrainResult? = parse(text)
    fun parseOffline(text: String): BrainResult? = parse(text)
}
