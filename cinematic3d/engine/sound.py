"""All music and effects are synthesised here: free, vocal-free, no licences. 48 kHz stereo."""
import os, math
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve
SR = 48000; rng = np.random.default_rng(1)
def t_(d): return np.arange(int(d * SR)) / SR
def nz(d): return rng.standard_normal(int(d * SR))
def bp(x, lo, hi, o=2):
    return sosfilt(butter(o, [max(20, lo), min(hi, 23000)], 'band', fs=SR, output='sos'), x)
def lp(x, f, o=2): return sosfilt(butter(o, f, 'low', fs=SR, output='sos'), x)
def env(d, a=.005, k=5.): t = t_(d); return np.minimum(1, t / a) * np.exp(-t * k)
def hump(d, p=.5, s=.25): t = t_(d) / d; return np.exp(-((t - p) / s) ** 2)
def norm(x, g=1.): return x / (np.abs(x).max() + 1e-9) * g
def sweep(f0, f1, d, c=1.): t = t_(d) / d; return np.sin(2 * np.pi * np.cumsum(f0 * (f1 / f0) ** (t ** c)) / SR)
def sweepnoise(f0, f1, d, q=.5, n=24):
    out = np.zeros(int(d * SR)); x = nz(d)
    for i in range(n):
        p = (i + .5) / n; f = f0 * (f1 / f0) ** p; out += bp(x, f * (1 - q / 2), f * (1 + q / 2)) * np.clip(1 - np.abs(t_(d) / d * n - i - .5), 0, 1)
    return out
def partials(fs, amps, ks, d):
    t = t_(d); return sum(a * np.sin(2 * np.pi * f * t + i) * np.exp(-t * k) for i, (f, a, k) in enumerate(zip(fs, amps, ks))) * np.minimum(1, t / .002)
