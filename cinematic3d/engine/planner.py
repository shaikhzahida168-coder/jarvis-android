"""Script text -> story.json. An LLM (Groq free tier) picks looks, poses, shots from a fixed menu; rules take over if it is unreachable.
Script format, one line each:   NARRATOR: In this town, nobody wakes the baker.      KNIGHT: Wake up!      [wind]  [bell]  [wake]  [sleep]  [fly]  [fall]  [range]"""
import json, os, re, subprocess, random
from .anim import POSES, FACES
HERO, MARK = [0, -.42, .32], [[.35, -3.9, 0], [-1.3, -4.4, 0], [1.9, -4.8, 0]]
SIT = [p for p in POSES if p.startswith('sit')]; STAND = [p for p in POSES if not p.startswith('sit') and p not in ('fly', 'flail', 'windup', 'strike')]
SIZES, MOVES = ['close', 'medium', 'full', 'wide'], ['push', 'pull', 'crash', 'still', 'orbit']
FX = {
 'bell': dict(dur=2.0, cast='hero', size='wide', world=dict(hit=[.3, 17], ring=[.3, 15], puff=[.32, 0, .5, .25, 3.4, .3]), shake=[[.3, 0], [.36, 1.2], [1.4, .2]], sfx=[[.3, 'bell', 1.2], [.3, 'boom', .9]], flash=.3, impact=[[.31, .5, .35]]),
 'wake': dict(dur=1.8, view='giant', world=dict(glid=[[0, 1], [.5, .06]], rise=[[0, 0], [1.6, 1]], gshake=1, puff=[.1, 8, -60, -1, 30, 4.5]), shake=.35, sfx=[[0, 'rumble', 1.1], [.5, 'rocks', .7]]),
 'wind': dict(dur=1.7, view='giant', world=dict(glid=[[0, .06], [.5, .8]], rise=1, gmouth=[[.15, .05], [.9, 1.4]], army='hide', wind=[[.6, 0], [1.1, 1]], fx=[7, -42, 6]), shake=[[.6, .1], [1, .9]], sfx=[[.1, 'yawn', 1.1], [.8, 'gale', .7]]),
 'sleep': dict(dur=1.75, view='giant', world=dict(rise=[[.45, 1], [1.4, 0]], glid=[[0, .1], [1, 1]], army='hide', puff=[1.3, 8, -60, -1, 32, 5]), shake=[[1.2, 0], [1.4, .9], [1.75, .2]], sfx=[[0, 'lull', .9], [1.35, 'boom', 1.1]]),
 'fly': dict(dur=1.4, view='field', world=dict(wind=1, army='fly', army_t0=.05), shake=.5, sfx=[[0, 'gale', 1], [.3, 'scream', .5]]),
 'fall': dict(dur=1.5, view='field', world=dict(army='fall', army_t0=-.25, puff=[.75, 0, -15, .1, 9, 2]), shake=[[.5, .1], [.9, .8], [1.5, .1]], sfx=[[.5, 'clang', .9], [.8, 'clang', .8]]),
 'range': dict(dur=2.4, view='range', world=dict(army='stand', mlid=[[.6, 1], [1.25, .1]], mrise=[[.5, 0], [2.4, .66]]), shake=[[.8, 0], [1.3, .35]], sfx=[[.5, 'momwake', 1.2]])}
DEF = dict(color=[.26, .06, .36], trim=[.6, .52, .38], skin=[.55, .31, .2], scarf=[.66, .58, .44], hair=[.085, .035, .018], eyes=[.06, .42, .3], legs=[.07, .09, .15])
VILL = dict(outfit='armor', face='big', scale=1.3, bulk=1.25, color=[.1, .1, .14], skin=[.6, .36, .28], beard=[.62, .17, .025], crown=True, cape=[.38, .015, .02], brow=[.5, .13, .02], eyes=[.1, .2, .45])

def parse(txt):
    ev = []
    for l in txt.splitlines():
        l = l.strip()
        if not l or l.startswith('#'): continue
        m = re.match(r'^\[(\w+)\]$', l)
        if m:
            if m[1].lower() not in FX: raise SystemExit(f'Unknown effect [{m[1]}]. Use one of: {", ".join(FX)}')
            ev.append(('fx', m[1].lower())); continue
        m = re.match(r"^([A-Za-z][\w ']*):\s*(.+)$", l); ev.append(('say', m[1].strip().lower().replace(' ', '_'), m[2]) if m else ('say', 'narrator', l))
    return ev

