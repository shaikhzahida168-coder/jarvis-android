package com.jarvis.assistant.actions

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.brain.BrainResult
import com.jarvis.assistant.brain.Lang
import com.jarvis.assistant.data.Memory
import com.jarvis.assistant.service.JarvisNotificationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What to do after an action.
 * @param say      sentence Jarvis speaks
 * @param after    runs AFTER speaking (e.g. place the call once "Calling mummy" was said)
 * @param followUp Jarvis asked a question and should listen for your answer
 * @param screenGoal hand over to the screen agent (Phase 4) with this goal
 */
data class Outcome(
    val say: String,
    val after: (suspend () -> Unit)? = null,
    val followUp: Boolean = false,
    val screenGoal: String? = null,
    /** Answer this from the live internet after speaking [say] (weather, scores, news...). */
    val liveQuery: String? = null,
)

/**
 * Turns the understood intent into a real phone action (Phase 3).
 * [confirm] speaks a question and returns true only if you say yes.
 */
class ActionExecutor(private val context: Context) {

    val apps = AppFinder(context)
    private val contacts = ContactFinder(context)

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    private fun start(intent: Intent): Boolean =
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    suspend fun execute(r: BrainResult, confirm: suspend (String) -> Boolean): Outcome {
        val lang = r.lang
        val p = r.params
        fun say(hinglish: String, english: String) = Lang.pick(lang, hinglish, english)
        val reply = r.reply

        return when (r.intent) {
            "open_app" -> openApp(p.optString("app"), lang, reply)

            "call" -> {
                val who = p.optString("contact")
                val found = findContact(who) ?: return contactProblem(who, lang)
                if (found.size > 1) {
                    return Outcome(say("Kisko call karun: ${found.take(3).joinToString(" ya ") { it.name }}?",
                        "Which one should I call: ${found.take(3).joinToString(" or ") { it.name }}?"), followUp = true)
                }
                val c = found[0]
                if (!confirm(say("${c.name} ko call karun?", "Call ${c.name}?"))) {
                    return Outcome(say("Theek hai, call cancel.", "Okay, call cancelled."))
                }
                Outcome(say("${c.name} ko call kar raha hoon.", "Calling ${c.name}."), after = { placeCall(c.number) })
            }

            "send_sms" -> {
                val who = p.optString("contact")
                val message = p.optString("message")
                if (message.isBlank()) return Outcome(say("Kya message bhejna hai?", "What should the message say?"), followUp = true)
                val found = findContact(who) ?: return contactProblem(who, lang)
                if (found.size > 1) return Outcome(say("Kisko bhejna hai: ${found.take(3).joinToString(" ya ") { it.name }}?",
                    "Which one: ${found.take(3).joinToString(" or ") { it.name }}?"), followUp = true)
                val c = found[0]
                if (!confirm(say("${c.name} ko SMS bhejun: \"$message\"?", "Send SMS to ${c.name}: \"$message\"?"))) {
                    return Outcome(say("Theek hai, nahi bheja.", "Okay, not sent."))
                }
                if (sendSms(c.number, message)) Outcome(say("SMS bhej diya.", "SMS sent."))
                else Outcome(say("SMS nahi bhej paya. SMS permission check kijiye.", "Couldn't send the SMS. Please check the SMS permission."))
            }

            "send_whatsapp" -> {
                val who = p.optString("contact")
                val message = p.optString("message")
                if (message.isBlank()) return Outcome(say("WhatsApp pe kya message bhejna hai?", "What should the WhatsApp message say?"), followUp = true)
                val found = findContact(who) ?: return contactProblem(who, lang)
                if (found.size > 1) return Outcome(say("Kisko bhejna hai: ${found.take(3).joinToString(" ya ") { it.name }}?",
                    "Which one: ${found.take(3).joinToString(" or ") { it.name }}?"), followUp = true)
                val c = found[0]
                if (!confirm(say("${c.name} ko WhatsApp bhejun: \"$message\"?", "Send WhatsApp to ${c.name}: \"$message\"?"))) {
                    return Outcome(say("Theek hai, nahi bheja.", "Okay, not sent."))
                }
                sendWhatsApp(c, message, lang)
            }

            "set_alarm" -> {
                val hour = p.optInt("hour", -1)
                val minute = p.optInt("minute", 0).coerceIn(0, 59)
                if (hour !in 0..23) return Outcome(say("Kitne baje ka alarm lagaun?", "What time should I set the alarm for?"), followUp = true)
                val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, p.optString("label").ifBlank { "Jarvis" })
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                val time = String.format(Locale.US, "%d:%02d %s", if (hour % 12 == 0) 12 else hour % 12, minute, if (hour < 12) "AM" else "PM")
                if (start(intent)) Outcome(say("$time ka alarm laga diya.", "Alarm set for $time."))
                else Outcome(say("Clock app nahi mila.", "I couldn't find a clock app."))
            }

            "set_timer" -> {
                val seconds = p.optInt("seconds", 0)
                if (seconds <= 0) return Outcome(say("Kitne minute ka timer?", "For how long?"), followUp = true)
                val intent = Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                val len = if (seconds % 60 == 0) "${seconds / 60} minute" else "$seconds second"
                if (start(intent)) Outcome(say("$len ka timer shuru.", "Timer set for $len${if (seconds == 60 || seconds == 1) "" else "s"}."))
                else Outcome(say("Timer nahi laga paya.", "I couldn't set the timer."))
            }

            "torch" -> {
                val on = p.optBoolean("on", true)
                if (setTorch(on)) Outcome(reply.ifBlank { if (on) say("Torch on.", "Torch on.") else say("Torch off.", "Torch off.") })
                else Outcome(say("Torch nahi chal paya.", "I couldn't control the torch."))
            }

            "volume" -> {
                changeVolume(p.optString("action", "up"))
                Outcome(reply.ifBlank { say("Ho gaya.", "Done.") })
            }

            "open_settings" -> {
                val action = if (p.optString("page") == "bluetooth") Settings.ACTION_BLUETOOTH_SETTINGS else Settings.ACTION_WIFI_SETTINGS
                start(Intent(action))
                Outcome(reply.ifBlank { say("Settings khol di.", "Opening settings.") })
            }

            "play_youtube" -> {
                val q = p.optString("query")
                val yt = Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", q)
                val opened = start(yt) ||
                    start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))))
                if (!opened) return Outcome(say("YouTube nahi khul paya.", "I couldn't open YouTube."))
                // With Accessibility on, Jarvis also taps the first video.
                if (p.optBoolean("play", true) && JarvisAccessibilityService.isRunning()) {
                    Outcome(reply.ifBlank { say("YouTube pe $q chala raha hoon.", "Playing $q on YouTube.") },
                        screenGoal = "YouTube search results for \"$q\" are open (or opening). Tap the first real video result " +
                            "(not an ad, not Shorts) so it starts playing, then finish with done.")
                } else {
                    Outcome(say("YouTube pe $q search kar diya.", "Searched YouTube for $q."))
                }
            }

            "web_search" -> {
                val q = p.optString("query")
                val ok = start(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)) ||
                    start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))))
                Outcome(if (ok) reply.ifBlank { say("$q search kar raha hoon.", "Searching for $q.") } else say("Search nahi khul paya.", "Couldn't open search."))
            }

            "navigate" -> {
                val place = p.optString("place")
                if (place.isBlank()) return Outcome(say("Kahan jaana hai?", "Where to?"), followUp = true)
                val ok = start(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place)))) ||
                    start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))))
                Outcome(if (ok) reply.ifBlank { say("$place ka rasta dikha raha hoon.", "Navigating to $place.") } else say("Maps nahi khul paya.", "Couldn't open Maps."))
            }

            "app_search" -> appSearch(p.optString("app"), p.optString("query"), lang, reply)

            "remember" -> {
                val fact = p.optString("fact")
                if (fact.isNotBlank()) Memory.add(fact)
                Outcome(reply.ifBlank { say("Yaad rakh liya, sir.", "Noted, sir.") })
            }

            "recall" -> {
                val facts = Memory.facts.toList()
                Outcome(
                    if (facts.isEmpty()) say("Abhi mujhe aapke baare mein kuch yaad nahi hai. Boliye 'yaad rakhna ki...'", "I don't have anything saved yet. Say 'remember that...'.")
                    else say("Mujhe yaad hai: ", "I remember: ") + facts.takeLast(5).joinToString(". "),
                )
            }

            "stop" -> Outcome("")

            "live_answer" -> {
                val q = p.optString("query").ifBlank { reply }
                Outcome(reply.ifBlank { say("Ek second sir.", "One moment, sir.") }, liveQuery = q)
            }

            "remind" -> remind(p, lang)

            "read_messages" -> readMessages(lang)

            "reply_message" -> {
                val msg = p.optString("message")
                if (msg.isBlank()) return Outcome(say("Kya reply karun?", "What should I reply?"), followUp = true)
                if (!JarvisNotificationListener.isRunning()) return Outcome(notifAccessHelp(lang))
                val target = JarvisNotificationListener.findFrom(p.optString("contact"))
                    ?: return Outcome(say("Reply karne layak koi message nahi mila.", "I couldn't find a message to reply to."))
                if (!confirm(say("${target.sender} ko ${target.app} pe reply karun: \"$msg\"?", "Reply to ${target.sender} on ${target.app}: \"$msg\"?"))) {
                    return Outcome(say("Theek hai, nahi bheja.", "Okay, not sent."))
                }
                if (JarvisNotificationListener.reply(target, msg)) Outcome(say("Reply bhej diya.", "Reply sent."))
                else Outcome(say("Reply nahi bhej paya.", "Couldn't send the reply."))
            }

            "tell_time" -> {
                val time = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date())
                Outcome(say("Abhi $time ho rahe hain, sir.", "It's $time, sir."))
            }

            "tell_date" -> {
                val date = SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(Date())
                Outcome(say("Aaj $date hai.", "Today is $date."))
            }

            "tell_battery" -> {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                val charging = bm.isCharging
                Outcome(say("Battery $pct percent hai${if (charging) ", charge ho rahi hai" else ""}.",
                    "Battery is at $pct percent${if (charging) " and charging" else ""}."))
            }

            "screen_task" -> {
                val goal = p.optString("goal").ifBlank { reply }
                if (!JarvisAccessibilityService.isRunning()) {
                    Outcome(say("Iske liye Jarvis Accessibility on karna hoga. Setup screen mein 'Accessibility' dabaiye.",
                        "For that, please turn on Jarvis in Accessibility settings. Open the Setup screen and tap 'Accessibility'."))
                } else {
                    Outcome(reply, screenGoal = goal)
                }
            }

            "refuse" -> Outcome(reply.ifBlank { Safety.bankingRefusal(lang) })
            "unclear" -> Outcome(reply.ifBlank { say("Maaf kijiye, thoda aur bataiye?", "Sorry, could you tell me a bit more?") }, followUp = true)
            else -> Outcome(reply) // chat
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun notifAccessHelp(lang: String) = Lang.pick(
        lang,
        "Iske liye Notification access chahiye. Setup screen mein 'Notification access' on kijiye.",
        "I need Notification access for that. Turn it on in the Setup screen.",
    )

    /** "5 baje yaad dilana ki ..." -> schedules a spoken reminder. */
    private fun remind(p: org.json.JSONObject, lang: String): Outcome {
        fun say(h: String, e: String) = Lang.pick(lang, h, e)
        val text = p.optString("text").trim()
        if (text.isBlank()) return Outcome(say("Kis baat ka reminder lagaun?", "What should I remind you about?"), followUp = true)
        val now = java.util.Calendar.getInstance()
        val at: Long = when {
            p.has("in_seconds") -> System.currentTimeMillis() + p.optLong("in_seconds") * 1000
            p.has("hour") -> {
                var hour = p.optInt("hour")
                val minute = p.optInt("minute", 0)
                val cal = java.util.Calendar.getInstance().apply {
                    set(java.util.Calendar.HOUR_OF_DAY, hour); set(java.util.Calendar.MINUTE, minute); set(java.util.Calendar.SECOND, 0)
                }
                if (p.optString("day") == "tomorrow") cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                else if (cal.before(now)) {
                    // "5 baje" said at 2 PM means 5 PM today, not 5 AM tomorrow
                    if (p.optBoolean("guess_pm") && hour < 12) {
                        cal.set(java.util.Calendar.HOUR_OF_DAY, hour + 12)
                        if (cal.before(now)) { cal.set(java.util.Calendar.HOUR_OF_DAY, hour); cal.add(java.util.Calendar.DAY_OF_YEAR, 1) }
                    } else cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                }
                cal.timeInMillis
            }
            else -> return Outcome(say("Kitne baje yaad dilaun?", "What time should I remind you?"), followUp = true)
        }
        com.jarvis.assistant.proactive.Reminders.add(context, at, text)
        val time = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(at))
        val dayWord = if (java.util.Calendar.getInstance().apply { timeInMillis = at }.get(java.util.Calendar.DAY_OF_YEAR) != now.get(java.util.Calendar.DAY_OF_YEAR)) say(" kal", " tomorrow") else ""
        return Outcome(say("Theek hai sir,$dayWord $time pe yaad dila dunga.", "Okay sir, I'll remind you at $time$dayWord."))
    }

    /** Reads out the newest unread messages from notifications. */
    private fun readMessages(lang: String): Outcome {
        fun say(h: String, e: String) = Lang.pick(lang, h, e)
        if (!JarvisNotificationListener.isRunning()) return Outcome(notifAccessHelp(lang))
        val unread = JarvisNotificationListener.messages(onlyUnread = true).take(5)
        if (unread.isEmpty()) return Outcome(say("Koi naya message nahi hai, sir.", "No new messages, sir."))
        JarvisNotificationListener.markRead(unread)
        val lines = unread.joinToString(" ") { m ->
            say("${m.sender} ne ${m.app} pe likha: ${m.text.take(160)}.", "${m.sender} on ${m.app}: ${m.text.take(160)}.")
        }
        return Outcome(say("${unread.size} naye message. ", "${unread.size} new messages. ") + lines)
    }

    /** Search inside an app: direct links where possible, otherwise the screen agent types it. */
    private fun appSearch(appName: String, query: String, lang: String, reply: String): Outcome {
        fun say(h: String, e: String) = Lang.pick(lang, h, e)
        if (query.isBlank()) return openApp(appName, lang, reply)
        val a = appName.lowercase()
        val q = Uri.encode(query)
        val direct: Intent? = when {
            a.contains("play store") || a.contains("playstore") -> Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$q"))
            a.contains("spotify") -> Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:$query"))
            a.contains("map") -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))
            a.contains("amazon") -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.amazon.in/s?k=$q"))
            a.contains("flipkart") -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.flipkart.com/search?q=$q"))
            a.contains("google") || a.contains("chrome") -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$q"))
            else -> null
        }
        if (direct != null && start(direct)) return Outcome(reply.ifBlank { say("$query search kar diya.", "Searched for $query.") })

        val app = apps.find(appName) ?: return Outcome(say("$appName naam ka app nahi mila.", "I couldn't find an app called $appName."))
        if (Safety.isBlockedApp(app.packageName, app.label)) return Outcome(Safety.bankingRefusal(lang))
        if (!apps.launch(app)) return Outcome(say("${app.label} nahi khul paya.", "Couldn't open ${app.label}."))
        return if (JarvisAccessibilityService.isRunning()) {
            Outcome(
                reply.ifBlank { say("${app.label} mein $query search kar raha hoon.", "Searching ${app.label} for $query.") },
                screenGoal = "${app.label} is open. Open its search (tap the search icon/tab or search bar), type \"$query\" " +
                    "and submit the search so results show. Then finish with done.",
            )
        } else {
            Outcome(say("${app.label} khol diya. Search ke liye Accessibility on kijiye.", "Opened ${app.label}. Turn on Accessibility so I can search inside apps."))
        }
    }

    private fun openApp(name: String, lang: String, reply: String): Outcome {
        fun say(h: String, e: String) = Lang.pick(lang, h, e)
        if (name.isBlank()) return Outcome(say("Kaunsa app kholun?", "Which app should I open?"), followUp = true)
        val app = apps.find(name) ?: return Outcome(say("$name naam ka app nahi mila.", "I couldn't find an app called $name."))
        if (Safety.isBlockedApp(app.packageName, app.label)) return Outcome(Safety.bankingRefusal(lang))
        return if (apps.launch(app)) Outcome(reply.ifBlank { say("${app.label} khol diya.", "Opened ${app.label}.") })
        else Outcome(say("${app.label} nahi khul paya.", "Couldn't open ${app.label}."))
    }

    /** null = no contacts permission / nothing found (see contactProblem). */
    private suspend fun findContact(who: String): List<PhoneContact>? {
        if (who.isBlank() || !contacts.hasPermission()) return null
        // Reading contacts can take a moment: do it off the main thread.
        return withContext(Dispatchers.IO) { contacts.find(who) }.ifEmpty { null }
    }

    private fun contactProblem(who: String, lang: String): Outcome {
        fun say(h: String, e: String) = Lang.pick(lang, h, e)
        return when {
            !contacts.hasPermission() -> Outcome(say("Contacts permission chahiye. Setup screen mein Contacts allow kijiye.",
                "I need the Contacts permission. Please allow it on the Setup screen."))
            who.isBlank() -> Outcome(say("Kisko?", "Who?"), followUp = true)
            else -> Outcome(say("$who naam ka contact nahi mila.", "I couldn't find a contact called $who."))
        }
    }

    private fun placeCall(number: String) {
        val uri = Uri.parse("tel:" + Uri.encode(number))
        if (granted(Manifest.permission.CALL_PHONE)) {
            if (!start(Intent(Intent.ACTION_CALL, uri))) start(Intent(Intent.ACTION_DIAL, uri))
        } else {
            start(Intent(Intent.ACTION_DIAL, uri)) // opens the dialer; you press call
        }
    }

    private fun sendSms(number: String, message: String): Boolean {
        if (!granted(Manifest.permission.SEND_SMS)) {
            // No permission: open the SMS app with the text filled in instead.
            return start(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", message))
        }
        return runCatching {
            val sms = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(SmsManager::class.java)
            else @Suppress("DEPRECATION") SmsManager.getDefault()
            val parts = sms.divideMessage(message)
            sms.sendMultipartTextMessage(number, null, parts, null, null)
        }.isSuccess
    }

    private suspend fun sendWhatsApp(c: PhoneContact, message: String, lang: String): Outcome {
        fun say(h: String, e: String) = Lang.pick(lang, h, e)
        val uri = Uri.parse("https://wa.me/${Matching.waNumber(c.number)}?text=${Uri.encode(message)}")
        val opened = start(Intent(Intent.ACTION_VIEW, uri).setPackage("com.whatsapp")) ||
            start(Intent(Intent.ACTION_VIEW, uri).setPackage("com.whatsapp.w4b")) ||
            start(Intent(Intent.ACTION_VIEW, uri))
        if (!opened) return Outcome(say("WhatsApp nahi khul paya.", "Couldn't open WhatsApp."))

        // You already said yes, so with Accessibility on we press "Send" for you.
        val service = JarvisAccessibilityService.instance
            ?: return Outcome(say("Message likh diya hai, bas send dabaiye.", "The message is ready, just tap send."))
        repeat(10) {
            delay(800)
            if (service.tapByDescription(listOf("Send", "भेजें"), packagePrefix = "com.whatsapp")) {
                return Outcome(say("${c.name} ko WhatsApp bhej diya.", "WhatsApp sent to ${c.name}."))
            }
        }
        return Outcome(say("Message likh diya, par send button nahi mila. Please send dabaiye.",
            "The message is typed, but I couldn't find the send button. Please tap send."))
    }

    private fun setTorch(on: Boolean): Boolean = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull { id ->
            val ch = cm.getCameraCharacteristics(id)
            ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        ?: return false
        cm.setTorchMode(id, on)
        true
    }.getOrDefault(false)

    private fun changeVolume(action: String) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = AudioManager.STREAM_MUSIC
        val flags = AudioManager.FLAG_SHOW_UI
        runCatching {
            when (action) {
                "down" -> repeat(2) { am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, flags) }
                "mute" -> am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, flags)
                "unmute" -> am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, flags)
                "max" -> am.setStreamVolume(stream, am.getStreamMaxVolume(stream), flags)
                else -> repeat(2) { am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, flags) }
            }
        }
    }
}
