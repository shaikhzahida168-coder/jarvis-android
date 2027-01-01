"""Places and big props. build(kind) returns a World whose apply(state) poses everything for one frame."""
import math, random
import numpy as np, bpy
from mathutils import Matrix, Vector
from .mesh import *
from .mats import mat, glow, img, FOG
from .characters import hide, beard_mesh, crown_mesh

def M_():
    mat('gold', (.62, .36, .08), rough=.3, metal=1, tex='noise', scale=2, bump=.2, dark=.6)
    return dict(stone=mat('stone', (.25, .26, .27), .85, tex='stone', scale=.6, bump=.9, dark=.35, moss=(.055, .085, .025)), wall=mat('wall', (.42, .36, .27), .9, tex='noise', scale=.5, bump=.5, dark=.6),
      base=mat('basewall', (.26, .25, .24), .9, tex='cobble', scale=.35, bump=1, dark=.3), timber=mat('timber', (.085, .045, .022), .8, tex='wood', scale=.8, bump=.6), wood=mat('wood', (.22, .12, .055), .7, tex='wood', scale=.9, bump=.6),
      thatch=mat('thatch', (.36, .25, .11), .95, tex='thatch', scale=.28, bump=1, dark=.3), slate=mat('slateroof', (.10, .13, .19), .7, tex='slate', scale=.22, bump=1, dark=.3),
      grass=mat('grass', (.10, .15, .05), .95, tex='noise', scale=.12, bump=.5, col2=(.075, .07, .035)), blade=mat('blade', (.13, .21, .05), .8), dirt=mat('dirt', (.10, .075, .05), .95, tex='noise', scale=.6, bump=.8),
      win=glow('window', (1, .48, .13), 4.5), bronze=mat('bronze', (.60, .33, .11), .28, metal=1, tex='noise', scale=.7, bump=.25, dark=.45), iron=mat('iron', (.07, .07, .08), .45, metal=.8, tex='noise', scale=2, bump=.3))

def prism(w, d, h, o=.0):
    """Thick gable roof, ridge along Y."""
    t = .22; x = w / 2 + o; y = d / 2 + o
    p = [(-x, 0), (0, h), (x, 0), (x + .1, t * .6), (0, h + t * 1.5), (-x - .1, t * .6)]; n = 10; vs = []
    for j in range(n + 1): vs += [(a, -y + 2 * y * j / n, b + .05 * math.sin(j * 1.9)) for a, b in p]
    fs = [[j * 6 + k, j * 6 + (k + 1) % 6, (j + 1) * 6 + (k + 1) % 6, (j + 1) * 6 + k] for j in range(n) for k in range(6)]
    return np.array(vs, float), fs + [[0, 5, 4, 1], [1, 4, 3, 2], [n * 6, n * 6 + 1, n * 6 + 4, n * 6 + 5], [n * 6 + 1, n * 6 + 2, n * 6 + 3, n * 6 + 4]]

def house(name, m, w, d, h, roof, loc, yaw, rng):
    b = Build(); X = T(loc) @ R('Z', yaw); b.add(box(w, d, .9), m['base'], X, T((0, 0, .4))); b.add(box(w * .97, d * .97, h), m['wall'], X, T((0, 0, .8 + h / 2)))
    for sx in (-1, 1):
        for sy in (-1, 1): b.add(box(.2, .2, h + .1), m['timber'], X, T((sx * w * .48, sy * d * .48, .8 + h / 2)))
    for z in (.85, .8 + h * .55, .8 + h):
        for sy in (-1, 1): b.add(box(w, .16, .16), m['timber'], X, T((0, sy * d * .485, z)))
        for sx in (-1, 1): b.add(box(.16, d, .16), m['timber'], X, T((sx * w * .485, 0, z)))
    for sy in (-1, 1):
        for sx in (-1, 1): b.add(box(.13, .12, h * .62), m['timber'], X, T((sx * w * .36, sy * d * .49, .8 + h * .28)), R('Y', sx * 32))
        vs = np.array([(-w * .485, sy * d * .48, .8 + h), (w * .485, sy * d * .48, .8 + h), (0, sy * d * .48, .8 + h + w * .62)]); b.add((vs, [[0, 1, 2]]), m['wall'], X)
        for x in ((-.24, .24) if sy < 0 else (0,)):
            b.add(box(.58, .06, .72), m['win'], X, T((x * w, sy * d * .487, .8 + h * .62)))
            for c in (-.3, 0, .3): b.add(box(.06, .12, .78), m['timber'], X, T((x * w + c, sy * d * .492, .8 + h * .62)))
            for c in (-.37, 0, .37): b.add(box(.68, .12, .06), m['timber'], X, T((x * w, sy * d * .492, .8 + h * .62 + c)))
    b.add(box(.85, .1, 1.5), m['wood'], X, T((0, -d * .49, .85))); b.add(box(.5, .5, 1.9), m['base'], X, T((w * .25, d * .2, .8 + h + w * .55)))
    b.add(prism(w, d, w * .64, .38), m[roof], X, T((0, 0, .72 + h))); return b.obj(name)

