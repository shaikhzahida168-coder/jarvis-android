"""Pose + expression library and time helpers. Everything is a pure function of time."""
import math
# arms: (forward, out, twist-in, elbow)  legs: (forward, out, knee)   degrees
POSES = {
 'stand': dict(armL=(4, 9, 10, 14), armR=(4, 9, 10, 14), legL=(0, 4, 0), legR=(0, 4, 0)),
 'proud': dict(armL=(-12, 46, 62, 92), armR=(-12, 46, 62, 92), legL=(0, 11, 0), legR=(0, 11, 0), hpitch=-8, tpitch=-5, hip=-.01),
 'point': dict(armR=(92, 6, 0, 4), armL=(-14, 44, 62, 92), legL=(18, 8, 10), legR=(-14, 8, 6), tpitch=10, hpitch=-6, tyaw=14, hyaw=-10, hip=-.03),
 'shout': dict(armL=(38, 34, 20, 84), armR=(38, 34, 20, 84), legL=(4, 12, 4), legR=(4, 12, 4), tpitch=17, hpitch=-16),
 'armsup': dict(armL=(160, -24, 0, 20), armR=(160, -24, 0, 20), legL=(0, 12, 0), legR=(0, 12, 0), tpitch=-10, hpitch=-12),
 'windup': dict(grip=75, armL=(158, 0, 26, 50), armR=(162, 10, 14, 56), tyaw=-30, tpitch=-14, hyaw=26, legL=(22, 8, 8), legR=(-20, 10, 12), hip=-.03),
 'strike': dict(grip=160, armL=(138, -8, 22, 4), armR=(138, 2, 10, 4), tyaw=16, tpitch=12, hyaw=-10, hpitch=-16, legL=(34, 8, 22), legR=(-26, 8, 4), hip=-.07),
 'recoil': dict(grip=118, armL=(150, -2, 24, 34), armR=(150, 6, 12, 36), tyaw=-8, tpitch=-9, hyaw=10, hpitch=-6, legL=(28, 8, 14), legR=(-24, 10, 8), hip=-.05),
 'carry': dict(armL=(44, 4, 36, 82), armR=(50, 8, 20, 96), legL=(0, 6, 0), legR=(0, 6, 0), tpitch=8),
 'boast': dict(armL=(58, 62, 0, 40), armR=(58, 62, 0, 40), legL=(0, 13, 0), legR=(0, 13, 0), tpitch=-12, hpitch=-8),
 'brace': dict(armL=(84, 20, 20, 76), armR=(84, 20, 20, 76), legL=(36, 8, 26), legR=(-22, 8, 6), tpitch=26, hpitch=-10, hip=-.08),
 'grabface': dict(armL=(86, 12, 34, 126), armR=(86, 12, 34, 126), legL=(8, 10, 6), legR=(0, 10, 6), tpitch=-4, hpitch=4),
 'fly': dict(armL=(168, 10, 0, 6), armR=(168, 10, 0, 6), legL=(-12, 12, 20), legR=(8, 12, 30), tpitch=-6, hpitch=-34),
 'flail': dict(armL=(120, 60, 0, 30), armR=(70, 80, 0, 40), legL=(40, 20, 50), legR=(-30, 20, 40), tpitch=10),
 'timid': dict(armL=(62, 4, 48, 118), armR=(62, 4, 48, 118), legL=(0, -1, 4), legR=(0, -1, 4), tpitch=10, hpitch=2, hip=-.02),
 'lookback': dict(armL=(30, 20, 20, 60), armR=(30, 20, 20, 60), legL=(0, 8, 0), legR=(0, 8, 0), tyaw=52, hyaw=66, hpitch=-16),
 'sit': dict(hip=-.36, armL=(30, 8, 40, 62), armR=(30, 8, 40, 62), legL=(80, 9, 72), legR=(80, 9, 72), tpitch=4),
 'sithug': dict(hip=-.36, armL=(44, 10, 52, 74), armR=(44, 10, 52, 74), legL=(80, 8, 74), legR=(80, 8, 68), tpitch=7, hpitch=8),
 'sitsleep': dict(hip=-.36, armL=(44, 10, 52, 74), armR=(44, 10, 52, 74), legL=(80, 8, 74), legR=(80, 8, 68), tpitch=12, troll=5, hpitch=10, hroll=13),
 'sitears': dict(hip=-.36, armL=(12, 78, -84, 128), armR=(12, 78, -84, 128), legL=(80, 6, 74), legR=(80, 6, 74), tpitch=6, hpitch=6),
 'sittap': dict(hip=-.36, armL=(44, 10, 52, 74), armR=(160, -26, 0, 4), legL=(80, 8, 74), legR=(80, 8, 68), tpitch=-3, hpitch=-4, hyaw=-8),
 'sitshush': dict(hip=-.36, armL=(44, 10, 52, 74), armR=(74, 0, 42, 122), legL=(80, 8, 74), legR=(80, 8, 68), tpitch=8),
}
FACES = {
 'neutral': dict(lid=.18), 'sleep': dict(lid=1., smile=1, brow=-.2), 'sleepy': dict(lid=.52, brow=-.1), 'bored': dict(lid=.46, angry=.15, brow=-.25),
 'oneeye': dict(lid=.34, lidR=1., browone=1.0), 'smug': dict(lid=.40, smile=1, browone=.7), 'angry': dict(lid=.16, angry=.9, brow=-.5, smile=-1, iris=.85), 'furious': dict(lid=.03, angry=1.2, brow=-.45, eye=1.1, iris=.65, smile=-1, mwide=1.15),
 'gloat': dict(lid=.34, angry=.2, brow=.5, smile=1), 'shock': dict(lid=.0, brow=1.3, eye=1.22, iris=.5, angry=-.5, mwide=1.0), 'panic': dict(lid=.0, brow=1.1, eye=1.25, iris=.45, angry=-.9, mwide=1.1), 'timid': dict(lid=.05, brow=.8, eye=1.12, iris=.6, angry=-1., smile=-1, mwide=.7),
}
def ease(x): x = min(1, max(0, x)); return x * x * (3 - 2 * x)
def back(x, s=.55): x = min(1, max(0, x)) - 1; return x * x * ((s + 1) * x + s) + 1
def lerp(a, b, k):
    if isinstance(a, (tuple, list)): return tuple(lerp(x, y, k) for x, y in zip(a, b))
    return a + (b - a) * k
