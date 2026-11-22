# Jarvis – personal Android voice assistant

A Hinglish + English voice assistant for Android. Built for the **vivo V40 5G**
(Funtouch OS / OriginOS, Android 14+), and works on most Android 8+ phones.

- Talk in **Hinglish or English**: "WhatsApp kholo", "mummy ko call karo",
  "torch on kar do", "kal subah 6 baje ka alarm laga do".
- **Instant**: most phone commands are understood on the phone itself (~0.1 s, even offline),
  several at once ("torch on karo aur volume full karo"). Questions go to a very fast AI (Groq).
- Replies in the **same style** you spoke, instantly, in the phone's own voice (pick the deepest male voice).
- **Memory**: "yaad rakhna ki mera birthday 5 June ko hai" – Jarvis remembers you.
- **Phone actions**: open apps, call, SMS, WhatsApp, alarms, timers, torch, volume,
  Wi-Fi/Bluetooth settings, YouTube, web search, time/date/battery.
- **Full phone control** (Accessibility): reads the screen and taps, types and scrolls for you.
- **"Hey Jarvis"** hands-free, fully offline wake word.
- **Safety**: never touches password fields or banking/UPI apps, and always asks before
  sending, calling, deleting or paying.

---

## 1. Get the APK (no PC needed)

The app is built automatically by GitHub every time the code changes.

1. On your phone, open Chrome and log in to **github.com**.
2. Open this repository → tap the **Actions** tab.
3. Tap the newest run with a green ✅ (named **Build Jarvis APK**).
4. Scroll down to **Artifacts** → tap **jarvis-apk**. A `.zip` downloads.
5. Open the **Files** app → **Downloads** → tap the zip → **Extract**.
6. Tap **app-debug.apk** → if asked, allow **Install unknown apps** for Files/Chrome → **Install**.
   - vivo may show a security scan: choose **Install anyway**.

> Updating later: **delete the old `jarvis-apk.zip` and `app-debug.apk` first**, otherwise
> your phone names the new one `jarvis-apk (1).zip` and you may install the old one again.
> Install over the old app (no need to uninstall); your settings are kept.

## 2. First start

1. Open **Jarvis** → allow **Microphone** and **Notifications**.
2. Tap ⚙ **Settings** → paste your **Groq API key** (free: <https://console.groq.com/keys> →
   sign in → *Create API Key* → copy) → tap **Test connection** → then pick a **Voice** and tap **Test voice**.
   Phone commands work even without the key; the key is for questions and conversation.
3. Go back and tap **Setup** (top right) and work through the list until everything is ✓.

## 3. Grant all permissions (Setup screen)

| Permission | Why | How |
|---|---|---|
| Microphone | hear you | **Allow all permissions** button |
| Contacts | "mummy ko call karo" | same button |
| Phone | place calls | same button |
| SMS | send SMS | same button |
| Notifications | bubble / Hey Jarvis notifications | same button |
| Display over other apps | floating bubble | **Allow display over other apps** → Jarvis → ON |
| Accessibility | screen control (Phase 4) | see below |
| Battery optimization | stop Android killing Jarvis | **Ignore battery optimization** → Allow |

### Accessibility + "Allow restricted settings" (Android 13 and newer)

Because Jarvis is installed from a file (not Play Store), Android hides the Accessibility switch
until you allow it once:

1. Setup → **Open App info** (or Settings → Apps → Jarvis).
2. Tap **⋮** (three dots, top-right) → **Allow restricted settings** → confirm with your PIN/fingerprint.
   - If you don't see ⋮: first try to turn on Jarvis in Accessibility once (it will say
     "Restricted setting"), then come back to App info – the ⋮ menu appears.
3. Setup → **Open Accessibility** → **Installed apps / Downloaded apps** → **Jarvis** → **ON** → Allow.

## 4. vivo: stop Jarvis from being killed

vivo closes background apps aggressively. Do all three (buttons are on the Setup screen; vivo menus
differ by version, so the buttons try several pages):