def tree(b, m, loc, h, rng, leaf=None):
    def br(p, d, l, r, n):
        q = p + d * l; mid = p + d * l * .5 + Vector((rng.uniform(-.1, .1), rng.uniform(-.1, .1), 0)) * l; b.add(tube([p, mid, q], [r, r * .8, r * .62], 6), m)
        if n:
            for _ in range(rng.choice((2, 3))): br(q, (d + Vector((rng.uniform(-.8, .8), rng.uniform(-.8, .8), rng.uniform(-.1, .5)))).normalized(), l * rng.uniform(.6, .78), r * .6, n - 1)
    br(Vector(loc), Vector((rng.uniform(-.1, .1), 0, 1)).normalized(), h * .34, h * .035, 4)

def ridge(name, y, w, h, seed, m, snow=True):
    nx, ny = 120, 16; vs = []
    for j in range(ny + 1):
        for i in range(nx + 1):
            x = (i / nx - .5) * w; v = j / ny; e = 1 - abs(v * 2 - 1); r = abs(fbm(x / w * 9 + seed, v * 1.3, seed, 6)); z = h * e ** .8 * (.35 + .9 * (1 - r) ** 2.2) * (.55 + .45 * abs(math.sin(x / w * 7 + seed)))
            vs.append((x, y + (v - .5) * w * .16, z - 2))
    return one(name, (np.array(vs), [[j * (nx + 1) + i, j * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i] for j in range(ny) for i in range(nx)]), m)

class Giant:
    """A mountain that is really somebody asleep."""
    def __init__(s, name, loc, k, seed=1, tuft=True, yaw=0):
        s.k, s.loc, s.yaw = k, loc, yaw; ey = 12.6 if tuft else 15.2; s.root = empty(name); rng = random.Random(seed)
        rock = mat('giantrock', (.20, .20, .21), .9, tex='stone', scale=.045, bump=1, dark=.35, moss=(.075, .11, .035)); b = Build()
        def disp(x, y, z):
            d = fbm(x * .09 + seed, y * .09, z * .09, 5) * 2.2 + abs(fbm(x * .25, y * .25, z * .25 + seed, 3)) * .8; n = Vector((x, y, z)).normalized()
            if y > 5 and abs(x) < 11 and z < 13: d *= .35      # calmer rock on the face
            return (x + n.x * d, y + n.y * d, z + n.z * d)
        b.add(blob(36, 27, 46, 2.5, 46, disp), rock, T((0, 0, 0)))
        for sx in (-1, 1): b.add(blob(11, 11, 12, 2.4, 16, lambda x, y, z: tuple(np.array((x, y, z)) * (1 + .18 * fbm(x * .2 + seed, y * .2, z * .2)))), rock, T((sx * 20, 6, -3)))
        b.obj(name + 'body', s.root); pine = mat('pine', (.035, .07, .03), .9, tex='noise', scale=.4, bump=.6); tr = mat('timber2', (.07, .04, .02), .9); b = Build()
        for q in range(46):
            a = rng.uniform(0, 2 * math.pi); r = rng.uniform(.1, .95) ** .6 * 14; x, y = math.cos(a) * r, math.sin(a) * r * .72; z = 23.5 * max(0, 1 - (abs(x) / 18) ** 2.5 - (abs(y) / 13.5) ** 2.5) ** .4 - .2; h = rng.uniform(1.6, 3.0) * (2.2 if tuft and q == 0 else 1)
            if tuft and q == 0: x = y = 0; z = 23.2
            b.add(tube([(x, y, z - .5), (x, y, z + h * .4)], .12 * h / 2, 6), tr)
            for c in range(3): b.add(tube([(x, y, z + h * (.2 + c * .26)), (x, y, z + h * (.58 + c * .27))], [h * (.30 - .07 * c), .01], 9), pine)
        b.obj(name + 'trees', s.root)
        iris = glow('giantiris', (1, .30, .02), 1.9); dark = mat('pupil', (.008, .008, .01), .15, coat=1); hi = glow('spark', (1, 1, 1), 1.6); s.lid, s.eye, s.pup = [], [], []
        for sx in (-1, 1):
            e = empty(name + 'eye%d' % sx, s.root, T((sx * 6.3, ey, 8.5))); s.eye.append((e, sx)); Build().add(torus(3.35, .8, 40, 10, lambda a, c: 1 + .25 * math.sin(a * 7) * math.cos(a * 3), 1), rock, T((0, .6, 0)), R('X', 90)).obj(name + 'rim', e)
            one(name + 'ball', blob(6, 3, 6, 2, 16), iris, parent=e); p = empty(name + 'pup', e); s.pup.append(p); Build().add(blob(3.3, .8, 3.9, 2, 10), dark, T((0, 1.35, 0))).add(blob(1.1, .5, 1.1, 2, 8), hi, T((.8, 1.75, 1.0))).obj(name + 'pupm', p)
            l = empty(name + 'lid', e, T((0, 0, 3.4))); s.lid.append(l); one(name + 'lidm', blob(7.2, 4.6, 1, 2.6, 14), rock, T((0, .15, -.5)), parent=l)
        s.mouth = empty(name + 'mouth', s.root, T((0, 13.2, -.5))); Build().add(blob(11, .9, 9, 2.3, 18), mat('gmouthin', (.16, .012, .012), .6), T((0, -.4, 0))).add(torus(.5, .07, 40, 8, lambda a, c: 1 + .2 * math.sin(a * 9)), rock, S(11.4, 24, 9.4), R('X', 90)).add(blob(6.2, .7, 4.6, 2.2, 12), mat('throat', (.03, .003, .004), .9), T((0, .05, -.9))).add(blob(1.7, 1, 1.5, 4, 6), mat('tooth', (.5, .48, .42), .6), T((-1.4, .7, 3.3))).add(blob(1.5, 1, 1.2, 4, 6), mat('tooth', (.5, .48, .42), .6), T((.7, .7, 3.5))).obj(name + 'mouthm', s.mouth)
    def pose(s, rise, lid, mouth, gx, t, shake=0):
        x, y, z = s.loc; k = s.k; s.root.matrix_basis = T((x + shake * math.sin(t * 41) * .25, y, z + rise * 14 * k)) @ R('Z', s.yaw) @ R('X', -3 * rise + 3 * mouth) @ R('Y', 1.5 * math.sin(t * .9) * rise) @ S(k)
        for l, (e, sx), p in zip(s.lid, s.eye, s.pup): l.matrix_basis = T((0, 0, 3.5)) @ S(1, 1, max(.02, 7.0 * lid)); hide(p, lid > .97); p.matrix_basis = T((gx, 0, -.5))
        s.mouth.matrix_basis = T((0, 13.0 + 1.7 * mouth, -2.5 * mouth - .5)) @ S(.45 + .55 * mouth, 1, max(.03, mouth)); 