def track(keys, t, default=0., fn=ease):
    """keys [[time, value], ...] -> value at t, eased."""
    if not keys: return default
    if t <= keys[0][0]: return keys[0][1]
    for (a, x), (b, y) in zip(keys, keys[1:]):
        if t < b: return lerp(x, y, fn((t - a) / max(1e-6, b - a)))
    return keys[-1][1]
_D = dict(armL=(0, 8, 0, 10), armR=(0, 8, 0, 10), legL=(0, 3, 0), legR=(0, 3, 0))
def mixd(a, b, k, dv):
    return {q: lerp(a.get(q, dv(q)), b.get(q, dv(q)), k) for q in set(a) | set(b)}
def settle(x, s=.55):
    """Body move with weight: eases away, arrives a hair past the mark, settles."""
    return back(ease(x) ** .8, s) if x < 1 else 1.
def pose_at(keys, t, lib=POSES, dur=.30, fn=settle):
    """keys [[time, name, (blend seconds)]]: snap to the new pose with a small overshoot."""
    cur = None
    for k in keys:
        n = lib[k[1]] if isinstance(k[1], str) else k[1]
        if cur is None: cur = n; continue
        if t <= k[0]: break
        d = k[2] if len(k) > 2 else dur
        cur = mixd(cur, n, fn((t - k[0]) / d), lambda q: _D.get(q, {'lid': .2, 'eye': 1., 'iris': 1., 'mwide': 1.}.get(q, 0.)) if q != 'lidR' else cur.get('lid', .2) if t - k[0] < d else n.get('lid', .2))
    return dict(cur)
def face_at(keys, t): return pose_at(keys, t, FACES, .10, ease)
def walk(P, ph, amp=1.):
    """Add a stomping walk cycle. ph in steps."""
    s = math.sin(ph * math.pi); c = math.cos(ph * math.pi); P = dict(P)
    P['legL'] = (34 * s * amp, 6, max(0, -c) * 46 * amp + 4); P['legR'] = (-34 * s * amp, 6, max(0, c) * 46 * amp + 4)
    P['hip'] = P.get('hip', 0) + .05 * abs(c) * amp - .03; P['tyaw'] = P.get('tyaw', 0) + 8 * s; P['troll'] = P.get('troll', 0) + 5 * c; return P

def swing(angle, t, w=8.5, z=.22, n=20, dt=.045):
    """Loose things on a moving body (beard, cap, cape): exact lag of a damped spring of frequency w (rad/s) when its anchor turns by angle(t), degrees."""
    out = 0.; prev = angle(t)
    for j in range(n):
        q = angle(t - (j + 1) * dt); u = (j + .5) * dt; out -= (prev - q) * math.exp(-z * w * u) * math.cos(w * u); prev = q
    return out