def gusts(d, lo=180, hi=900): t = t_(d); return bp(nz(d), lo, hi) * (.6 + .4 * np.sin(2 * np.pi * .7 * t) * np.sin(2 * np.pi * .31 * t + 1)) + .25 * bp(nz(d), 900, 2600) * (.5 + .5 * np.sin(2 * np.pi * 1.1 * t)) ** 2
FX = {
 'wind': lambda: norm(gusts(3.) * hump(3., .5, .4), .35), 'gale': lambda: norm(gusts(2.4, 140, 1600) * np.minimum(1, t_(2.4) / .15) * np.minimum(1, (2.4 - t_(2.4)) / .4), .75),
 'whoosh': lambda: norm(sweepnoise(300, 3200, .42) * hump(.42, .6, .25), .7), 'wave': lambda: norm(sweepnoise(1400, 90, 1.5) * hump(1.5, .25, .4) + .8 * sweep(90, 35, 1.5) * env(1.5, .02, 2), .9),
 'boom': lambda: norm(sweep(110, 30, 1.6, .4) * env(1.6, .003, 2.6) + .5 * lp(nz(1.6), 240) * env(1.6, .002, 6), 1.), 'drum': lambda: norm(sweep(120, 52, .9, .3) * env(.9, .002, 5) + .25 * lp(nz(.9), 900) * env(.9, .001, 30), 1.),
 'stomp': lambda: norm(sweep(140, 45, .3, .4) * env(.3, .002, 14) + .3 * bp(nz(.3), 1500, 6000) * env(.3, .001, 30), .9), 'march': lambda: np.concatenate([norm(lp(nz(.27), 500) * env(.27, .002, 16) + .2 * bp(nz(.27), 2000, 7000) * env(.27, .01, 30), .5) for _ in range(5)]),
 'bell': lambda: norm(partials([98, 196, 235, 294, 392, 523, 660, 790, 1046, 1380], [.9, 1, .8, .5, .7, .4, .3, .25, .15, .1], [.5, .6, .8, .9, 1.1, 1.5, 2, 2.6, 3.4, 5], 5.5) * (1 + .12 * np.sin(2 * np.pi * 3.1 * t_(5.5))) + np.pad(.5 * bp(nz(.06), 1500, 6000) * env(.06, .001, 60), (0, int(5.5 * SR) - int(.06 * SR))), 1.),
 'ting': lambda: norm(partials([1568, 3136, 4230, 6270], [1, .4, .3, .15], [2.6, 4, 6, 9], 2.2), .6), 'pop': lambda: norm(sweep(300, 900, .09) * env(.09, .002, 25), .6),
 'squeak': lambda: norm(np.concatenate([sweep(700, 1500, .11) * hump(.11), np.zeros(1500), sweep(900, 1900, .09) * hump(.09)]), .35),
 'rumble': lambda: norm((lp(nz(2.6), 75, 4) * 3 + .35 * bp(nz(2.6), 90, 260) * (rng.random(int(2.6 * SR)) > .2)) * hump(2.6, .6, .35), 1.), 'rocks': lambda: norm(sum(np.pad(bp(nz(.16), 300 + 900 * r, 1200 + 2500 * r) * env(.16, .001, 26) * (.4 + .6 * r), (int(p * SR), int(1.5 * SR) - int(p * SR) - int(.16 * SR))) for p, r in zip(rng.uniform(0, 1.25, 26), rng.random(26))), .6),
 'scream': lambda: norm(sum(sweep(f * 1.3, f * .8, 1.1) * hump(1.1, .35, .3) + .5 * sweep(f * 2.6, f * 1.6, 1.1) * hump(1.1, .35, .3) for f in (410, 520, 655, 300, 780)) * (1 + .5 * np.sin(2 * np.pi * 7 * t_(1.1))), .32),
 'rip': lambda: norm(np.concatenate([bp(nz(.22), 900, 7000) * (np.sin(2 * np.pi * 70 * t_(.22)) > 0) * np.linspace(.3, 1, int(.22 * SR)), sweep(500, 1500, .16) * env(.16, .002, 16) * .9]), .75), 'clang': lambda: norm(sum(np.pad(partials(np.array([410, 930, 1540, 2380, 3300]) * r, [1, .8, .6, .5, .3], [9, 12, 14, 18, 22], .5), (int(p * SR), int(.9 * SR) - int(p * SR) - int(.5 * SR))) for p, r in zip(rng.uniform(0, .38, 7), rng.uniform(.7, 1.5, 7))), .55),
 'snore': lambda: norm(np.concatenate([bp(nz(.9), 120, 420) * (1 + .9 * np.sin(2 * np.pi * 31 * t_(.9))) * hump(.9, .6, .28), np.zeros(6000), .5 * sweep(900, 620, .7) * hump(.7, .4, .28) * .25]), .30),
 'lull': lambda: norm(sum(np.pad(partials([f, f * 2, f * 3], [1, .35, .12], [3, 5, 8], .9), (int(i * .24 * SR), int(3 * SR) - int(i * .24 * SR) - int(.9 * SR))) for i, f in enumerate([1046.5, 1318.5, 1568, 1318.5, 1046.5, 784])), .42), 'fa': lambda: norm(np.tanh(2.2 * sum(sweep(f * 1.06, f, .7, .2) * env(.7, .01, 4.5) for f in (116.5, 174.6, 233, 349))) * .8 + .6 * sweep(120, 42, .7, .3) * env(.7, .002, 6), .8),
}
def voicey(d, f0, f1, vib=4, lo=60, hi=700, seed=0):   # monster yawns: buzzy source through slow moving throat
    t = t_(d); f = np.interp(t / d, [0, .35, 1], [f0, f1, f0 * .7]) * (1 + .03 * np.sin(2 * np.pi * vib * t)); ph = np.cumsum(f) / SR; s = (ph % 1) * 2 - 1
    return norm((bp(s, lo, hi) + .5 * bp(s, hi * 1.1, hi * 1.9) + .35 * lp(nz(d), 300)) * hump(d, .45, .32))
FX['yawn'] = lambda: norm(voicey(2.1, 58, 104) + .5 * lp(nz(2.1), 90, 3) * 3 * hump(2.1, .5, .3), 1.); FX['momwake'] = lambda: norm(voicey(2.6, 30, 46, 3, 30, 380) + .9 * sweep(44, 26, 2.6) * hump(2.6, .5, .4), 1.)

