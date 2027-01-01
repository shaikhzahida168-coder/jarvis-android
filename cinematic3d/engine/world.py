"""Places and big props. build(kind) returns a World whose apply(state) poses everything for one frame."""
import math, random
import numpy as np, bpy
from mathutils import Matrix, Vector
from .mesh import *
from .mats import mat, glow, img, FOG, fibre, cornea, iris as iris_mat, smoke, air
from .strands import curves
from . import physics, photo
from .characters import hide, beard_mesh, crown_mesh

def M_():
    mat('gold', (.62, .36, .08), rough=.3, metal=1, tex='noise', scale=2, bump=.2, dark=.6)
    return dict(stone=mat('stone', (.25, .26, .27), .85, tex='stone', scale=.6, bump=.9, dark=.35, moss=(.055, .085, .025)), wall=mat('wall', (.42, .36, .27), .9, tex='noise', scale=.5, bump=.5, dark=.6),
      base=mat('basewall', (.26, .25, .24), .9, tex='cobble', scale=.35, bump=1, dark=.3), timber=mat('timber', (.085, .045, .022), .8, tex='wood', scale=.8, bump=.6), wood=mat('wood', (.22, .12, .055), .7, tex='wood', scale=.9, bump=.6),
      thatch=mat('thatch', (.36, .25, .11), .95, tex='thatch', scale=.28, bump=1, dark=.3), slate=mat('slateroof', (.10, .13, .19), .7, tex='slate', scale=.22, bump=1, dark=.3),
      grass=mat('grass', (.10, .15, .05), .95, tex='noise', scale=.12, bump=.5, col2=(.075, .07, .035)), blade=mat('blade', (.13, .21, .05), .8), dirt=mat('dirt', (.10, .075, .05), .95, tex='noise', scale=.6, bump=.8),
      win=glow('window', (1, .44, .12), 2.6), bronze=mat('bronze', (.34, .20, .085), .36, metal=1, tex='noise', scale=.7, bump=.25, dark=.45), iron=mat('iron', (.07, .07, .08), .45, metal=.8, tex='noise', scale=2, bump=.3))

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
        rock = mat('giantrock', (.115, .112, .105), .9, tex='stone', scale=.045, bump=1, dark=.35, moss=(.045, .065, .018), wear=1.3); b = Build()
        def disp(x, y, z):
            d = fbm(x * .09 + seed, y * .09, z * .09, 5) * 2.2 + abs(fbm(x * .25, y * .25, z * .25 + seed, 3)) * .8; n = Vector((x, y, z)).normalized(); d += .55 * abs(fbm(x * .55, y * .55, z * .3 + seed, 4)) - .9 * max(0, .12 - abs(fbm(x * .11 + 7, y * .11, z * .06 + seed, 3))) / .12      # ledges and deep cracks
            if y > 5 and abs(x) < 11 and z < 13: d *= .35      # calmer rock on the face
            return (x + n.x * d, y + n.y * d, z + n.z * d)
        b.add(blob(36, 27, 46, 2.5, 90, disp), rock, T((0, 0, 0)))
        for sx in (-1, 1): b.add(blob(11, 11, 12, 2.4, 16, lambda x, y, z: tuple(np.array((x, y, z)) * (1 + .18 * fbm(x * .2 + seed, y * .2, z * .2)))), rock, T((sx * 20, 6, -3)))
        b.obj(name + 'body', s.root); pine = mat('pine', (.035, .07, .03), .9, tex='noise', scale=.4, bump=.6); tr = mat('timber2', (.07, .04, .02), .9); b = Build()
        for q in range(46):
            a = rng.uniform(0, 2 * math.pi); r = rng.uniform(.1, .95) ** .6 * 14; x, y = math.cos(a) * r, math.sin(a) * r * .72; z = 23.5 * max(0, 1 - (abs(x) / 18) ** 2.5 - (abs(y) / 13.5) ** 2.5) ** .4 - .2; h = rng.uniform(1.6, 3.0) * (2.2 if tuft and q == 0 else 1)
            if tuft and q == 0: x = y = 0; z = 23.2
            b.add(tube([(x, y, z - .5), (x, y, z + h * .4)], .12 * h / 2, 6), tr)
            for c in range(3): b.add(tube([(x, y, z + h * (.2 + c * .26)), (x, y, z + h * (.58 + c * .27))], [h * (.30 - .07 * c), .01], 9), pine)
        b.obj(name + 'trees', s.root)
        iris = iris_mat('giantiris', (.62, .20, .02), 6.1, .55); dark = mat('pupil', (.004, .004, .005), .2, wear=0); s.lid, s.eye, s.pup = [], [], []
        for sx in (-1, 1):
            e = empty(name + 'eye%d' % sx, s.root, T((sx * 6.3, ey, 8.5))); s.eye.append((e, sx)); Build().add(torus(3.35, .8, 40, 10, lambda a, c: 1 + .25 * math.sin(a * 7) * math.cos(a * 3), 1), rock, T((0, .6, 0)), R('X', 90)).obj(name + 'rim', e)
            one(name + 'ball', blob(6, 3, 6, 2, 16), iris, parent=e); one(name + 'cor', blob(6.1, 4.1, 6.1, 2, 18), cornea(), parent=e); p = empty(name + 'pup', e); s.pup.append(p); Build().add(blob(3.3, .8, 3.9, 2, 10), dark, T((0, 1.35, 0))).obj(name + 'pupm', p)
            l = empty(name + 'lid', e, T((0, 0, 3.4))); s.lid.append(l); one(name + 'lidm', blob(7.2, 4.6, 1, 2.6, 14), rock, T((0, .15, -.5)), parent=l)
        s.mouth = empty(name + 'mouth', s.root, T((0, 13.2, -.5))); Build().add(blob(11, .9, 9, 2.3, 18), mat('gmouthin', (.055, .022, .017), .62, tex='stone', scale=.16, bump=1, dark=.3, photo=False), T((0, -.4, 0))).add(torus(.5, .07, 40, 8, lambda a, c: 1 + .2 * math.sin(a * 9)), rock, S(11.4, 24, 9.4), R('X', 90)).add(blob(8.6, .7, 6.6, 2.2, 24, lambda x, y, z: (x * (1 + .10 * fbm(x * .5, z * .5, 1, 3)), y, z * (1 + .12 * fbm(x * .5, z * .5, 4, 3)))), glow('throat', (.014, .010, .009), 1), T((0, .05, -.5))).add(blob(1.7, 1, 1.5, 3, 14, lambda x, y, z: (x * (1 + .12 * fbm(x, z, 1, 3)), y, z * (1 + .15 * fbm(x * 2, z, 2, 3)))), mat('tooth', (.27, .24, .18), .7, tex='stone', scale=.25, bump=.8, photo=False), T((-1.4, .7, 3.3))).add(blob(1.5, 1, 1.2, 3, 14, lambda x, y, z: (x * (1 + .15 * fbm(x, z, 5, 3)), y, z * (1 + .2 * fbm(x * 2, z, 6, 3)))), mat('tooth', (.27, .24, .18), .7, tex='stone', scale=.25, bump=.8, photo=False), T((.7, .7, 3.5))).obj(name + 'mouthm', s.mouth)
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
        # grass: curved blades in patches, longer at the edges, short and trampled near the stones, some dry
        cl = []; nr = np.random.default_rng(12)
        for c, (col, hh, sp) in enumerate((((.085, .125, .030), .20, .42), ((.10, .135, .035), .27, .36), ((.20, .165, .065), .24, .34), ((.07, .11, .028), .13, .48), ((.12, .13, .045), .34, .30))):
            k = 520; xy = nr.normal(0, sp, (k, 2)); h = hh * nr.uniform(.35, 1.15, k); d = nr.normal(0, .5, (k, 2)) * h[:, None]; u = np.linspace(0, 1, 5); P = np.zeros((k, 5, 3)); P[..., :2] = xy[:, None] + d[:, None] * (u ** 1.8)[None, :, None]; P[..., 2] = h[:, None] * (u - .22 * u ** 3) - .03
            o = curves('clump%d' % c, P, nr.uniform(.0022, .0042, k), fibre('blade%d' % c, col, .35), tip=.12); cl.append(o.data); hide(o, True)
        for q in range(1500):
            a = rng.uniform(0, 2 * math.pi); r = (rng.uniform(5.5, 11) if q < 760 else rng.uniform(11, 20) if q < 1200 else rng.uniform(20, 36)); x, y = math.cos(a) * r, math.sin(a) * r; f = fbm(x * .16, y * .16, 3, 3); near = r < 6.6
            if f < -.28 and not near: continue
            z = -.06 + (fbm(x * .05, y * .05, 0) * .9 if r > 14 else 0) * min(1, (r - 14) / 20); o = bpy.data.objects.new('c', cl[3 if near and rng.random() < .7 else 2 if f > .25 and rng.random() < .7 else rng.randrange(5)]); o.matrix_basis = T((x, y, z)) @ R('Z', rng.uniform(0, 360)) @ S(rng.uniform(.8, 1.5) * (1 if r < 20 else 1.5)); bpy.context.scene.collection.objects.link(o)
        for q in range(1300):      # the field in front of the mountain
            x, y = rng.uniform(-26, 40), rng.uniform(-64, -24); o = bpy.data.objects.new('c', cl[rng.choice((0, 1, 1, 2, 4))]); o.matrix_basis = T((x, y, -.06 + fbm(x * .05, y * .05, 0) * .9 * min(1, (math.hypot(x, y) - 14) / 20))) @ R('Z', rng.uniform(0, 360)) @ S(rng.uniform(1.5, 2.6)); bpy.context.scene.collection.objects.link(o)
        # small things that make a real place: pebbles, fallen leaves, tufts between the stones
        b = Build()
        for q in range(260):
            a = rng.uniform(0, 2 * math.pi); r = rng.uniform(2.2, 9) ** 1.0; z = rng.uniform(.012, .035); b.add(blob(z * 3, z * 2.2, z * 1.6, 2.6, 3, lambda x, y, zz: (x * (1 + .4 * y / .05 * .1), y, zz)), m['stone'], T((math.cos(a) * r, math.sin(a) * r, .085 if r < 5.4 else .0)), R('Z', rng.uniform(0, 360)), R('X', rng.uniform(-30, 30)))
        b.obj('pebbles')
        mm = mat('ridge', (.17, .19, .21), .95, tex='stone', scale=.03, bump=1, dark=.4, moss=(.45, .5, .55)); ridge('r1', -235, 460, 62, 1.3, mm); ridge('r2', -310, 760, 120, 4.1, mm); ridge('r3', 130, 420, 50, 7.7, mm)
        s.giant = Giant('baby', (8.5, -74, 0), .92, 1); s.mom = Giant('mom', (-4, -172, 14), 3.6, 6, tuft=False)
        s._army(); s._fx(); s._light()
        s.pillow = empty('pillow'); beard_mesh('pillowm', s.pillow, (.62, .17, .025)); s.plain = empty('plain'); one('plainm', blob(.62, .26, .50, 2.6, 40, lambda x, y, z: (x * (1 + .5 * z * z), y * (1 + .30 * fbm(x * 5, z * 5, 1, 3)) + .020 * abs(fbm(x * 4 + z * 7, z * 3, 2, 4)) * (1 if y > 0 else -1), z * (1 + .6 * x * x))), mat('linen', (.44, .40, .32), .95, tex='noise', scale=1.5, bump=.9, wear=.9), parent=s.plain)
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
        s.drop = physics.drop([(x + (r3 - .5) * 1.6, y + 1.5 + 2 * r3, 2.6 + 7.5 * r2, r1, r2, r3) for _, x, y, ph, r1, r2, r3 in s.sol]); s.storm = physics.storm([(x, y, 0, r1, r2, r3) for _, x, y, ph, r1, r2, r3 in s.sol])
    def _fx(s):
        rng = random.Random(8); s.leaves = []; s.motes = []; s.streaks = []; s.puffs = []
        me = []
        for i, c in enumerate(((.20, .075, .018), (.24, .15, .035), (.11, .04, .015))):
            vs, fs = [], []
            for j in range(9):
                v = j / 8; w = .052 * math.sin(math.pi * v ** .8) ** .7 * (1 + .22 * math.sin(j * 2.6 + i))
                for k in (-1, -.5, 0, .5, 1): vs.append((k * w, (v - .5) * .17, .018 * k * k + .05 * (v - .5) ** 2 * 4 * (1 if i % 2 else -.6) + .006 * math.sin(j * 3 + k * 4)))
            fs = [[j * 5 + k, j * 5 + k + 1, j * 5 + k + 6, j * 5 + k + 5] for j in range(8) for k in range(4)]; me.append(one('leafm', (np.array(vs), fs), mat('leaf%d' % i, c, .62, tex='noise', scale=9, bump=.3, col2=tuple(q * .45 for q in c)))); hide(me[-1], True)
        def inst(src, n):
            o = bpy.data.objects.new(n, src.data); bpy.context.scene.collection.objects.link(o); return o
        for i in range(70): s.leaves.append((inst(me[i % 3], 'leaf'), rng.random(), rng.random(), rng.random(), rng.random()))
        q = one('mote', blob(.006, .006, .006, 2, 3), mat('mote', (.8, .72, .6), .9, wear=0)); hide(q, True); s.motes = [(inst(q, 'm'), rng.random(), rng.random(), rng.random()) for _ in range(46)]
        q = one('streak', tube([(0, -.13, 0), (.02, 0, .015), (0, .12, 0)], [.0015, .004, .001], 4), mat('straw', (.34, .25, .11), .8)); hide(q, True); s.streaks = [(inst(q, 's'), rng.random(), rng.random(), rng.random()) for _ in range(130)]
        q = one('puff', blob(1, 1, 1, 2, 12, lambda x, y, z: tuple(np.array((x, y, z)) * (1 + .35 * fbm(x * 3, y * 3, z * 3, 3)))), smoke('puff', (.30, .26, .21))); hide(q, True); s.puffs = [(inst(q, 'p'), rng.random(), rng.random(), rng.random()) for _ in range(70)]
        s.ring = [one('ring%d' % i, torus(1, .05 + .02 * i, 96, 8, lambda a, c: 1 + .5 * math.sin(a * 23 + i) * math.sin(a * 11), sz=1.6), smoke('wave', (.34, .30, .25), .35)) for i in range(3)]
    def _light(s):
        sc = bpy.context.scene; w = sc.world = bpy.data.worlds.new('w'); n = w.node_tree.nodes; e = n.new('ShaderNodeTexEnvironment'); e.image = img('sky'); w.cycles.sampling_method = 'AUTOMATIC'; w.node_tree.links.new(e.outputs[0], n['Background'].inputs[0]); s.bg = n['Background'].inputs[1]; s.skygain = 1.
        if photo.sky():
            import cv2
            s.skygain = .42 / float(cv2.imread(photo.sky(), -1)[:520].mean()); co, mp = n.new('ShaderNodeTexCoord'), n.new('ShaderNodeMapping'); mp.inputs['Rotation'].default_value = (0, 0, math.radians(photo.SKY_TURN)); w.node_tree.links.new(co.outputs['Generated'], mp.inputs[0]); w.node_tree.links.new(mp.outputs[0], e.inputs[0])
        s.air = one('air', blob(46, 46, 21, 14, 2), air(.0045))
        def li(n, t, **k):
            L = bpy.data.lights.new(n, t); o = bpy.data.objects.new(n, L); sc.collection.objects.link(o); [setattr(L, a, b) for a, b in k.items()]; return o
        s.sun = li('sun', 'SUN', angle=.014, color=(1, .76, .52)); s.key = li('key', 'AREA', shape='DISK', color=(1, .93, .85)); s.rim = li('rim', 'AREA', shape='DISK', color=(.72, .84, 1)); s.flash = li('flash', 'POINT', color=(1, .6, .2), shadow_soft_size=.6, energy=0)
    def light(s, cam, look, k=1., rim=1., sun=2.6, bg=.75, fog=150, flash=0, front=0):
        """Low morning sun through mist + real sky. The key is a big soft bounce (like a white sheet beside the camera), never a spotlight."""
        s.eye = Vector(cam); d = look - cam; L = d.length; f = d.normalized(); rt = f.cross(Vector((0, 0, 1))).normalized(); r = max(1.2, min(L, 14))
        def put(o, p, e, size): o.matrix_world = T(p) @ (look - p).to_track_quat('-Z', 'Y').to_matrix().to_4x4(); o.data.energy = e; o.data.size = size
        put(s.key, look - f * r * .75 - rt * r * .95 + Vector((0, 0, r * .8)), 15 * k * r * r, r * 1.1); put(s.rim, look + f * r * .7 + rt * r * .8 + Vector((0, 0, r * .9)), 13 * rim * r * r, r * .9)
        s.sun.matrix_world = Vector((-.66, .34 - 1.1 * front, -.40)).to_track_quat('-Z', 'Y').to_matrix().to_4x4(); s.sun.data.energy = sun * 1.25; s.bg.default_value = bg * s.skygain; FOG['dist'].default_value = fog * 1.9; s.flash.location = (0, -.6, 3.0); s.flash.data.energy = flash * .25
        s.air.matrix_world = T((cam.x * .5 + look.x * .5, cam.y * .5 + look.y * .5, 9.5)); hide(s.air, L > 30)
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
            elif mode == 'fly': X = (lambda q: T(q.to_translation() + Vector((0, 0, .95))) @ q.to_3x3().to_4x4() @ T((0, 0, -.95)))(physics.at(s.storm, i, ta)) @ R('Z', 180 + (r1 - .5) * 8)
            elif mode in ('fall', 'lie'): X = physics.at(s.drop, i, ta if mode == 'fall' else 4.4) @ T((0, 0, -1.0))
            o.matrix_basis = X
            if mode == 'fly' and (X.to_translation() - s.eye).length < 3.4: hide(o, True)
        # wind carries leaves and streaks from -Y to +Y
        cx, cy, cz = g('fx', (0, -1, 1.6))
        for o, a, b, c, d in s.leaves:
            sp = .25 + 9 * wind; y = ((a * 16 + t * sp * (.7 + .6 * b)) % 16) - 8; fall = (c * 5 - t * .35 * (1 - wind)) % 5; o.matrix_basis = T((cx + (b - .5) * 9 + .3 * math.sin(t * 2 + a * 9), cy + y, .05 + fall * (.5 if wind < .1 else 1))) @ R('X', t * (60 + 500 * wind) * (d + .3) + a * 360) @ R('Z', t * 90 * d + b * 360); hide(o, (o.matrix_basis.translation - s.eye).length < 2.2)
        for o, a, b, c in s.motes: o.matrix_basis = T((cx + (a - .5) * 6 + .25 * math.sin(t * .7 + b * 9), cy + (b - .5) * 6 + wind * 3 * ((t * 2 + c) % 1), .3 + ((c * 4 + t * .18) % 4)))
        for o, a, b, c in s.streaks:
            hide(o, wind < .25)
            if wind >= .25: y = ((a * 18 + t * 26 * (.7 + .5 * c)) % 18) - 9; o.matrix_basis = T((cx + (b - .5) * 8 + .4 * math.sin(t * 5 + a * 20), cy + y, .2 + c * 5 + .3 * math.sin(t * 7 + b * 20))) @ R('Z', 60 * math.sin(t * 6 + c * 9)) @ R('X', t * 500 * (a - .5) + b * 360) @ S(1 + c); hide(o, (o.matrix_basis.translation - s.eye).length < 1.6)
        pf = g('puff'); tp = tl - pf[0] if pf else -1   # [time, x, y, z, radius, size]
        for i, (o, a, b, c) in enumerate(s.puffs):
            q = tp / (.9 + .7 * b); v = pf and 0 < q < 1; hide(o, not v)
            if v: an = i / len(s.puffs) * 2 * math.pi; rr = pf[4] * (1 - (1 - q) ** 2.5) * (.75 + .4 * c); sz = pf[5] * (.5 + a) * math.sin(min(1, q * 1.15) * math.pi * .87) ** .8 * (1 - q * .55); o.matrix_basis = T((pf[1] + math.cos(an) * rr, pf[2] + math.sin(an) * rr, pf[3] + sz * .25 + .5 * b * q)) @ R('Z', i * 50 + 60 * q) @ S(max(.001, sz), max(.001, sz), max(.001, sz * .8))
        rg = g('ring'); 
        for i, o in enumerate(s.ring):
            q = tl - rg[0] - i * .13 if rg else -1; hide(o, not (rg and q > 0 and q * rg[1] < 130))
            if q > 0: rr = .8 + q * (rg[1] if rg else 1); o.matrix_basis = T((0, .75, .18 + rr * .012)) @ S(rr, rr, 1 + rr * .25)
        ob = {'pillow': s.pillow, 'plain': s.plain, 'fcrown': s.fcrown, 'fbeard': s.fbeard, 'hammer': s.hammer, 'spoon': s.spoon}
        for k, o in ob.items():
            v = g(k); hide(o, v is None)
            if v is not None: o.matrix_basis = v if isinstance(v, Matrix) else T(v[:3]) @ R('Z', v[3]) @ R('Y', v[4]) @ R('X', v[5]) @ S(v[6] if len(v) > 6 else 1)
        bpy.context.view_layer.update()
PLACES = {'bell_town': Town}
