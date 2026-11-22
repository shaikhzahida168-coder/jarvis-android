#!/bin/bash
# Runs inside the emulator job. Installs Jarvis, opens every screen,
# sends test commands, and fails if the app crashes.
set -u
PKG=com.jarvis.assistant
mkdir -p smoke
adb wait-for-device
adb shell 'while [[ -z $(getprop sys.boot_completed) ]]; do sleep 1; done'
adb install -r -g apk/*.apk || exit 1
adb logcat -c

shot() { sleep "${2:-3}"; adb exec-out screencap -p > "smoke/$1.png"; echo "screenshot: $1"; }
# Screen size, so swipes work on any emulator resolution
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
scroll() { adb shell input swipe $((W/2)) $((H*4/5)) $((W/2)) $((H/5)) 300; }
cmd() { echo ">>> command: $1"; adb shell am broadcast -n $PKG/.debug.TestReceiver --es command "'$1'" >/dev/null; sleep "${2:-6}"; }

# Permissions that `install -g` can't grant
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.accessibility.JarvisAccessibilityService
adb shell settings put secure accessibility_enabled 1

# 1. Home screen
adb shell am start -n $PKG/.MainActivity; shot 00-boot 1.5; shot 01-home 4
# 2. Settings + Setup screens
adb shell am start -n $PKG/.MainActivity --es screen settings; shot 02-settings
scroll; shot 03-settings-scrolled 2
scroll; shot 04-settings-more 2
scroll; scroll; shot 05-settings-bottom 2
adb shell am start -n $PKG/.MainActivity --es screen setup; shot 06-setup
scroll; shot 07-setup-more 2
scroll; scroll; shot 08-setup-bottom 2

# 3. Commands without Gemini key: fast path + offline fallback
adb shell am start -n $PKG/.MainActivity --es screen home; sleep 2
cmd "what time is it"
cmd "torch on kar do"
cmd "volume badhao"
cmd "battery kitni hai"
cmd "settings kholo" 5
adb shell am start -n $PKG/.MainActivity --es screen home
cmd "mummy ko call karo" 8
cmd "kal subah 6 baje ka alarm laga do" 8
cmd "10 minute baad yaad dilana ki chai bana lo" 7
cmd "naye messages padho" 7
cmd "aaj Delhi ka mausam kaisa hai" 9
adb shell am start -n $PKG/.MainActivity --es screen home
shot 09-home-after-commands 3

# 4. Accessibility screen reading (open Android Settings and dump what Jarvis sees)
adb shell am start -a android.settings.SETTINGS; sleep 3
adb shell am broadcast -n $PKG/.debug.TestReceiver --es dump screen >/dev/null; sleep 2

# 5. Floating bubble
adb shell am broadcast -n $PKG/.debug.TestReceiver --es bubble on >/dev/null; sleep 3
adb shell input keyevent KEYCODE_HOME; shot 10-bubble-on-home 3

# 5b. Siri-style orb over another app (Jarvis busy while you're on the home screen)
adb shell input keyevent KEYCODE_HOME; sleep 1
adb shell am broadcast -n $PKG/.debug.TestReceiver --es command "'battery kitni hai'" >/dev/null
shot 10b-orb-over-home 2.5
shot 10c-orb-over-home-later 1.5

# 6. "Hey Jarvis": download the model and load the offline engine
adb shell am start -n $PKG/.MainActivity --es screen home; sleep 2
adb shell am broadcast -n $PKG/.debug.TestReceiver --es wake on >/dev/null
for i in $(seq 1 40); do
  adb logcat -d | grep -q "wake word model loaded" && break
  sleep 3
done
sleep 3
adb shell am start -n $PKG/.MainActivity --es screen settings; scroll; scroll; scroll; shot 11-settings-wake 3

# Collect logs
adb logcat -d > smoke/logcat.txt
echo "===== Jarvis log lines ====="
grep -E "Jarvis|JarvisTest|JarvisWake|AndroidRuntime|VoskAPI|LOG \\(VoskAPI" smoke/logcat.txt | grep -v "^--------- " | tail -80

if grep -q "FATAL EXCEPTION" smoke/logcat.txt && grep -A3 "FATAL EXCEPTION" smoke/logcat.txt | grep -q "$PKG"; then
  echo "::error::Jarvis crashed!"
  grep -A40 "FATAL EXCEPTION" smoke/logcat.txt | head -80
  exit 1
fi
if ! adb shell pidof $PKG >/dev/null; then
  echo "::error::Jarvis is not running at the end of the test"
  exit 1
fi
grep -q "wake word model loaded: true" smoke/logcat.txt && echo "Wake word engine: LOADED OK" || echo "::warning::Wake word engine did not load"
echo "Smoke test passed: no crashes."