def ask_llm(ev, names):
    sysm = ('You direct funny, dramatic 9:16 Roblox-style medieval shorts. Return ONLY JSON: {"cast":{name:{"outfit":"cloth|armor","color":[r,g,b],"skin":[r,g,b],"hair":[r,g,b],"beard":[r,g,b] or null,"nightcap":[r,g,b] or null,"crown":bool,"scale":0.9-1.35}},"beats":[{"i":index,"show":name,"size":..,"move":..,"pose":..,"face":..,"end_face":..}]} '
      f'Colours are linear 0..0.7 and every character owns a different strong colour. First cast name = calm seated hero, poses for it: {SIT}. Others stand, poses: {STAND}. faces: {list(FACES)}. size: {SIZES}. move: {MOVES}. One beat per spoken line, "show" = who is on screen (narrator is never on screen). Vary sizes, crash only on shouts, never two closes of the same person in a row.')
    body = json.dumps(dict(model=os.environ.get('GROQ_MODEL', 'openai/gpt-oss-120b'), temperature=.6, response_format={'type': 'json_object'}, messages=[dict(role='system', content=sysm), dict(role='user', content=json.dumps(dict(cast=names, lines=[dict(i=i, who=e[1], text=e[2]) for i, e in enumerate(ev) if e[0] == 'say'])))]))
    r = subprocess.run(['curl', '-s', '-m', '60', 'https://api.groq.com/openai/v1/chat/completions', '-H', 'Content-Type: application/json', '-H', 'Authorization: Bearer ' + os.environ.get('GROQ_API_KEY', 'gsk_proxy'), '-d', '@-'], input=body, capture_output=True, text=True)
    return json.loads(json.loads(r.stdout)['choices'][0]['message']['content'])

def camera(size, move, hero, pos, n):
    x, y, _ = pos; hz = 1.72 if hero else 2.3; s = -1 if hero else 1; side = .3 * (-1) ** n
    d, fov, lz = dict(close=(2.3, 41, hz), medium=(3.0, 46, hz - .1), full=(4.6, 46, hz - .45), wide=(5.8, 50, hz + .2))[size]
    if not hero: d = min(d, abs(y) + .3); lz += .05
    p = lambda k: [x + side * k, y + s * d * k, hz * (.95 if size in ('close', 'medium') else .8)]; a, b = dict(push=(1.1, .92), pull=(.85, 1.15), crash=(1.5, .9), still=(1, .99), orbit=(1, 1))[move]
    A, B = p(a), p(b)
    if move == 'orbit': A[0] -= .8; B[0] += .8
    return dict(pos=[[0, *A], [.25, *B], [1, B[0], B[1], B[2]]] if move == 'crash' else [[0, *A], [1, *B]], look=[x, y, lz], fov=fov, f=3 if size == 'close' else 6, **({'shake': [[0, 0], [.1, .5], [.8, .1]]} if move == 'crash' else {}))

