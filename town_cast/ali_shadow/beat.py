"""Own beat for the short, no samples, no vocals: soft plucks, then a heavy 808 drop. python beat.py out.wav total_s drop_s calm_s dark_s"""
import sys, wave, numpy as np
out, T, drop, calm, dark = sys.argv[1], *map(float, sys.argv[2:6]); SR = 48000; N = int(T * SR); x = np.zeros(N); r = np.random.RandomState(3)
b = 60 / 82.5; t_ = lambda d: np.arange(int(d * SR)) / SR
def put(y, t, g):
    i = int(t * SR)
    if 0 <= i < N: m = min(len(y), N - i); x[i:i + m] += y[:m] * g
def pluck(f, d=1.3): t = t_(d); return sum(np.sin(2 * np.pi * f * k * t) * np.exp(-t * (3 + 2.5 * k)) / k for k in (1, 2, 3, 4)) * np.minimum(1, t / .004)
def sub(f, d=.95): t = t_(d); p = 2 * np.pi * np.cumsum(f * (1 + 1.6 * np.exp(-t * 28))) / SR; return np.tanh(2.6 * np.sin(p)) * np.minimum(1, t / .003) * np.clip((d - t) / .15, 0, 1)
def kick(): t = t_(.3); return np.tanh(2.5 * np.sin(2 * np.pi * np.cumsum(46 + 150 * np.exp(-t * 32)) / SR)) * np.exp(-t * 11)
def clap(): t = t_(.22); n = r.randn(len(t)); n = n - np.convolve(n, np.ones(9) / 9, "same"); return n * (np.exp(-t * 24) + .6 * np.exp(-((t - .012) / .004) ** 2)) * .5
def hat(d=.05): t = t_(d); n = r.randn(len(t)); return np.diff(n, prepend=0) * np.exp(-t * 75) * .35
E1 = 41.2; bass = [E1, E1, E1 * 1.189, E1 * .891]                         # E minor
arp = [329.6, 493.9, 392.0, 493.9, 659.3, 493.9, 392.0, 369.99]
t0 = drop - 64 * b; k = 0
while True:
    t = t0 + k * b / 2
    if t > T: break
    if t >= 0:
        loud = drop - .01 <= t < calm; end = t >= dark
        if not end and (loud or k % 2 == 0 or t < drop): put(pluck(arp[k % 8] * (1 if not loud else .5)), t, .13 if not loud else .10)
        if not loud and not end and k % 8 == 0: put(sub(bass[(k // 8) % 4] * 2, 1.4), t, .07)
    k += 1
for bar in range(64):                                                       # the drop
    for st in range(16):
        t = drop + bar * 4 * b / 1 + st * b / 4
        if not drop - .01 <= t < calm: continue
        if st in (0, 3, 6, 10): put(kick(), t, .55); put(sub(bass[bar % 4], .5), t, .42)
        if st in (4, 12): put(clap(), t, .55)
        if st % 2 == 0 or st in (7, 15): put(hat(), t, .35)
d = 1.3; t = t_(d); put(np.convolve(r.randn(len(t)), np.ones(24) / 24, "same") * (t / d) ** 2.5, drop - d, .5)          # riser
for tt in (drop, dark): put(sub(E1 * .8, 2.2) * np.exp(-t_(2.2) * 1.2), tt, .8)
t = t_(T - dark); put((np.sin(2 * np.pi * 41.2 * t) + .6 * np.sin(2 * np.pi * 43.6 * t)) * np.minimum(1, t / .5), dark, .22)   # dread drone
x = np.tanh(x * 1.2); x[-int(.3 * SR):] *= np.linspace(1, 0, int(.3 * SR)); x /= abs(x).max() / .89
w = wave.open(out, "w"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x * 32767).astype("<i2").tobytes())