1. **Background power**: Settings → Battery → *Background power consumption management* → Jarvis → **Allow**.
2. **Autostart**: Settings → Apps → *Autostart* (or i Manager → App manager → *Auto-launch*) → Jarvis **ON**.
3. **Ignore battery optimization**: Setup → *Ignore battery optimization* → **Allow**.
4. **Lock Jarvis in Recent apps**: open Recent apps (swipe up and hold), find the Jarvis card,
   pull it **down** (or tap ⋮ / the lock icon) → **Lock** 🔒. A lock icon appears on the card.

## 5. How to use

- **Mic button** in the app (tap again to stop).
- **Type** a command in the box above the mic.
- **Quick Settings tile**: swipe down → edit ✏️ → drag **Jarvis** into the panel.
- **Floating bubble**: Settings → *Floating bubble* ON. Tap = talk, tap while busy = stop, drag to move.
- **"Hey Jarvis"**: Settings → *Listen for "Hey Jarvis"* ON (downloads a ~40 MB offline model once).
  Jarvis answers "Ji sir?" – then say your command. Works over any app (YouTube, Camera, Gallery…).
  *Battery saver* = only listens while the screen is on or charging.

### Stopping Jarvis instantly
Say **"stop"** (with Hey Jarvis on), tap the **bubble**, press **Volume Down** (Accessibility on),
or tap **Stop** in the "Jarvis is working…" notification.

### Example commands
| You say | Jarvis does |
|---|---|
| WhatsApp kholo | opens WhatsApp |
| Mummy ko call karo | finds "Mom/Maa/Mummy" in contacts, asks "call karun?", calls |
| Papa ko WhatsApp karo ki main late aaunga | asks to confirm, sends on WhatsApp |
| Kal subah 6 baje ka alarm laga do | sets a 6:00 AM alarm |
| 10 minute ka timer | starts a timer |
| Torch on kar do / torch band karo | torch on/off (works offline) |
| Volume badhao / mute karo | volume (works offline) |
| Arijit Singh ka gaana chalao | plays on YouTube |
| Time kya hua? / battery kitni hai? | tells you (works offline) |
| Instagram pe reels chalao | screen agent opens Instagram → Reels |

## 6. Safety rules (built in)

- Never reads or types into **password fields**.
- Always asks you by voice before **sending a message, calling, deleting, paying or buying**.
- Never operates **banking, UPI or payment apps** (GPay, PhonePe, Paytm, BHIM, bank apps) – it refuses politely.
- The screen agent stops after **15 steps**.
- Your API key is stored only on your phone (never in GitHub, excluded from backups).

## 7. Troubleshooting

| Problem | Fix |
|---|---|
| "Groq key is wrong (401)" | Copy the key again from console.groq.com/keys and paste it in Settings. |
| "Groq limit reached (429)" | Free plan limit for this minute/day; wait a bit. Phone commands keep working instantly. |
| "No internet for speech recognition" | Speech-to-text uses Google; check internet, update the **Google** app. |
| Voice sounds robotic / female | Settings → Voice: try each `en-in-x-…` voice, lower "Depth" for a deeper voice. Install *Speech Services by Google* for better voices. |
| Jarvis greyed out in Accessibility | Do "Allow restricted settings" (section 3). |
| "Hey Jarvis" stops after a while | Do all of section 4 (vivo battery + autostart + lock in recents). |
| After restart, "Tap to turn on Hey Jarvis" notification | Android 15 needs one tap to allow the mic after a reboot – just tap it. |

## For developers

- Kotlin + Jetpack Compose, minSdk 26, targetSdk 35, Gradle Kotlin DSL.
- `./gradlew testDebugUnitTest assembleDebug`
- GitHub Actions (`.github/workflows/build.yml`) builds the APK, runs unit tests, and runs a smoke test
  on an Android 14 emulator (screenshots in the `smoke-test-results` artifact).
- Code map: `brain/` (instant command engine + Groq AI), `data/` (settings, chat, memory), `voice/` (listen + speak), `actions/` (phone actions +
  safety), `accessibility/` + `agent/` (screen control), `wake/` (Hey Jarvis), `ui/` (screens).