def plan(txt, title, use_llm=True):
    ev = parse(txt); names = []
    for e in ev:
        if e[0] == 'say' and e[1] != 'narrator' and e[1] not in names: names.append(e[1])
    first = next((e[2].lower() for e in ev if e[0] == 'say' and e[1] == 'narrator'), ''); names.sort(key=lambda n: n.replace('_', ' ') not in first)   # the hero is the one the narrator opens with
    names = names or ['hero']; ai = {}
    if use_llm:
        try: ai = ask_llm(ev, names); print('planner: LLM plan received')
        except Exception as x: print('planner: LLM not reachable, using built-in rules (%s)' % type(x).__name__)
    rng = random.Random(title); okc = lambda c: isinstance(c, list) and len(c) == 3 and all(isinstance(v, (int, float)) for v in c); cast = {}
    for i, n in enumerate(names):
        c = dict(DEF if i == 0 else VILL); a = (ai.get('cast') or {}).get(n) or {}
        if i == 0: c['nightcap'] = c['color']
        elif i > 1 or (a and a.get('outfit') != 'armor'): c = dict(DEF, face='big', scale=1.15, color=[rng.uniform(.05, .6) for _ in range(3)])
        for k in ('color', 'skin', 'hair', 'beard', 'nightcap'):
            if okc(a.get(k)): c[k] = [min(.75, max(.005, v)) for v in a[k]]
            elif k in a and a[k] is None: c.pop(k, None)
        if 'crown' in a: c['crown'] = bool(a['crown'])
        if c.get('crown'): c.pop('nightcap', None)
        if isinstance(a.get('scale'), (int, float)) and i: c['scale'] = min(1.35, max(.9, a['scale']))
        cast[n] = c
    beats = {b.get('i'): b for b in ai.get('beats', []) if isinstance(b, dict)}; lines, shots, last, asleep = [], [], None, True
    for i, e in enumerate(ev):
        sid = '%02d' % (i + 1)
        if e[0] == 'fx':
            f = json.loads(json.dumps(FX[e[1]])); v = f.pop('view', None); sh = f.pop('shake', 0); sh_ = dict(id=f'{sid}_{e[1]}', dur=f['dur'], world=f['world'], sfx=f['sfx'], cast={})
            for q in ('flash', 'impact'):
                if q in f: sh_[q] = f[q]
            if v == 'giant': sh_.update(cam=dict(pos=[[0, 5, -21, 3], [1, 6, -26, 5]], look=[8.3, -62, 13.5], fov=52, shake=sh), light=dict(k=0, rim=0, fog=260, sun=5, front=1))
            elif v == 'field': sh_.update(cam=dict(pos=[[0, .3, -3.6, 1.4], [1, .3, -3, 1.4]], look=[0, -15, 3], fov=56, shake=sh))
            elif v == 'range': sh_.update(cam=dict(pos=[[0, .5, -.9, 1.55], [1, .55, -.4, 1.35]], look=[[0, 0, -3.6, 2.2], [1, 0, -4.5, 3.75]], fov=[[0, 48], [1, 70]], shake=sh), light=dict(fog=260))
            else: sh_.update(cam=dict(pos=[[0, .8, -6, 1.5], [1, 1, -6.8, 1.8]], look=[0, 0, 2.2], fov=50, shake=sh), cast={names[0]: dict(at=HERO, pose=[[0, 'sitears']], face=[[0, 'sleep']])})
            shots.append(sh_); continue
        b = beats.get(i, {}); who = e[1] if e[1] != 'narrator' else b.get('show') if b.get('show') in names else names[min(len(shots) % 2, len(names) - 1)]; h = who == names[0]; loud = '!' in e[2]
        if not shots: who, h = (names[0], True)
        pose = b.get('pose') if b.get('pose') in (SIT if h else STAND) else ('sitsleep' if not shots else 'sithug') if h else ('shout' if loud else 'proud'); face = b.get('face') if b.get('face') in FACES else ('sleepy' if h else 'furious' if loud else 'angry')
        size = b.get('size') if b.get('size') in SIZES else 'medium'; move = b.get('move') if b.get('move') in MOVES else ('crash' if loud else 'push')
        if not shots: size, move = 'full', 'pull'
        if (who, size) == last == (who, 'close'): size = 'medium'
        last = (who, size); pos = HERO if h else MARK[(names.index(who) - 1) % len(MARK)]; lid = 'l%02d' % (i + 1); lines.append(dict(id=lid, who=e[1], text=e[2]))
        act = dict(at=pos, yaw=0 if h else 176, pose=[[0, pose]], face=[[0, face]] + ([[.9, b['end_face']]] if b.get('end_face') in FACES else []), loud=.6 if h else .9)
        if h and pose in ('sithug', 'sitsleep'): act['hold'] = 'plain'
        shots.append(dict(id=f'{sid}_{who}', say=lid, pre=.12, post=.22, cam=camera(size, move, h, pos, i), cast={who: act}, sfx=[[0, 'whoosh', .5]] if move in ('crash', 'pull') else []))
    mus = []
    for s in shots: m = 'storm' if s['id'].endswith(('fly', 'wind')) else 'tense' if s['id'].endswith(('wake', 'range')) else 'none' if s['id'].endswith('bell') else 'sneaky'; mus += [[s['id'], m]] if not mus or mus[-1][1] != m else []
    return dict(title=title, place='bell_town', cast=cast, music=mus, lines=lines, shots=shots)
