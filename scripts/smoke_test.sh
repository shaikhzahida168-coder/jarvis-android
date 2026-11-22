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
cmd() { echo ">>> command: $1"; adb shell am broadcast -n $PKG/.debug.TestReceiver --es command "'$1'" >/dev/null; sleep "${2:-6}"; }

# Permissions that `install -g` can't grant
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.accessibility.JarvisAccessibilityService
adb shell settings put secure accessibility_enabled 1

# 1. Home screen
adb shell am start -n $PKG/.MainActivity; shot 01-home 5
# 2. Settings + Setup screens
adb shell am start -n $PKG/.MainActivity --es screen settings; shot 02-settings
adb shell input swipe 500 1500 500 300 300; shot 03-settings-scrolled 2
adb shell input swipe 500 1500 500 300 300; shot 04-settings-bottom 2
adb shell am start -n $PKG/.MainActivity --es screen setup; shot 05-setup
adb shell input swipe 500 1500 500 300 300; shot 06-setup-bottom 2

# 3. Commands without Gemini key: fast path + offline fallback
adb shell am start -n $PKG/.MainActivity
cmd "what time is it"
cmd "torch on kar do"
cmd "volume badhao"
cmd "battery kitni hai"
cmd "settings kholo" 5
adb shell am start -n $PKG/.MainActivity
cmd "mummy ko call karo" 8
shot 07-home-after-commands 2

# 4. Accessibility screen reading (open Android Settings and dump what Jarvis sees)
adb shell am start -a android.settings.SETTINGS; sleep 3
adb shell am broadcast -n $PKG/.debug.TestReceiver --es dump screen >/dev/null; sleep 2

# 5. Bubble + tile services don't crash
adb shell am start -n $PKG/.MainActivity; sleep 2

# Collect logs
adb logcat -d > smoke/logcat.txt
echo "===== Jarvis log lines ====="
grep -E "Jarvis|JarvisTest|AndroidRuntime" smoke/logcat.txt | grep -v "^--------- " | tail -80

if grep -q "FATAL EXCEPTION" smoke/logcat.txt && grep -A3 "FATAL EXCEPTION" smoke/logcat.txt | grep -q "$PKG"; then
  echo "::error::Jarvis crashed!"
  grep -A40 "FATAL EXCEPTION" smoke/logcat.txt | head -80
  exit 1
fi
if ! adb shell pidof $PKG >/dev/null; then
  echo "::error::Jarvis is not running at the end of the test"
  exit 1
fi
echo "Smoke test passed: no crashes."
