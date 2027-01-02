"""Fit a new take of the same script onto the timing of a finished film (so the picture stays as it is).
    python revoice.py <clip dir> <new.mp3> <new words.json> <old timings.json>"""
import json, re, subprocess, sys, wave
import numpy as np
C, MP3, W, OLD = sys.argv[1:5]
SR = 48000
ws = json.load(open(W)); old = json.load(open(OLD)); O = old["times"]; total = old["duration"]


def pcm(args):
    return np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", *args, "-ar", str(SR), "-ac", "1", "-f", "s16le", "-"], check=True, capture_output=True).stdout, np.int16).astype(float)


raw = pcm(["-i", MP3])
st = [0] + [i + 1 for i, w in enumerate(ws[:-1]) if re.search(r'[.!?]"?$', w[0])]
st = [s for s in st if ws[s][0] not in ("Hands", "stood", '"Oh,')]       # short sentences share one tempo


def quiet(t):
    """the quietest spot just before a word starts"""
    best = min((np.abs(raw[int((t - d) * SR):int((t - d + .02) * SR)]).mean(), d) for d in np.arange(.02, .12, .01)) if t > .15 else (0, t)
    return best[1]


out = np.zeros(int(total * SR)); times = [None] * len(ws)
for a, b in zip(st, st[1:] + [None]):
    pa, pb = quiet(ws[a][1]), (quiet(ws[b][1]) if b else 0)
    n0, n1 = ws[a][1] - pa, (ws[b][1] - pb if b else len(raw) / SR)
    k = (ws[b][1] - ws[a][1]) / (O[b][0] - O[a][0]) if b else 1.27
    o0 = max(0, O[a][0] - pa / k)
    x = raw[int(n0 * SR):int(n1 * SR)]
    open("/tmp/_rv.raw", "wb").write(x.astype(np.int16).tobytes())
    y = pcm(["-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "/tmp/_rv.raw", "-af", "atempo=%.4f" % k])
    f = int(.006 * SR); y = y.copy(); y[:f] *= np.linspace(0, 1, f); y[-f:] *= np.linspace(1, 0, f)
    i = int(o0 * SR); y = y[:len(out) - i]; out[i:i + len(y)] += y
    for j in range(a, b or len(ws)):
        times[j] = [round(O[a][0] + (ws[j][v] - ws[a][1]) / k, 3) for v in (1, 2)]
w = wave.open("/tmp/_rv.wav", "w"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(np.clip(out, -32767, 32767).astype(np.int16).tobytes()); w.close()
subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "/tmp/_rv.wav", "-af", "loudnorm=I=-16:TP=-1.5", "-ar", str(SR), "-ac", "1", C + "/audio/vo.wav"], check=True)
json.dump(dict(words=[x[0] for x in ws], times=times, duration=total), open(C + "/captions.json", "w"))
print("largest shift against the old words: %.2f s" % max(abs(a[0] - b[0]) for a, b in zip(times, O)))