def room(x, d=1.1, wet=.18):
    ir = rng.standard_normal((int(d * SR), 2)) * np.exp(-t_(d) * 5)[:, None]; ir = np.stack([lp(ir[:, 0], 5000), lp(ir[:, 1], 5000)], 1); ir /= np.sqrt((ir ** 2).sum(0))
    return x + wet * np.stack([fftconvolve(x[:, i], ir[:, i])[:len(x)] for i in (0, 1)], 1)

def pluck(f, d=1.4, b=.5):    # Karplus-Strong lute
    n = int(SR / f); buf = lp(rng.uniform(-1, 1, n), 5200) ; out = np.zeros(int(d * SR)); m = len(out); cur = buf.copy(); i = 0
    while i < m: k = min(n, m - i); out[i:i + k] = cur[:k]; cur = .996 * (b * cur + (1 - b) * np.roll(cur, 1)); i += n
    return norm(out) * np.minimum(1, (d - t_(d)) / .1)
def strings(f, d): t = t_(d); return lp(sum(((f * (1 + e) * t + i * .3) % 1) * 2 - 1 for i, e in enumerate((-.004, 0, .005))), 900) * np.minimum(1, t / .25) * np.minimum(1, (d - t) / .3) / 3
H = lambda s: 440 * 2 ** ((s - 69) / 12)
def music(dur, sections):
    """sections: [[start, mood]] mood: sneaky | tense | storm | hush | none. Instrumental, D minor."""
    out = np.zeros((int((dur + 3) * SR), 2)); beat = 60 / 104
    def put(x, t0, g, pan=0.): i = int(t0 * SR); j = min(len(out), i + len(x)); out[i:j, 0] += x[:j - i] * g * (1 - pan); out[i:j, 1] += x[:j - i] * g * (1 + pan)
    ch = [(38, [62, 65, 69, 74]), (34, [58, 62, 65, 70]), (31, [55, 58, 62, 67]), (33, [57, 61, 64, 69])]
    for (a, mood), e in zip(sections, [s[0] for s in sections[1:]] + [dur]):
        b = 0
        while a + b * beat < e - .05:
            t0 = a + b * beat; root, tr = ch[(b // 4) % 4]; left = e - t0
            if mood == 'sneaky':
                for k, n in ((0, tr[b % 4]), (.5, tr[(b * 3 + 1) % 4] + (12 if b % 4 == 3 else 0))): put(pluck(H(n), 1.1), t0 + k * beat, .17, .25 if k else -.2)
                if b % 2 == 0: put(pluck(H(root), 1.3, .6), t0, .30)
                if b % 4 == 2: put(FX['stomp']() * .5, t0, .14)
            elif mood == 'tense':
                if b % 4 == 0: [put(strings(H(n), min(left, beat * 4)), t0, .20, p) for n, p in ((root, 0), (root + 12, -.3), (tr[0], .3))]
                put(FX['drum'](), t0, .32 if b % 2 == 0 else .15)
            elif mood == 'storm':
                if b % 4 == 0: [put(strings(H(n), min(left, beat * 4)), t0, .26, p) for n, p in ((root, 0), (root + 12, 0), (tr[0], -.4), (tr[1], .4), (tr[2] + 12, .2))]
                put(FX['drum'](), t0, .5); put(FX['drum'](), t0 + beat * .5, .25); [put(pluck(H(tr[(b + k) % 4] + 12), .5), t0 + k * beat / 4, .11, .3 * (-1) ** k) for k in range(4)]
            elif mood == 'hush' and b % 2 == 0: put(pluck(H(tr[(b // 2) % 4] + 12), 1.6), t0, .15, .2)
            b += 1
    return room(out[:int(dur * SR)], 1.4, .25)

def song(tl, path, cues):
    """Cut the user's own track to the story. cue = [shot id, offset s, mode, song time s or null to continue]; modes full, under (quiet), low (behind a wall), none."""
    import soundfile as sf
    from scipy.signal import butter, sosfiltfilt, resample_poly
    x, sr = sf.read(path, always_2d=True); x = x[:, :2] if x.shape[1] > 1 else np.repeat(x, 2, 1)
    if sr != SR: g = math.gcd(sr, SR); x = resample_poly(x, SR // g, sr // g, axis=0)
    x = x / (np.sqrt((x[len(x) // 4:] ** 2).mean()) + 1e-6); low = sosfiltfilt(butter(2, 260, fs=SR, output='sos'), x, axis=0)
    x = sosfiltfilt(butter(2, 48, 'high', fs=SR, output='sos'), x, axis=0); mid = sosfiltfilt(butter(2, [180, 7000], 'band', fs=SR, output='sos'), x, axis=0); x = np.tanh((x * .62 + mid * 1.1) * .55)   # phone speakers do not play sub bass
    n = int(tl.dur * SR); out = np.zeros((n, 2)); T0 = {s['id']: s['t0'] for s in tl.shots}; C = [(T0[c[0]] + c[1], c[2], c[3] if len(c) > 3 else None) for c in cues]; pos, prev = 0., 0.
    for i, (t, m, at) in enumerate(C):
        pos = at if at is not None else pos + t - prev; prev = t; a, b = int(t * SR), min(n, int((C[i + 1][0] if i + 1 < len(C) else tl.dur) * SR))
        if m == 'none' or b <= a: continue
        y = {'full': x, 'under': x * .45, 'low': low * .20, 'intro': x * 2.2}[m]; q = np.take(y, np.arange(int(pos * SR), int(pos * SR) + b - a), axis=0, mode='wrap').copy(); f = min(len(q) // 2, 480); q[:f] *= np.linspace(0, 1, f)[:, None]; f = min(len(q) // 2, 1900); q[-f:] *= np.linspace(1, 0, f)[:, None]; out[a:b] += q
    return out
def mix(tl):
    n = int(tl.dur * SR); vo = np.zeros((n, 2)); fx = np.zeros((n, 2))
    def put(dst, x, t0, g):
        i = int(t0 * SR); x = x[:max(0, n - i)]; dst[i:i + len(x)] += x[:, None] * g
    G = {'narrator': .95, 'king': .85, 'otto': 1.05}
    for l in tl.st['lines']:
        if 'start' in l: put(vo, l['wav'] / (np.sqrt((l['wav'][np.abs(l['wav']) > .02] ** 2).mean()) + 1e-6) * .135 * G.get(l['who'], .95), l['start'], 1)
    for s in tl.shots:
        for e in s.get('sfx', []):
            x = FX[e[1]](); 
            if len(e) > 3: x = x[:int(e[3] * SR)] * np.minimum(1, (len(x[:int(e[3] * SR)]) - np.arange(len(x[:int(e[3] * SR)]))) / 2400)
            put(fx, x, s['t0'] + e[0], e[2] * .42)
    sg = tl.st.get('song'); sp = os.path.join(tl.dir, sg['file']) if sg else ''
    own = bool(sg) and os.path.exists(sp)
    if sg and not own: print('song file missing, using the built-in music:', sp)
    mu = song(tl, sp, sg['cues']) if own else music(tl.dur, [[next(s['t0'] for s in tl.shots if s['id'] == k), m] for k, m in tl.st.get('music', [[tl.shots[0]['id'], 'sneaky']])])
    e = np.convolve(np.abs(vo).max(1), np.ones(4800) / 4800, 'same'); duck = 1 - (.84 if own else .55) * np.clip(e / .05, 0, 1); k = (sg.get('gain', .2) if own else .30 / (np.abs(mu).max() + 1e-6))
    out = room(vo, .5, .05) + room(fx, 1.0, .14) * (1 - .25 * np.clip(e / .05, 0, 1))[:, None] + mu * k * duck[:, None] + np.pad(gusts(tl.dur) * .006, (0, max(0, n - int(tl.dur * SR))))[:n, None]
    return np.tanh(out * 1.15).astype(np.float32)