class Town:
    """Medieval village square with a great bell. +Y = village, -Y = field, army and mountains."""
    SOLDIERS = 104
    def __init__(s):
        m = s.m = M_(); rng = random.Random(11); s.rng = rng
        b = Build(); n = 90; vs = [((i / n - .5) * 500, (j / n - .5) * 500 - 80, 0) for j in range(n + 1) for i in range(n + 1)]
        vs = [(x, y, -.06 + (fbm(x * .05, y * .05, 0) * .9 if math.hypot(x, y) > 14 else 0) * min(1, (math.hypot(x, y) - 14) / 20)) for x, y, z in vs]
        one('ground', (np.array(vs), [[j * (n + 1) + i, j * (n + 1) + i + 1, (j + 1) * (n + 1) + i + 1, (j + 1) * (n + 1) + i] for j in range(n) for i in range(n)]), m['grass'])
        # plaza: rings of real stones
        b.add(lathe([(0, -.02), (5.4, -.02), (5.6, -.1)], 48), m['dirt']); paver = mat('paver', (.23, .24, .25), .8, tex='stone', scale=.7, bump=.9, dark=.4, moss=None); paver2 = mat('paver2', (.17, .18, .2), .8, tex='stone', scale=.7, bump=.9, dark=.4)
        r = 2.25
        while r < 5.4:
            k = int(2 * math.pi * r / .62); o = rng.random()
            for q in range(k):
                a = (q + o) * 360 / k; b.add(blob(.52, 2 * math.pi * r / k * .92, .16, 6, 5), rng.choice((paver, paver2)), R('Z', a), T((r, 0, rng.uniform(-.02, .02))), R('X', rng.uniform(-3, 3)), R('Y', rng.uniform(-3, 3)))
            r += .58
        b.obj('plaza'); b = Build()
        for rr, z, h in ((2.05, .09, .24), (1.7, .27, .2)):
            k = 18 if rr > 2 else 15
            for q in range(k): b.add(blob(.62, 2 * math.pi * rr / k * .97, h, 7, 6), m['stone'], R('Z', q * 360 / k + rr * 10), T((rr - .25, 0, z)))
            b.add(lathe([(0, z + h * .46), (rr - .5, z + h * .46), (rr - .5, 0)], 40), m['stone'])
        b.add(blob(1.25, .62, .30, 6, 8), m['stone'], T((0, -.52, .47)))          # Otto's seat: top z=.62
        for sx in (-1, 1):
            b.add(blob(.5, .5, 3.7, 7, 12, lambda x, y, z: (x * (1 - .05 * z), y * (1 - .05 * z), z)), m['stone'], T((sx * 1.55, .75, 2.1))); b.add(blob(.68, .68, .26, 6, 6), m['stone'], T((sx * 1.55, .75, .5))); b.add(blob(.64, .64, .2, 6, 6), m['stone'], T((sx * 1.55, .75, 3.85)))
            tt = np.linspace(0, 3.4 * math.pi, 34); b.add(tube([(sx * 1.55 + .17 * (1 - q / 36) * math.cos(a), .485, 1.9 + .17 * (1 - q / 36) * math.sin(a)) for q, a in enumerate(tt)], .016, 6), mat('carve', (.05, .055, .06), .9))
            b.add(tube([(sx * 1.45, .75, 3.1), (sx * .85, .75, 3.95)], .09, 8), m['timber'])
        b.add(blob(4.3, .42, .40, 8, 10), m['timber'], T((0, .75, 4.15))); b.add(prism(1.5, 4.0, .75, .2), m['slate'], T((0, .75, 4.35)), R('Z', 90)); b.obj('gantry')
        s.bell = empty('bell', None, T((0, .75, 3.95))); b = Build(); prof = [(.0, 0), (.2, -.01), (.34, -.07), (.42, -.2), (.47, -.45), (.52, -.7), (.60, -.92), (.74, -1.12), (.86, -1.24), (.88, -1.30), (.80, -1.32), (.70, -1.2), (.5, -.9), (.4, -.3), (.0, -.1)]
        b.add(lathe(prof, 56), m['bronze'], T((0, 0, -.16)))
        for z, r0 in ((-.52, .485), (-.58, .495), (-1.08, .70), (-1.38, .862)): b.add(torus(r0, .022, 56, 8), m['bronze'], T((0, 0, z)))
        for q in range(10): b.add(blob(.1, .05, .17, 2.5, 5), m['bronze'], R('Z', q * 36), T((0, -.545, -.84)), R('X', -14))
        b.add(torus(.13, .045, 20, 8), m['iron'], T((0, 0, -.1)), R('X', 90)); b.obj('bellm', s.bell); s.clap = empty('clap', s.bell, T((0, 0, -.3))); Build().add(tube([(0, 0, 0), (0, 0, -1.1)], .03, 8), m['iron']).add(blob(.22, .22, .26, 2, 8), m['iron'], T((0, 0, -1.16))).obj('clapm', s.clap)
        # village
        for i, (w, d, h, rf, x, y, yw) in enumerate([(4.2, 5, 2.2, 'thatch', -7.2, 9.5, 24), (4.6, 5, 2.5, 'slate', 7.4, 10, -22), (4, 5, 2.4, 'slate', -3.2, 17, 8), (4.4, 5, 2.2, 'thatch', 4.0, 18.5, -10), (4.5, 6, 2.6, 'thatch', -11.5, 19, 30), (4.5, 6, 2.6, 'slate', 12, 19.5, -30), (4, 5, 2.2, 'thatch', -11, 1.5, 78), (4, 5, 2.4, 'slate', 11.5, 2.5, -80), (5, 5, 2.8, 'slate', .5, 27, 0)]): house('house%d' % i, m, w, d, h, rf, (x, y, 0), yw, rng)
        b = Build(); X = T((-5.2, 27, 0)); b.add(box(4.4, 4.4, 13), m['base'], X, T((0, 0, 6.5))); b.add(tube([(0, 0, 13), (0, 0, 20.5)], [3.5, .05], 8), m['slate'], X); b.add(tube([(0, 0, 20.3), (0, 0, 22)], .07, 6), m['iron'], X)
        for z in (6, 10.5):
            for k in (-1, 1): b.add(box(.7, .1, 1.5), m['win'], X, T((k * .9, -2.2, z)))
        b.obj('tower'); b = Build()
        for x, y, h in ((-5, 6.3, 5), (5.4, 6.0, 5.5), (-9, 13, 6), (9.3, 15, 6.5), (1, 13.5, 5), (-8.5, -3, 5.5), (9, -3.5, 6), (-14, 8, 7), (15, 9, 7)): tree(b, m['timber'], (x, y, -.1), h, rng)
        for sx in (-1, 1):
            for q in range(7):
                x = sx * (4.2 + q * .55); b.add(tube([(x, 5.0 + q * .12, -.1), (x + rng.uniform(-.05, .05), 5.0 + q * .12, rng.uniform(.9, 1.15))], [.06, .05], 6), m['wood'])
            for z in (.35, .75): b.add(tube([(sx * 4.1, 5, z), (sx * 7.6, 5.75, z + .04)], .035, 6), m['wood'])
        pk = mat('pumpkin', (.62, .20, .03), .45, tex='noise', scale=1.2, bump=.3)
        for x, y, r in ((-2.75, 1.5, .33), (-3.2, 1.15, .22), (2.95, 1.8, .36), (3.4, 1.35, .25), (-6, 4.2, .35), (5.1, 4, .4)):
            b.add(torus(r * .55, r * .5, 40, 12, lambda a, c: 1 + .12 * abs(math.sin(a * 5)), .92), pk, T((x, y, r * .42))); b.add(tube([(x, y, r * .75), (x + .04, y, r * 1.2)], [.05, .03], 6), m['timber'])
        for x, y in ((3.9, 3.0), (-4.3, 3.1), (4.5, 3.5)):
            b.add(lathe([(.0, 0), (.3, 0), (.38, .25), (.4, .45), (.38, .65), (.3, .9), (.0, .9)], 22), m['wood'], T((x, y, 0))); [b.add(torus(q, .025, 26, 6), m['iron'], T((x, y, z))) for z, q in ((.2, .37), (.7, .375))]
        b.obj('props'); s.lamps = []
        for x, y in ((-3.3, 3.4), (3.5, 4.3), (-6.2, -2.4), (6.2, -1.8)):
            b = Build(); b.add(tube([(x, y, 0), (x, y, 2.5), (x - .05 * x / abs(x) * 8, y - .1, 2.65)], [.07, .055, .04], 8), m['timber']); lx = x - .4 * x / abs(x)
            for a in range(4): b.add(tube([(lx + .13 * (1 if a % 2 else -1), y - .1 + .13 * (1 if a > 1 else -1), 2.1), (lx + .11 * (1 if a % 2 else -1), y - .1 + .11 * (1 if a > 1 else -1), 2.5)], .015, 5), m['iron'])
            b.add(tube([(lx, y - .1, 2.5), (lx, y - .1, 2.66)], [.2, .03], 8), m['iron']); b.add(blob(.3, .3, .04, 6, 4), m['iron'], T((lx, y - .1, 2.08))); b.add(blob(.13, .13, .22, 2.2, 7), glow('flame', (1, .45, .1), 14), T((lx, y - .1, 2.28))); b.obj('lamp'); L = bpy.data.lights.new('lamp', 'POINT'); L.energy = 75; L.color = (1, .5, .18); L.shadow_soft_size = .15; o = bpy.data.objects.new('lampl', L); o.location = (lx, y - .1, 2.28); bpy.context.scene.collection.objects.link(o)
        # grass clumps (shared meshes)
        cl = []
        for c in range(4):
            b = Build()
            for q in range(38):
                x, y = rng.gauss(0, .28), rng.gauss(0, .28); h = rng.uniform(.10, .28); d = Vector((rng.uniform(-.1, .1), rng.uniform(-.1, .1), 0)); b.add(tube([(x, y, -.03), Vector((x, y, h * .6)) + d * .4, Vector((x, y, h)) + d], [.011, .009, .001], 3, cap=False), m['blade'])
            o = b.obj('clump%d' % c); cl.append(o.data); hide(o, True)
        for q in range(620):
            a = rng.uniform(0, 2 * math.pi); r = rng.uniform(5.5, 15) if q < 440 else rng.uniform(15, 30); o = bpy.data.objects.new('c', rng.choice(cl)); o.matrix_basis = T((math.cos(a) * r, math.sin(a) * r, -.05)) @ R('Z', rng.uniform(0, 360)) @ S(rng.uniform(.8, 1.6)); bpy.context.scene.collection.objects.link(o)
        mm = mat('ridge', (.17, .19, .21), .95, tex='stone', scale=.03, bump=1, dark=.4, moss=(.45, .5, .55)); ridge('r1', -235, 460, 62, 1.3, mm); ridge('r2', -310, 760, 120, 4.1, mm); ridge('r3', 130, 420, 50, 7.7, mm)
        s.giant = Giant('baby', (8.5, -74, 0), .92, 1); s.mom = Giant('mom', (-4, -172, 14), 3.6, 6, tuft=False)
        s._army(); s._fx(); s._light()
        s.pillow = empty('pillow'); beard_mesh('pillowm', s.pillow, (.62, .17, .025)); s.plain = empty('plain'); one('plainm', blob(.62, .26, .50, 2.6, 12, lambda x, y, z: (x * (1 + .5 * z * z), y, z * (1 + .6 * x * x))), mat('linen', (.62, .58, .48), .95, tex='noise', scale=1.5, bump=.4), parent=s.plain)
        s.fcrown = empty('fcrown'); crown_mesh('fcrownm', s.fcrown); s.fbeard = empty('fbeard'); beard_mesh('fbeardm', s.fbeard, (.62, .17, .025))
        s.hammer = empty('hammer'); b = Build(); b.add(tube([(0, 0, -.35), (0, 0, .95)], .035, 10), m['wood']); b.add(blob(.66, .34, .34, 6, 10), m['iron'], T((0, 0, .98))); [b.add(torus(.17, .03, 24, 8), mat('gold'), T((x, 0, .98)), R('Y', 90)) for x in (-.26, .26)]; b.add(blob(.1, .1, .1, 2, 6), mat('gold'), T((0, 0, -.37))); b.obj('hammerm', s.hammer)
        s.spoon = empty('spoon'); Build().add(tube([(0, 0, -.06), (0, 0, .42)], [.016, .012], 8), m['wood']).add(blob(.11, .045, .16, 2.2, 8), m['wood'], T((0, 0, .48))).obj('spoonm', s.spoon)
    def _army(s):
        rng = random.Random(3); st = mat('steel', (.13, .15, .18), .38, metal=.9, tex='noise', scale=1.5, bump=.25); cl = mat('tabard', (.16, .02, .03), .9, tex='knit', scale=5, bump=.3); dk = mat('void', (.004, .004, .006), .9); ey = glow('soleye', (1, .95, .8), 2.2); wd = s.m['wood']; b = Build()
        b.add(blob(.62, .42, .62, 4, 7), cl, T((0, 0, 1.05))); b.add(blob(.66, .46, .22, 3, 6), st, T((0, 0, 1.3)))
        for k in (1, -1): b.add(blob(.26, .3, .74, 4, 5), st, T((k * .15, 0, .38))); b.add(blob(.26, .42, .16, 3, 5), st, T((k * .15, -.06, .08))); b.add(blob(.24, .27, .58, 3, 5), st, T((k * .42, -.03, 1.05)), R('X', -14)); b.add(blob(.3, .3, .24, 2.6, 6), st, T((k * .42, 0, 1.33)))
        b.add(blob(.56, .52, .56, 3.2, 10), st, T((0, 0, 1.68))); b.add(blob(.46, .1, .13, 5, 5), dk, T((0, -.235, 1.68))); b.add(torus(.275, .03, 24, 6), st, T((0, 0, 1.56))); b.add(tube([(0, 0, 1.9), (0, 0, 2.12)], [.06, .008], 7), st); [b.add(blob(.075, .03, .05, 2, 5), ey, T((k * .11, -.28, 1.68))) for k in (1, -1)]
        b.add(tube([(-.5, -.25, 0), (-.5, -.25, 2.5)], .025, 6), wd); b.add(tube([(-.5, -.25, 2.45), (-.5, -.25, 2.85)], [.07, .004], 6), st); b.add(lathe([(0, .06), (.14, .05), (.33, .015), (.36, 0), (.33, -.02), (0, -.02)], 22), st, T((.44, -.26, .95)), R('X', 90)); b.add(blob(.14, .1, .14, 2, 6), mat('gold'), T((.44, -.32, .95)))
        o = b.obj('soldier'); me = o.data; hide(o, True); s.sol = []
        for i in range(s.SOLDIERS):
            row = i // 13; c = i % 13 - 6; x = (abs(c) * 1.25 + (2.3 if c else 0)) * (1 if c > 0 else -1) if c else None
            if c == 0: x = (1 if row % 2 else -1) * 2.35
            o = bpy.data.objects.new('sol%d' % i, me); bpy.context.scene.collection.objects.link(o); s.sol.append((o, x + rng.uniform(-.12, .12), -12 - row * 1.9 + rng.uniform(-.15, .15), rng.uniform(0, 6.28), rng.random(), rng.random(), rng.random()))
    def _fx(s):
        rng = random.Random(8); s.leaves = []; s.motes = []; s.streaks = []; s.puffs = []
        lm = [mat('leaf%d' % i, c, .7) for i, c in enumerate(((.6, .22, .03), (.5, .35, .05), (.35, .08, .02)))]; v = np.array([(0, -.11, 0), (.055, 0, .02), (0, .12, 0), (-.055, 0, .02)]); me = [one('leafm', (v, [[0, 1, 2], [0, 2, 3]]), q) for q in lm]; [hide(o, True) for o in me]
        def inst(src, n):
            o = bpy.data.objects.new(n, src.data); bpy.context.scene.collection.objects.link(o); return o
        for i in range(70): s.leaves.append((inst(me[i % 3], 'leaf'), rng.random(), rng.random(), rng.random(), rng.random()))
        q = one('mote', blob(.011, .011, .011, 2, 3), glow('mote', (1, .75, .42), 1.4)); hide(q, True); s.motes = [(inst(q, 'm'), rng.random(), rng.random(), rng.random()) for _ in range(46)]
        q = one('streak', tube([(0, -1.2, 0), (0, 0, 0), (0, 1.2, 0)], [.001, .012, .001], 4), glow('streak', (.75, .85, 1), .9)); hide(q, True); s.streaks = [(inst(q, 's'), rng.random(), rng.random(), rng.random()) for _ in range(60)]
        q = one('puff', blob(1, 1, 1, 2, 9, lambda x, y, z: tuple(np.array((x, y, z)) * (1 + .35 * fbm(x * 3, y * 3, z * 3, 3)))), mat('puff', (.42, .38, .33), 1)); hide(q, True); s.puffs = [(inst(q, 'p'), rng.random(), rng.random(), rng.random()) for _ in range(70)]
        s.ring = [one('ring%d' % i, torus(1, .018 + .008 * i, 90, 8, sz=.6), glow('ring', (1, .66, .22), 5)) for i in range(3)]
    def _light(s):
        sc = bpy.context.scene; w = sc.world = bpy.data.worlds.new('w'); n = w.node_tree.nodes; e = n.new('ShaderNodeTexEnvironment'); e.image = img('sky'); w.node_tree.links.new(e.outputs[0], n['Background'].inputs[0]); s.bg = n['Background'].inputs[1]
        def li(n, t, **k):
            L = bpy.data.lights.new(n, t); o = bpy.data.objects.new(n, L); sc.collection.objects.link(o); [setattr(L, a, b) for a, b in k.items()]; return o
        s.sun = li('sun', 'SUN', angle=.06, color=(1, .80, .60)); s.key = li('key', 'AREA', shape='DISK', color=(1, .90, .78)); s.rim = li('rim', 'AREA', shape='DISK', color=(.55, .74, 1)); s.flash = li('flash', 'POINT', color=(1, .6, .2), shadow_soft_size=.6, energy=0)
    def light(s, cam, look, k=1., rim=1., sun=2.6, bg=.75, fog=150, flash=0, front=0):
        s.eye = Vector(cam); d = look - cam; L = d.length; f = d.normalized(); rt = f.cross(Vector((0, 0, 1))).normalized(); r = max(1.2, min(L, 14))
        def put(o, p, e, size): o.matrix_world = T(p) @ (look - p).to_track_quat('-Z', 'Y').to_matrix().to_4x4(); o.data.energy = e; o.data.size = size
        put(s.key, look - f * r * .8 - rt * r * .75 + Vector((0, 0, r * .75)), 21 * k * r * r, r * .5); put(s.rim, look + f * r * .7 + rt * r * .8 + Vector((0, 0, r * .9)), 34 * rim * r * r, r * .5)
        s.sun.matrix_world = Vector((-.62, .30 - 1.1 * front, -.52)).to_track_quat('-Z', 'Y').to_matrix().to_4x4(); s.sun.data.energy = sun; s.bg.default_value = bg; FOG['dist'].default_value = fog; s.flash.location = (0, -.6, 3.0); s.flash.data.energy = flash
    def apply(s, st, t, tl):
        """st: resolved channel values, t: global seconds, tl: seconds inside the shot."""
        g = st.get; a = g('bell', 0.); s.bell.matrix_basis = T((0, .75, 3.95)) @ R('Y', a); s.clap.matrix_basis = T((0, 0, -.3)) @ R('Y', -a * 1.5)
        s.giant.pose(g('rise', 0.), g('glid', 1.), g('gmouth', 0.), g('gaze', 0.), t, g('gshake', 0.)); s.mom.pose(g('mrise', 0.), g('mlid', 1.), 0, 0, t); hide(s.mom.mouth, True)
        wind = g('wind', 0.); mode = g('army', 'stand'); ta = tl - g('army_t0', 0.)
        for i, (o, x, y, ph, r1, r2, r3) in enumerate(s.sol):
            if mode == 'hide': hide(o, True); continue
            hide(o, False); X = T((x, y, 0)) @ R('Z', 180 + (r1 - .5) * 8)
            if mode == 'stand': X = X @ R('X', math.sin(t * 1.3 + ph) * 1.2)
            elif mode == 'shock':       # bowed by the sound wave, which travels outwards
                q = max(0, ta - (-y - 8) / 26); k = math.exp(-q * 1.7) * math.sin(min(q * 7, 30)); X = X @ R('X', -38 * k if q > 0 else 0) @ T((0, 0, .25 * abs(k)))
            elif mode == 'fly':
                q = max(0, ta - r1 * .55); up = (1 - math.exp(-q * 1.1)) * (2.5 + 9 * r2) + .3 * math.sin(t * 3 + ph) * min(1, q); X = T((x * (1 + .12 * q) + (r3 - .5) * 4 * min(1, q), y + (4 + 5 * r3) * min(q, 2.2) * .8, up)) @ R('X', q * (90 + 240 * r1) * (1 if r2 > .5 else -1)) @ R('Y', q * 130 * (r3 - .5)) @ T((0, 0, -1.0)) @ T((0, 0, 1.0 * (1 - min(1, q)))) @ R('Z', 180)
            elif mode == 'fall':
                h = 4 + 9 * r2; q = ta - r1 * .45; z = max(.0, h - 13 * max(0, q) ** 2); ld = math.sqrt(h / 13); imp = q - ld; b = abs(math.sin(min(imp, .36) / .36 * math.pi)) * .5 if imp > 0 else 0; X = T((x + (r3 - .5) * 1.6, y + 1.5 + 2 * r3, z + b + .28)) @ R('Z', r1 * 360) @ R('X', (1 - min(1, max(0, q / ld))) * 200 * (r2 - .5) + 88 * (1 if r3 > .5 else -1)) @ T((0, 0, -.9))
            elif mode == 'lie': X = T((x + (r3 - .5) * 1.6, y + 1.5 + 2 * r3, .28)) @ R('Z', r1 * 360) @ R('X', 88 * (1 if r3 > .5 else -1) + 3 * math.sin(t * 5 + ph) * (r2 > .7)) @ T((0, 0, -.9))
            o.matrix_basis = X
        # wind carries leaves and streaks from -Y to +Y
        cx, cy, cz = g('fx', (0, -1, 1.6))
        for o, a, b, c, d in s.leaves:
            sp = .25 + 9 * wind; y = ((a * 16 + t * sp * (.7 + .6 * b)) % 16) - 8; fall = (c * 5 - t * .35 * (1 - wind)) % 5; o.matrix_basis = T((cx + (b - .5) * 9 + .3 * math.sin(t * 2 + a * 9), cy + y, .05 + fall * (.5 if wind < .1 else 1))) @ R('X', t * (60 + 500 * wind) * (d + .3) + a * 360) @ R('Z', t * 90 * d + b * 360); hide(o, (o.matrix_basis.translation - s.eye).length < 2.2)
        for o, a, b, c in s.motes: o.matrix_basis = T((cx + (a - .5) * 6 + .25 * math.sin(t * .7 + b * 9), cy + (b - .5) * 6 + wind * 3 * ((t * 2 + c) % 1), .3 + ((c * 4 + t * .18) % 4)))
        for o, a, b, c in s.streaks:
            hide(o, wind < .25)
            if wind >= .25: y = ((a * 18 + t * 26 * (.7 + .5 * c)) % 18) - 9; o.matrix_basis = T((cx + (b - .5) * 8, cy + y, .2 + c * 5)) @ S(1, .6 + wind, 1); hide(o, (o.matrix_basis.translation - s.eye).length < 3.2)
        pf = g('puff'); tp = tl - pf[0] if pf else -1   # [time, x, y, z, radius, size]
        for i, (o, a, b, c) in enumerate(s.puffs):
            q = tp / (.9 + .7 * b); v = pf and 0 < q < 1; hide(o, not v)
            if v: an = i / len(s.puffs) * 2 * math.pi; rr = pf[4] * (1 - (1 - q) ** 2.5) * (.75 + .4 * c); sz = pf[5] * (.5 + a) * math.sin(min(1, q * 1.15) * math.pi * .87) ** .8 * (1 - q * .55); o.matrix_basis = T((pf[1] + math.cos(an) * rr, pf[2] + math.sin(an) * rr, pf[3] + sz * .25 + .5 * b * q)) @ R('Z', i * 50 + 60 * q) @ S(max(.001, sz), max(.001, sz), max(.001, sz * .8))
        rg = g('ring'); 
        for i, o in enumerate(s.ring):
            q = tl - rg[0] - i * .13 if rg else -1; hide(o, not (rg and q > 0 and q * rg[1] < 130))
            if q > 0: rr = .8 + q * (rg[1] if rg else 1); o.matrix_basis = T((0, .75, 2.9 - min(2.3, rr * .10))) @ S(rr, rr, .8 + rr * .3)
        ob = {'pillow': s.pillow, 'plain': s.plain, 'fcrown': s.fcrown, 'fbeard': s.fbeard, 'hammer': s.hammer, 'spoon': s.spoon}
        for k, o in ob.items():
            v = g(k); hide(o, v is None)
            if v is not None: o.matrix_basis = v if isinstance(v, Matrix) else T(v[:3]) @ R('Z', v[3]) @ R('Y', v[4]) @ R('X', v[5]) @ S(v[6] if len(v) > 6 else 1)
        bpy.context.view_layer.update()
PLACES = {'bell_town': Town}
