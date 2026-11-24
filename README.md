# Jarvis — "Hey Claude" for Android

An Android app that wakes up when you say **"Hey Claude"** (or just **"Claude"**) and lets Claude
control your phone: open apps, tap, type, scroll, make calls, send texts, set alarms, toggle the
flashlight, change volume, control music and more. It can also be set as your phone's
**default digital assistant**, so long-pressing Home / Power opens it.

## How it works

| Piece | What it does |
|---|---|
| `WakeWordService` | Foreground service that keeps the mic open with the phone's speech recognizer and watches for the wake phrase. `"Hey Claude, open YouTube"` runs immediately; `"Hey Claude"` alone chimes and waits for the command. |
| `voice/*` + `AssistActivity` | Registers the app as a **Digital assistant app**, so the long-press / corner-swipe assist gesture opens it. |
| `PhoneControlService` | Accessibility service that reads the screen (numbered list of buttons, text, fields) and performs taps, typing, swipes and system buttons. |
| `PhoneTools` | The tools Claude can call: `get_screen`, `tap`, `type_text`, `scroll`, `swipe`, `press_button`, `open_app`, `call`, `send_sms`, `set_alarm`, `set_timer`, `flashlight`, `volume`, `media_control`, `open_settings`, `web_search`, `open_url`, `ask_user`, … |
| `ClaudeAgent` | Sends your command to the Claude API (`claude-opus-5-5` by default) and runs the tool loop until the task is done, then speaks the answer. |

## Install

1. Get the APK: open the **Actions** tab of this repository → latest **Build APK** run →
   download the `jarvis-debug-apk` artifact, unzip it, and install `app-debug.apk` on your phone
   (allow "Install unknown apps" for your browser / file manager).
   Or build it yourself in Android Studio / with `./gradlew assembleDebug`.
2. Open **Jarvis** and follow the checklist:
   1. Paste your Claude API key (from console.anthropic.com) → **Save key**.
   2. **Grant** microphone, phone, SMS, contacts and notification permissions.
   3. **Open Accessibility settings** → *Jarvis phone control* → turn on.
      On Android 13+, if the toggle is greyed out: Settings → Apps → Jarvis → ⋮ → *Allow restricted settings*, then try again.
   4. **Open Default apps settings** → *Digital assistant app* → choose **Jarvis**.
   5. **Start listening for "Hey Claude"** and tap **Don't let Android kill the listener**.
3. Say: *"Hey Claude, turn on the flashlight"*, *"Hey Claude, open WhatsApp and message Mom I'm on my way"*,
   *"Claude, play lofi on YouTube"*, *"Hey Claude, set an alarm for 6:30"*.

## Things to know

- **Battery & privacy:** always-on listening uses the phone's speech recognizer in a loop, which
  costs battery, and on many phones the recognizer sends audio to Google to transcribe. Turn the
  listener off from its notification any time. Screen contents are sent to the Claude API only while
  a command is running.
- **Beep:** some phones play a short sound every time listening restarts. Lowering the
  notification/system volume silences it.
- **What it can't do:** Android doesn't let any app (even Google Assistant-style apps) enter your
  lock-screen PIN, read secure/banking screens that block accessibility, or toggle Wi-Fi /
  mobile data directly — Jarvis opens the right settings panel and taps the switch instead. It will not
  type passwords or payment details, and it asks you to confirm before sending messages you didn't
  dictate, buying, posting or deleting.
- **After a reboot**, Android 14+ may not allow the mic listener to start in the background; open
  the app once to restart it.
- **Cost:** every command makes several Claude API calls (one per step). Change the model on the
  setup screen if you want a cheaper/faster one.
