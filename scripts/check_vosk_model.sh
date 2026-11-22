#!/bin/bash
# Checks the "Hey Jarvis" engine for real: downloads the same offline model the
# phone uses, speaks test phrases with a robot voice (espeak-ng), and prints
# what the engine hears with Jarvis's word list.
set -u
URL="https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
mkdir -p /tmp/vosk && cd /tmp/vosk
curl -sSL -o model.zip "$URL" || { echo "::warning::could not download model"; exit 0; }
unzip -q -o model.zip && mv vosk-model-small-en-us-0.15 model
sudo apt-get install -y -qq espeak-ng >/dev/null 2>&1 || { echo "::warning::no espeak-ng"; exit 0; }
pip install -q vosk >/dev/null 2>&1 || { echo "::warning::no vosk python"; exit 0; }

for phrase in "hey jarvis" "jarvis" "stop" "hello how are you" "what is the weather"; do
  f="$(echo $phrase | tr ' ' '_').wav"
  espeak-ng -v en-us -s 140 -w raw.wav "$phrase"
  # 16 kHz mono 16-bit, like the phone microphone
  ffmpeg -loglevel error -y -i raw.wav -ar 16000 -ac 1 -sample_fmt s16 "$f" 2>/dev/null || sox raw.wav -r 16000 -c 1 -b 16 "$f"
done

cat > check.py <<'PY'
import json, sys, wave, glob
from vosk import Model, KaldiRecognizer, SetLogLevel
SetLogLevel(0)
model = Model("model")
grammar = '["hey jarvis", "jarvis", "stop", "[unk]"]'
for f in sorted(glob.glob("*.wav")):
    if f == "raw.wav": continue
    wf = wave.open(f, "rb")
    rec = KaldiRecognizer(model, wf.getframerate(), grammar)
    while True:
        data = wf.readframes(4000)
        if not data: break
        rec.AcceptWaveform(data)
    print(f"WAKE TEST  {f:28s} -> heard: {json.loads(rec.FinalResult()).get('text')!r}", flush=True)
PY
python3 check.py 2>&1 | grep -E "WAKE TEST|Ignoring word|missing|WARNING" | head -20
exit 0
