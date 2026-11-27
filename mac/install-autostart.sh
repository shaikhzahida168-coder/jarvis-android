#!/bin/bash
# Start J.A.R.V.I.S. automatically every time you log in (and restart it if it crashes).
#   ./install-autostart.sh            install + start now
#   ./install-autostart.sh --remove   uninstall
set -e
LABEL="com.jarvis.assistant"
PLIST="$HOME/Library/LaunchAgents/$LABEL.plist"
DIR="$(cd "$(dirname "$0")" && pwd)"

if [ "$1" = "--remove" ]; then
  launchctl bootout "gui/$(id -u)/$LABEL" 2>/dev/null || true
  rm -f "$PLIST"
  echo "Jarvis autostart removed."
  exit 0
fi

NODE="$(command -v node || true)"
[ -z "$NODE" ] && { echo "Node.js not found. Install it first: brew install node"; exit 1; }
[ -f "$DIR/.env" ] || { echo "Create $DIR/.env first (copy .env.example and add your ANTHROPIC_API_KEY)."; exit 1; }
[ -d "$DIR/node_modules" ] || (cd "$DIR" && npm install)
mkdir -p "$HOME/Library/LaunchAgents" "$HOME/Jarvis"

cat > "$PLIST" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>$LABEL</string>
  <key>ProgramArguments</key>
  <array><string>$NODE</string><string>$DIR/server.mjs</string></array>
  <key>WorkingDirectory</key><string>$DIR</string>
  <key>EnvironmentVariables</key>
  <dict><key>PATH</key><string>$(dirname "$NODE"):/usr/local/bin:/opt/homebrew/bin:/usr/bin:/bin:/usr/sbin:/sbin</string></dict>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><dict><key>SuccessfulExit</key><false/></dict>
  <key>StandardOutPath</key><string>$HOME/Jarvis/jarvis.log</string>
  <key>StandardErrorPath</key><string>$HOME/Jarvis/jarvis.log</string>
</dict>
</plist>
PLIST

launchctl bootout "gui/$(id -u)/$LABEL" 2>/dev/null || true
launchctl bootstrap "gui/$(id -u)" "$PLIST"
echo "Jarvis will now start automatically at login. Starting it now…"
echo "Logs: ~/Jarvis/jarvis.log"
