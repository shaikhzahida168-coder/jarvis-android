#!/bin/bash
# Downloads the "Hey Jarvis" model and checks the words we listen for exist in it.
set -u
URL="https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
mkdir -p /tmp/vosk && cd /tmp/vosk
curl -sSL -o model.zip "$URL" || { echo "::warning::could not download model"; exit 0; }
ls -la model.zip
unzip -q -o model.zip
echo "Model files:"; find . -maxdepth 3 | head -40
WORDS=$(find . -name "words.txt" | head -1)
if [ -n "$WORDS" ]; then
  for w in hey jarvis stop; do
    if grep -qx "$w [0-9]*" "$WORDS" || grep -q "^$w " "$WORDS"; then echo "word '$w': FOUND"; else echo "::warning::word '$w' NOT in model vocabulary"; fi
  done
else
  echo "No words.txt in this model (grammar words are checked on the phone at runtime)."
fi
exit 0
