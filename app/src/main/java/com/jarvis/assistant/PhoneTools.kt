package com.jarvis.assistant

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.anthropic.core.JsonValue
import com.anthropic.models.messages.Tool
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/** A tool Claude can call: its JSON schema plus the code that runs it on the phone. */
class PhoneTool(
    val name: String,
    val description: String,
    val properties: Map<String, Map<String, Any>>,
    val required: List<String> = emptyList(),
    val run: suspend (args: Map<String, Any?>) -> String,
) {
    fun toApiTool(): Tool = Tool.builder()
        .name(name)
        .description(description)
        .inputSchema(
            Tool.InputSchema.builder()
                .properties(
                    Tool.InputSchema.Properties.builder().apply {
                        properties.forEach { (k, v) -> putAdditionalProperty(k, JsonValue.from(v)) }
                    }.build()
                )
                .required(required)
                .build()
        )
        .build()
}

/**
 * Everything Claude can do on the phone.
 * [ask] speaks a question to the user and returns their spoken answer (or null).
 */
class PhoneTools(private val context: Context, private val ask: suspend (String) -> String?) {

    private val accessibilityOff =
        "Phone control is off. Tell the user to enable 'Jarvis phone control' in Settings > Accessibility."

    private fun svc() = PhoneControlService.instance

    private fun str(a: Map<String, Any?>, k: String) = a[k]?.toString()?.trim().orEmpty()
    private fun int(a: Map<String, Any?>, k: String) = (a[k] as? Number)?.toInt() ?: a[k]?.toString()?.toDoubleOrNull()?.toInt()
    private fun bool(a: Map<String, Any?>, k: String) = a[k] as? Boolean ?: (a[k]?.toString() == "true")

    private fun p(type: String, desc: String, extra: Map<String, Any> = emptyMap()) =
        mapOf("type" to type, "description" to desc) + extra

