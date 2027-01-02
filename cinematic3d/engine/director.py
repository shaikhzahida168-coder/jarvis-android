"""Reads story.json -> timeline -> poses the whole world for any time t (pure function, so frames can render in any order)."""
import json, math, os, subprocess
import numpy as np
import bpy  # provides mathutils
from mathutils import Matrix, Vector
from . import anim
from .mesh import T, R, S
FPS = 24

def wav(p):
    return np.frombuffer(subprocess.run(['ffmpeg', '-v', 'error', '-i', p, '-ac', '1', '-ar', '48000', '-f', 'f32le', '-'], capture_output=True, check=True).stdout, np.float32)

class Timeline:
    """Voice is the clock: shot length = spoken line + pre/post padding, or an explicit dur."""
    def __init__(s, folder):
        s.dir = folder; s.st = json.load(open(folder + '/story.json')); s.lines = {l['id']: l for l in s.st['lines']}; s.shots = []; f = 0
        for l in s.st['lines']:
            a = wav(f"{folder}/voice/{l['id']}.wav"); l['wav'] = a; l['len'] = len(a) / 48000; h = 2000
            r = np.sqrt((a[:len(a) // h * h].reshape(-1, h) ** 2).mean(1)) if len(a) > h else np.zeros(1); l['env'] = np.clip(r / max(.02, np.percentile(r, 92)), 0, 1)
            if 'caps' not in l: l['caps'] = s.auto_caps(l['text'], l['len'])
        for sh in s.st['shots']:
            L = s.lines.get(sh.get('say')); pre = sh.get('pre', .10)
            d = sh.get('dur') or pre + L['len'] + sh.get('post', .2); n = round(d * FPS); sh.update(f0=f, n=n, t0=f / FPS, d=n / FPS)
            if L: L['start'] = f / FPS + pre
            s.shots.append(sh); f += n
        s.frames = f; s.dur = f / FPS
    @staticmethod
    def auto_caps(text, d):
        ch, cur = [], []
        for w in text.split():
            cur.append(w)
            if len(cur) == 3 or w[-1] in '.,!?': ch.append(' '.join(cur)); cur = []
        if cur: ch.append(' '.join(cur))
        n = sum(len(c) + 2 for c in ch); t = 0; out = []
        for c in ch: out.append([round(t / n * d, 2), c.upper() if c.endswith('!') else c]); t += len(c) + 2
        return out
    def at(s, f): return next(x for x in reversed(s.shots) if x['f0'] <= f)
    def mouth(s, who, t):
        for l in s.lines.values():
            if l['who'] == who and 'start' in l and 0 <= t - l['start'] < l['len']:
                e = l['env']; x = (t - l['start']) * 24; i = min(int(x), len(e) - 1); v = e[i]; return float(v) * (.72 + .28 * math.sin(t * 47))
        return None

class Director:
    def __init__(s, tl):
        import bpy
        from .world import PLACES
        from .characters import Character, hide
        s.tl, s.bpy, s.hide = tl, bpy, hide; s.world = PLACES[tl.st['place']](); s.cast = {k: Character(k, v) for k, v in tl.st['cast'].items()}
        c = bpy.data.cameras.new('cam'); s.cam = bpy.data.objects.new('cam', c); bpy.context.scene.collection.objects.link(s.cam); bpy.context.scene.camera = s.cam; c.sensor_fit = 'VERTICAL'; c.clip_end = 2000; c.clip_start = .05
    def val(s, v, t):
        if isinstance(v, list) and v and isinstance(v[0], list): return anim.track([(k[0], k[1] if len(k) == 2 else tuple(k[1:])) for k in v], t)
        return tuple(v) if isinstance(v, list) else v
    def frame(s, f, sh=None):
        """f may be fractional (shutter open / close); sh keeps those moments inside the same shot."""
        sh = sh or s.tl.at(f); t = f / FPS; tl = (f - sh['f0']) / FPS; u = (f - sh['f0']) / max(1, sh['n'] - 1); st = {}
        for k, v in sh.get('world', {}).items():
            if k in ('fbeard', 'fcrown') and isinstance(v[0], list) and tl < v[0][0]: continue      # appears only when it leaves the head
            st[k] = s.val(v, tl) if k not in ('puff', 'ring', 'hit', 'army') else v
        if 'hit' in st:
            h, a = st['hit']; q = tl - h; st['bell'] = a * math.exp(-max(q, 0) * .55) * math.sin(max(0, q) * 5.2)
        wind = st.get('wind', 0) or 0
        for n, ch in s.cast.items():
            c = sh.get('cast', {}).get(n); s.hide(ch.root, c is None)
            if c is None: continue
            P = anim.pose_at(c.get('pose', [[0, 'stand']]), tl, dur=c.get('snap', .30)); F = anim.face_at(c.get('face', [[0, 'neutral']]), tl)
            loc = list(s.val(c.get('at', [0, 0, 0]), tl)); yaw = s.val(c.get('yaw', 0), tl)
            if 'walk' in c: P = anim.walk(P, tl * c['walk'])
            for k in ('hyaw', 'hpitch', 'tilt', 'lean', 'hroll'):
                if k in c: P[k] = P.get(k, 0) + s.val(c[k], tl)
            tr = s.val(c.get('tremble', 0), tl)
            if tr: P['hroll'] = P.get('hroll', 0) + tr * (1.3 * math.sin(t * 39) + .8 * math.sin(t * 61 + 1)); loc[0] += tr * .005 * math.sin(t * 43); P['tyaw'] = P.get('tyaw', 0) + tr * .8 * math.sin(t * 36)
            ph = len(n) * 1.7; P['hyaw'] = P.get('hyaw', 0) + 1.1 * math.sin(t * .83 + ph) + .5 * math.sin(t * 1.9 + ph); P['hpitch'] = P.get('hpitch', 0) + .8 * math.sin(t * .61 + ph * 2); P['lean'] = P.get('lean', 0) + .35 * math.sin(t * .47 + ph)      # nobody alive is ever perfectly still
            def turn(a, b, c=c): return lambda x: (lambda p: p.get(a, 0) + p.get(b, 0))(anim.pose_at(c.get('pose', [[0, 'stand']]), x, dur=c.get('snap', .30)))
            lagp, lagy = (anim.swing(turn(*k), tl) for k in (('hpitch', 'tpitch'), ('hyaw', 'tyaw'))); step = 3.5 * math.sin(tl * c['walk'] * 2 * math.pi - .9) if 'walk' in c else 0; lagp += step
            gu = .6 * math.sin(t * 9.1) + .4 * math.sin(t * 14.7 + 1)      # gusts, not a metronome
            if wind: P['hroll'] = P.get('hroll', 0) + wind * 3 * gu
            if 'gaze' in c: F['gx'], F['gz'] = s.val(c['gaze'], tl)
            bl = (t * .31 + len(n) * .37) % 1                      # natural blink
            if bl < .035 and F.get('lid', 0) > .06 and F.get('lid') < .9: F['lid'] = F['lidR'] = 1.
            m = s.tl.mouth(n, t)
            if m is not None: F['mouth'] = m * c.get('loud', .6)
            elif 'mouth' in c: F['mouth'] = s.val(c['mouth'], tl)
            ch.pose(P, F, loc, yaw, t, wind)
            if ch.beard: s.hide(ch.beard, not s.on(c.get('beard', True), tl)); jaw = F.get('mouth', 0) * .05; ch.beard.matrix_basis = T((0, -.01 - wind * .03, -jaw)) @ R('X', .45 * max(-14, min(14, lagp)) - 5 * F.get('mouth', 0) - wind * (28 + 8 * gu) * (1 if c.get('tug') else 0)) @ R('Y', .35 * max(-14, min(14, lagy)))
            if ch.crown: s.hide(ch.crown, not s.on(c.get('crown', True), tl))
            if ch.cap: pull = s.val(c.get('cap', 0), tl); ch.cap.matrix_basis = T((0, .02, .50 - .09 * pull)) @ R('X', -6 + 14 * wind * gu + .12 * max(-25, min(25, lagp))) @ R('Z', 7 * wind * gu + .2 * max(-25, min(25, lagy))) @ S(1 + .10 * pull)
            if ch.cape: ch.cape.matrix_basis = ch.cape.matrix_basis @ R('X', .6 * max(-20, min(20, lagp))) @ R('Y', .4 * max(-20, min(20, lagy)))
            s.bpy.context.view_layer.update(); h = c.get('hold')
            if h in ('pillow', 'plain'):
                br = .02 * math.sin(t * 2); M = ch.torso.matrix_world
                st[h] = M @ T((0, -.36, .20 + br)) @ (R('X', 12) @ S(.92) if h == 'plain' else T((0, .20, .22)) @ R('X', 4) @ S(.80))
            if h in ('hammer', 'spoon'): st[h] = ch.hand['R'].matrix_world @ R('X', P.get('grip', 112) if h == 'hammer' else 158)
        # camera
        cm = sh['cam']; pos = Vector(s.val(cm['pos'], u)); look = Vector(s.val(cm.get('look', [0, 0, 1]), u)); fov = s.val(cm.get('fov', 40), u); sk = s.val(cm.get('shake', 0), tl) + cm.get('hand', .006) * 1.0
        jit = lambda a: math.sin(t * 31 * a + a) * .5 + math.sin(t * 17.3 * a + 2 * a) * .5; drift = lambda a: math.sin(t * .9 * a + a * 3)
        shk = s.val(cm.get('shake', 0), tl); pos = pos + Vector((jit(1), jit(1.13), jit(1.27))) * shk * .065 + Vector((drift(1) + .4 * drift(2.7), 0, drift(1.3) + .4 * drift(3.1))) * .010
        rot = (look - pos).to_track_quat('-Z', 'Y').to_matrix().to_4x4(); s.cam.matrix_world = T(pos) @ rot @ R('Z', s.val(cm.get('roll', 0), u) + jit(.9) * shk * .9 + .15 * drift(.8))
        d = s.cam.data; d.angle = math.radians(fov); d.dof.use_dof = 'f' in cm; d.dof.focus_distance = cm.get('focus', (look - pos).length); d.dof.aperture_fstop = cm.get('f', 2.8)
        L = {k: s.val(v, tl) for k, v in sh.get('light', {}).items()}; s.world.light(pos, Vector(s.val(cm['key'], u)) if 'key' in cm else look, **L)
        st.setdefault('fx', (look.x * .6 + pos.x * .4, look.y * .6 + pos.y * .4, 0)); s.world.apply(st, t, tl); return sh
    @staticmethod
    def on(v, tl): return v if isinstance(v, bool) else (tl < v if v >= 0 else tl >= -v)   # number = visible until that second