    val all: List<PhoneTool> = listOf(
        PhoneTool(
            "get_screen",
            "Read what is currently on the phone screen. Returns numbered UI elements with their text, " +
                "type, state and center coordinates. Call this before tapping or typing, and again after " +
                "any action that changes the screen, because element numbers change.",
            emptyMap(),
        ) { _ -> svc()?.describeScreen() ?: accessibilityOff },

        PhoneTool(
            "tap",
            "Tap a numbered element from the latest get_screen result. Set long_press for a long press.",
            mapOf(
                "element" to p("integer", "Element number from get_screen"),
                "long_press" to p("boolean", "Long-press instead of tap"),
            ),
            listOf("element"),
        ) { a ->
            val s = svc() ?: return@PhoneTool accessibilityOff
            val id = int(a, "element") ?: return@PhoneTool "Missing element number."
            s.tapElement(id, bool(a, "long_press")).also { delay(700) }
        },

        PhoneTool(
            "tap_point",
            "Tap at exact screen coordinates in pixels. Use only when the target has no element number.",
            mapOf("x" to p("integer", "X in pixels"), "y" to p("integer", "Y in pixels")),
            listOf("x", "y"),
        ) { a ->
            val s = svc() ?: return@PhoneTool accessibilityOff
            val ok = s.gestureTap((int(a, "x") ?: 0).toFloat(), (int(a, "y") ?: 0).toFloat())
            delay(700)
            if (ok) "Tapped." else "Tap failed."
        },

        PhoneTool(
            "type_text",
            "Type text into an editable field. Replaces the field's current text. If element is omitted, " +
                "types into the focused field. Set submit to press the keyboard's enter/search key.",
            mapOf(
                "text" to p("string", "Text to type"),
                "element" to p("integer", "Element number of the editable field"),
                "submit" to p("boolean", "Press enter after typing"),
            ),
            listOf("text"),
        ) { a ->
            val s = svc() ?: return@PhoneTool accessibilityOff
            s.typeText(int(a, "element"), str(a, "text"), bool(a, "submit")).also { delay(500) }
        },

        PhoneTool(
            "scroll",
            "Scroll the screen or a scrollable element. 'down' reveals content further down the list.",
            mapOf(
                "direction" to p("string", "Direction", mapOf("enum" to listOf("up", "down", "left", "right"))),
                "element" to p("integer", "Optional scrollable element number"),
            ),
            listOf("direction"),
        ) { a ->
            val s = svc() ?: return@PhoneTool accessibilityOff
            s.scroll(str(a, "direction"), int(a, "element")).also { delay(600) }
        },

        PhoneTool(
            "swipe",
            "Swipe from one point to another, in pixels.",
            mapOf(
                "x1" to p("integer", "Start X"), "y1" to p("integer", "Start Y"),
                "x2" to p("integer", "End X"), "y2" to p("integer", "End Y"),
                "duration_ms" to p("integer", "Duration, default 300"),
            ),
            listOf("x1", "y1", "x2", "y2"),
        ) { a ->
            val s = svc() ?: return@PhoneTool accessibilityOff
            val ok = s.swipe(
                (int(a, "x1") ?: 0).toFloat(), (int(a, "y1") ?: 0).toFloat(),
                (int(a, "x2") ?: 0).toFloat(), (int(a, "y2") ?: 0).toFloat(),
                (int(a, "duration_ms") ?: 300).toLong(),
            )
            delay(600)
            if (ok) "Swiped." else "Swipe failed."
        },

        PhoneTool(
            "press_button",
            "Press a system button or open a system panel.",
            mapOf(
                "button" to p(
                    "string", "Which button",
                    mapOf(
                        "enum" to listOf(
                            "back", "home", "recents", "notifications", "quick_settings",
                            "power_menu", "lock_screen", "screenshot", "split_screen",
                        )
                    ),
                )
            ),
            listOf("button"),
        ) { a ->
            val s = svc() ?: return@PhoneTool accessibilityOff
            s.pressButton(str(a, "button")).also { delay(700) }
        },

        PhoneTool(
            "open_app",
            "Open an installed app by its name (for example 'WhatsApp', 'YouTube', 'Camera', 'Settings').",
            mapOf("name" to p("string", "App name")),
            listOf("name"),
        ) { a -> openApp(str(a, "name")).also { delay(1200) } },

        PhoneTool(
            "list_apps",
            "List installed launchable apps whose name contains the query (empty query lists all).",
            mapOf("query" to p("string", "Part of the app name")),
        ) { a ->
            val q = str(a, "query").lowercase()
            launchableApps().map { it.first }.filter { q.isEmpty() || it.lowercase().contains(q) }
                .sorted().joinToString(", ").ifEmpty { "No matching apps." }
        },

        PhoneTool(
            "open_url",
            "Open a web address or deep link (https://..., tel:, mailto:, geo:, market://, etc.).",
            mapOf("url" to p("string", "URL to open")),
            listOf("url"),
        ) { a -> startIntent(Intent(Intent.ACTION_VIEW, Uri.parse(str(a, "url"))), "Opened.").also { delay(1200) } },

        PhoneTool(
            "web_search",
            "Open a web search for the query in the default search app/browser.",
            mapOf("query" to p("string", "Search query")),
            listOf("query"),
        ) { a ->
            val q = str(a, "query")
            val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)
            val r = startIntent(intent, "Searching.")
            if (r == "Searching.") r else startIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))), "Searching."
            )
        },

        PhoneTool(
            "call",
            "Place a phone call to a contact name or a phone number.",
            mapOf("who" to p("string", "Contact name or phone number")),
            listOf("who"),
        ) { a -> call(str(a, "who")) },

        PhoneTool(
            "send_sms",
            "Send a text message (SMS) to a contact name or number. Confirm with the user before sending " +
                "unless they already dictated the exact message and recipient.",
            mapOf("to" to p("string", "Contact name or phone number"), "message" to p("string", "Message text")),
            listOf("to", "message"),
        ) { a -> sendSms(str(a, "to"), str(a, "message")) },

        PhoneTool(
            "set_alarm",
            "Set an alarm in the clock app.",
            mapOf(
                "hour" to p("integer", "Hour 0-23"),
                "minute" to p("integer", "Minute 0-59"),
                "label" to p("string", "Optional label"),
            ),
            listOf("hour", "minute"),
        ) { a ->
            val i = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, int(a, "hour") ?: 7)
                .putExtra(AlarmClock.EXTRA_MINUTES, int(a, "minute") ?: 0)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            str(a, "label").takeIf { it.isNotEmpty() }?.let { i.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            startIntent(i, "Alarm set.")
        },

        PhoneTool(
            "set_timer",
            "Start a countdown timer.",
            mapOf("seconds" to p("integer", "Length in seconds"), "label" to p("string", "Optional label")),
            listOf("seconds"),
        ) { a ->
            val i = Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, int(a, "seconds") ?: 60)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            str(a, "label").takeIf { it.isNotEmpty() }?.let { i.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            startIntent(i, "Timer started.")
        },

        PhoneTool(
            "flashlight",
            "Turn the flashlight (torch) on or off.",
            mapOf("on" to p("boolean", "true to turn on, false to turn off")),
            listOf("on"),
        ) { a -> torch(bool(a, "on")) },

        PhoneTool(
            "volume",
            "Change volume. stream: media, ring, alarm, notification. action: up, down, mute, unmute, max, or set (with level 0-100).",
            mapOf(
                "stream" to p("string", "Which volume", mapOf("enum" to listOf("media", "ring", "alarm", "notification"))),
                "action" to p("string", "What to do", mapOf("enum" to listOf("up", "down", "mute", "unmute", "max", "set"))),
                "level" to p("integer", "Percent 0-100 when action is set"),
            ),
            listOf("action"),
        ) { a -> volume(str(a, "stream").ifEmpty { "media" }, str(a, "action"), int(a, "level")) },

        PhoneTool(
            "media_control",
            "Control whatever app is playing music or video.",
            mapOf("action" to p("string", "Action", mapOf("enum" to listOf("play", "pause", "play_pause", "next", "previous", "stop")))),
            listOf("action"),
        ) { a -> media(str(a, "action")) },

        PhoneTool(
            "open_settings",
            "Open a settings screen. page: main, wifi, bluetooth, display, sound, battery, apps, location, " +
                "airplane, internet, nfc, data_usage, accessibility, default_apps, date, hotspot.",
            mapOf("page" to p("string", "Settings page")),
            listOf("page"),
        ) { a -> openSettings(str(a, "page")).also { delay(1000) } },

        PhoneTool(
            "device_status",
            "Get the current date and time, battery level, charging state and the app on screen.",
            emptyMap(),
        ) { _ -> status() },

        PhoneTool(
            "ask_user",
            "Speak a short question to the user and wait for their spoken reply. Use it to confirm before " +
                "anything risky (sending messages, payments, deleting, posting) or when the request is ambiguous.",
            mapOf("question" to p("string", "The question to say out loud")),
            listOf("question"),
        ) { a -> ask(str(a, "question"))?.let { "User said: $it" } ?: "No answer heard." },

        PhoneTool(
            "wait",
            "Wait for the screen to finish loading.",
            mapOf("seconds" to p("number", "Seconds to wait, max 10")),
        ) { a ->
            val s = (a["seconds"] as? Number)?.toDouble() ?: 1.5
            delay((s.coerceIn(0.2, 10.0) * 1000).toLong()); "Waited."
        },
    )

    private val byName = all.associateBy { it.name }

    suspend fun execute(name: String, args: Map<String, Any?>): String {
        val tool = byName[name] ?: return "Unknown tool $name."
        return try {
            tool.run(args)
        } catch (e: SecurityException) {
            "Permission missing: ${e.message}. Ask the user to grant it in the Jarvis app."
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun startIntent(intent: Intent, ok: String): String = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        ok
    } catch (e: ActivityNotFoundException) {
        "No app can handle that."
    }

    private fun launchableApps(): List<Pair<String, String>> {
        val pm = context.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0).map {
            it.loadLabel(pm).toString() to it.activityInfo.packageName
        }.distinct()
    }

    private fun openApp(name: String): String {
        val q = name.lowercase().trim()
        val apps = launchableApps()
        val match = apps.firstOrNull { it.first.lowercase() == q }
            ?: apps.firstOrNull { it.first.lowercase().startsWith(q) }
            ?: apps.firstOrNull { it.first.lowercase().contains(q) }
            ?: apps.firstOrNull { it.second.lowercase().contains(q.replace(" ", "")) }
            ?: return "No app named '$name'. Use list_apps to see what is installed."
        val intent = context.packageManager.getLaunchIntentForPackage(match.second)
            ?: return "Cannot open ${match.first}."
        return startIntent(intent, "Opened ${match.first}.")
    }

    private fun granted(perm: String) =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    /** Turns a contact name into a phone number; returns the input if it already looks like a number. */
    private fun resolveNumber(who: String): Pair<String, String>? {
        if (who.any { it.isDigit() } && who.count { it.isDigit() } >= 3 && who.none { it.isLetter() }) {
            return who to who
        }
        if (!granted(android.Manifest.permission.READ_CONTACTS)) return null
        val cr = context.contentResolver
        cr.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$who%"),
            null,
        )?.use { c ->
            if (c.moveToFirst()) return c.getString(0) to c.getString(1)
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun call(who: String): String {
        val (name, number) = resolveNumber(who)
            ?: return if (!granted(android.Manifest.permission.READ_CONTACTS))
                "Contacts permission not granted; ask for a number instead."
            else "No contact matching '$who'."
        val action = if (granted(android.Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val r = startIntent(Intent(action, Uri.parse("tel:" + Uri.encode(number))), "ok")
        return if (r != "ok") r
        else if (action == Intent.ACTION_CALL) "Calling $name ($number)."
        else "Opened the dialer for $name; the user must press call (phone permission not granted)."
    }

    private fun sendSms(to: String, message: String): String {
        val (name, number) = resolveNumber(to) ?: return "No contact matching '$to'."
        if (!granted(android.Manifest.permission.SEND_SMS)) {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", message)
            return startIntent(i, "Opened the messaging app with the text filled in for $name; tap send.")
        }
        val sms: SmsManager = if (android.os.Build.VERSION.SDK_INT >= 31)
            context.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
        sms.sendMultipartTextMessage(number, null, sms.divideMessage(message), null, null)
        return "Sent text to $name."
    }

    private fun torch(on: Boolean): String {
        val cm = context.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "This phone has no flashlight."
        cm.setTorchMode(id, on)
        return if (on) "Flashlight on." else "Flashlight off."
    }

    private fun volume(stream: String, action: String, level: Int?): String {
        val am = context.getSystemService(AudioManager::class.java)
        val s = when (stream) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "notification" -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        val max = am.getStreamMaxVolume(s)
        return try {
            when (action) {
                "up" -> am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                "down" -> am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                "mute" -> am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                "unmute" -> am.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                "max" -> am.setStreamVolume(s, max, AudioManager.FLAG_SHOW_UI)
                "set" -> am.setStreamVolume(s, ((level ?: 50).coerceIn(0, 100) * max) / 100, AudioManager.FLAG_SHOW_UI)
                else -> return "Unknown action."
            }
            "Volume ($stream) now ${am.getStreamVolume(s) * 100 / max}%."
        } catch (e: SecurityException) {
            "Do Not Disturb is blocking that volume change."
        }
    }

    private fun media(action: String): String {
        val am = context.getSystemService(AudioManager::class.java)
        val code = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return "Sent $action."
    }

    private fun openSettings(page: String): String {
        val action = when (page.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "internet", "mobile_data" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            "nfc" -> Settings.ACTION_NFC_SETTINGS
            "data_usage" -> Settings.ACTION_DATA_USAGE_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "default_apps" -> Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS
            "date" -> Settings.ACTION_DATE_SETTINGS
            "hotspot" -> Settings.ACTION_WIRELESS_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return startIntent(Intent(action), "Opened $page settings.")
    }

    private fun status(): String {
        val bm = context.getSystemService(BatteryManager::class.java)
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = bm.isCharging
        val now = DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(Date())
        val app = svc()?.currentPackage() ?: "unknown"
        return "Now: $now. Battery $pct%${if (charging) ", charging" else ""}. App on screen: $app."
    }
}
