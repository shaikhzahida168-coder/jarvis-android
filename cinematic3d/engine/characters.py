"""Character factory. One jointed rig, many looks (see CAST options). Characters face -Y, feet at z=0."""
import math, random
from mathutils import Matrix, Vector
from .mesh import *
from .mats import mat, glow, hair, fibre, cornea, iris as iris_mat
from .strands import curves, locks, fuzz

def sweater_mat(n, c): WOOL['knit_' + n] = c; return mat('knit_' + n, c, rough=.92, tex='knit', scale=2.6, bump=.9, dark=.34, sheen=.25)
def wool(o, dens=9000, ln=.024):
    """Loose fibres on every knitted part of an object."""
    for i, m in enumerate(o.data.materials):
        if m.name.startswith('knit_'): c = WOOL[m.name]; fuzz(o, [m.name], fibre('wool_' + m.name, tuple(q * 1.25 for q in c)), dens, ln, .00055, seed=i)
    return o
WOOL = {}
def GINGER(c): return (c[0] * .60, c[1] * .55, c[2] * .45)      # hair scatters light inside, so the fibre itself must be deeper

class Character:
    """joints: root torso head + arm/fore/leg/shin per side. Pose = dict, see anim.POSES."""
    def __init__(s, name, o):
        s.name, s.o = name, o; s.scale = o.get('scale', 1); W = s.W = o.get('bulk', 1.0)
        rng = random.Random(name); col = o.get('color', (.6, .05, .03)); skin = o.get('skin', (.55, .31, .19))
        s.skin = mat('skin_' + name, skin, rough=.48, sss=.12)
        s.root = empty(name); s.hip = empty(name + '_hip', s.root); s.torso = empty(name + '_torso', s.hip); s.head = empty(name + '_head', s.torso)
        armor = o.get('outfit') == 'armor'
        if armor:
            top = mat('armor_' + name, col, rough=.34, metal=.9, tex='scroll', scale=1.5, bump=.55, dark=3.2, col2=tuple(c * .5 for c in col)); sleeve = top
            legs = mat('armorleg_' + name, tuple(c * .8 for c in col), rough=.4, metal=.9, tex='slate', scale=1.6, bump=.4)
            trim = mat('gold', (.62, .36, .08), rough=.3, metal=1, tex='noise', scale=2, bump=.2, dark=.6)
        else:
            top = sleeve = sweater_mat(name, col); legs = mat('trouser_' + name, o.get('legs', (.10, .075, .06)), rough=.95, tex='knit', scale=3.6, bump=.6, dark=.5)
            trim = sweater_mat(name + '_trim', o.get('trim', tuple(c * .55 for c in col)))
        boot = mat('boot_' + name, o.get('boots', (.10, .045, .02)) if not armor else (.05, .05, .06), rough=.45, tex='noise', scale=3, bump=.3, metal=.7 if armor else 0)
        # --- torso (origin = waist)
        b = Build(); b.add(blob(.66 * W, .44 * W, .62, 4, 14, lambda x, y, z: (x * (1 + .10 * z), y * (1 + .12 * math.cos(z * 4)), z)), top, T((0, 0, .29)))
        if armor:
            b.add(torus(.31 * W, .055, 40, 10, sz=1.3), trim, T((0, 0, .03)), S(1.08, .74, 1)); b.add(blob(.16, .06, .14, 4, 6), trim, T((0, -.25 * W, .03)))
            for k in range(11):
                a = 2 * math.pi * k / 11; b.add(blob(.19 * W, .05, .36, 5, 6), legs, R('Z', math.degrees(a)), T((0, -.27 * W, -.16)), R('X', -12))
                b.add(blob(.14 * W, .03, .05, 5, 4), trim, R('Z', math.degrees(a)), T((0, -.33 * W, -.32)), R('X', -12))
            b.add(torus(.275 * W, .085, 40, 10, sz=.8), mat('furcore_' + name, tuple(c * .5 for c in o.get('fur', (.035, .03, .035))), .95), T((0, 0, .60)), S(1.12, .84, 1)); g = []
            for k in range(420):
                a = rng.uniform(0, 2 * math.pi); q = rng.uniform(.62, 1.14); d = Vector((math.cos(a), math.sin(a) * .8, rng.uniform(-.75, .25))); p0 = Vector((math.cos(a) * .36 * W * q, math.sin(a) * .25 * W * q, .655 - .16 * max(0, q - .8) + rng.uniform(-.02, .02))); sw = Vector((rng.uniform(-.04, .04), rng.uniform(-.04, .04), 0))
                g.append(([p0, p0 + d * .05 + Vector((0, 0, .012)), p0 + d * .10 + sw * .5 + Vector((0, 0, -.015)), p0 + d * .145 + sw + Vector((0, 0, -.06))], [.030, .028, .018, .003]))
            curves(name + '_fur', locks(g, 46, 7, stray=.12, seed=5), .0011, hair('fur_' + name, o.get('fur', (.035, .03, .035)), .5, .7), s.torso, .15)
            b.add(blob(.15, .05, .15, 2, 8), trim, T((0, -.245 * W, .36))); b.add(blob(.075, .05, .075, 2, 8), mat('rubygem', (.16, .003, .008), .06, coat=1, wear=.1), T((0, -.27 * W, .36)))
        else:
            b.add(torus(.30 * W, .055, 44, 10, lambda a, c: 1 + .16 * math.cos(a * 30)), trim, T((0, 0, .02)), S(1.03, .70, 1.2))
            if o.get('scarf'):
                sc = sweater_mat(name + '_scarf', o['scarf'])
                for z, r, q in ((.60, .235, .085), (.69, .215, .08)):
                    b.add(torus(r, q, 60, 14, lambda a, c: 1 + .13 * math.cos(a * 16 + c * 1.0)), sc, T((0, -.01, z)), R('X', 5), S(1.1, .95, 1))
                b.add(blob(.17, .07, .36, 5, 8, lambda x, y, z: (x * (1 + .08 * math.cos(z * 60)), y, z)), sc, T((.13, -.235 * W, .43)), R('Y', -8), R('X', -4))
            if o.get('patch'): b.add(blob(.13, .02, .13, 8, 5), mat('patch', o['patch'], tex='knit', scale=5, bump=.6), T((-.15, -.236 * W, .15)), R('Y', 8))
        b.add(blob(.26, .24, .2, 3, 8), s.skin, T((0, 0, .65))); wool(b.obj(name + '_body', s.torso))
        Build().add(blob(.56 * W, .40 * W, .28, 4, 8), legs, T((0, 0, -.02))).obj(name + '_pelvis', s.hip)
        # --- limbs
        s.arm, s.fore, s.leg, s.shin, s.hand = {}, {}, {}, {}, {}
        s.sh = .37 * W; s.hx = .155 * W
        for side, k in (('L', 1), ('R', -1)):
            a = s.arm[side] = empty(name + 'arm' + side, s.torso); f = s.fore[side] = empty(name + 'fore' + side, a)
            b = Build(); r = .25 * (1 if not armor else 1.0)
            b.add(blob(r, r * 1.05, .44, 3, 10, lambda x, y, z: (x * (1 + .25 * z), y * (1 + .25 * z), z)), sleeve, T((0, 0, -.13)))
            if armor:
                b.add(blob(.44, .42, .26, 3, 10), top, T((k * .05, 0, .05)), R('Y', k * 16)); b.add(torus(.19, .022, 28, 8), trim, T((k * .07, 0, -.03)), R('Y', k * 16), S(1.08, 1.05, 1))
                for q in range(5):
                    an = (q - 2) * .5; p0 = Vector((k * (.10 + .03 * math.cos(an)), math.sin(an) * .15, .15)); d = Vector((k * .5, math.sin(an) * .35, 1))
                    b.add(tube([p0, p0 + d * .09, p0 + d * .2 + Vector((-k * .04, 0, .03))], [.028, .018, .002], 7), trim)
            wool(b.obj(name + '_ua' + side, a)); b = Build()
            b.add(blob(.245, .255, .36, 3, 10, lambda x, y, z: (x * (1 - .25 * z), y * (1 - .25 * z), z)), sleeve, T((0, 0, -.10)))
            b.add(torus(.088, .034, 30, 8, lambda a, c: 1 + .2 * math.cos(a * 18), sz=1.5), trim, T((0, 0, -.27)))
            hm = boot if armor else s.skin; b.add(blob(.15, .10, .16, 3.2, 8), hm, T((0, 0, -.37)))
            for q in range(4): b.add(tube([(-k * .0 + (q - 1.5) * .036, .0, -.42), ((q - 1.5) * .037, -.015, -.475), ((q - 1.5) * .035, -.055, -.49), ((q - 1.5) * .034, -.08, -.46)], [.024, .023, .021, .014], 8), hm)
            b.add(tube([(-k * .06, -.02, -.34), (-k * .1, -.05, -.38), (-k * .085, -.085, -.42)], [.027, .025, .016], 8), hm); wool(b.obj(name + '_fa' + side, f))
            s.hand[side] = empty(name + 'hand' + side, f, T((0, -.04, -.42)))
            l = s.leg[side] = empty(name + 'leg' + side, s.hip); h = s.shin[side] = empty(name + 'shin' + side, l)
            Build().add(blob(.275 * W, .29 * W, .48, 3.4, 10), legs, T((0, 0, -.17))).obj(name + '_th' + side, l)
            b = Build(); b.add(blob(.265 * W, .27 * W, .36, 3.4, 10), legs, T((0, 0, -.10)))
            if armor: b.add(blob(.18, .1, .2, 3, 7), top, T((0, -.12, 0))); b.add(tube([(0, -.14, .03), (0, -.2, .06), (0, -.27, .13)], [.035, .02, .002], 7), trim)
            b.add(blob(.25, .27, .2, 3.5, 8), boot, T((0, 0, -.24))); b.add(blob(.25, .43, .17, 3, 10, lambda x, y, z: (x, y, z * (1 + .5 * y))), boot, T((0, -.08, -.325))); b.add(blob(.265, .45, .045, 5, 8), mat('sole', (.02, .015, .01), .8), T((0, -.08, -.395)))
            if not armor:
                for q in range(3): b.add(tube([(-.07, -.13 - q * .03, -.18 - .035 * q), (0, -.155 - q * .035, -.17 - .035 * q), (.07, -.13 - q * .03, -.18 - .035 * q)], .011, 6), mat('lace', (.25, .15, .07)))
            b.obj(name + '_sh' + side, h)
        s._head(o, rng, trim, armor)
        if armor and o.get('cape'):
            s.cape = empty(name + '_cape', s.torso, T((0, .24 * W, .60))); cm = mat('cape_' + name, o['cape'], rough=.85, tex='knit', scale=7, bump=.15, dark=.7, sheen=.08); vs, fs = [], []; nx, nz = 24, 16
            for j in range(nz + 1):
                for i in range(nx + 1):
                    u = i / nx * 2 - 1; v = j / nz; vs.append((u * (.40 + .24 * v) * W, .05 * math.sin(u * 9 + v) * v ** .5 + .16 * v - .10 * u * u, -1.22 * v))
            fs = [[j * (nx + 1) + i, j * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i] for j in range(nz) for i in range(nx)]
            one(name + '_capem', (np.array(vs), fs), cm, parent=s.cape)
        else: s.cape = None

    def _head(s, o, rng, trim, armor):
        n = s.name; hd = s.head; big = o.get('face') == 'big'; HW, HD, HH = (.60, .54, .56) if not big else (.62, .56, .66); fy = -HD / 2; s.fy = fy
        b = Build(); b.add(blob(HW, HD, HH, 3.6, 16 if big else 44, (lambda x, y, z: (x * (1 - .22 * z + (.10 if z < -.1 else 0) * (-z - .1) * 6), y, z)) if big else (lambda x, y, z: (x, y - (.011 * math.exp(-(((abs(x) - .125) / .062) ** 4 + ((z + .012) / .062) ** 4)) + .006 * math.exp(-((x / .035) ** 2 + ((z + .075) / .04) ** 2)) if y < -.1 else 0), z))), s.skin, T((0, 0, .28)))      # closed eyes and a small nose are shaped into the face
        for k in (1, -1): b.add(blob(.07, .12, .15, 2.4, 7), s.skin, T((k * HW * .5, .01, .27)))
        if big:
            b.add(blob(.15, .17, .15, 2.1, 10), mat('nose_' + n, tuple(c * q for c, q in zip(o.get('skin'), (1.05, .74, .66))), .42, sss=.16), T((0, fy - .05, .225)))
        b.obj(n + '_headm', hd)
        white = mat('eyewhite', (.80, .76, .71), .32, wear=.10); black = mat('pupil', (.004, .004, .005), .2, wear=0); ec = o.get('eyes', (.05, .30, .22))
        dark = mat('lipline', (.10, .028, .022), .55, wear=.2); lashm = mat('lash', (.055, .022, .016), .6); nr = np.random.default_rng(31); brow = mat('brow_' + n, o.get('brow', (.05, .02, .01)), .6)
        s.ex = .135 if not big else .125; s.ez = .27 if not big else .36; s.ew, s.eh = (.15, .15) if not big else (.17, .185); dep = .035 if not big else .10; s.dep = dep
        s.eye, s.iris, s.lid, s.lash, s.brow, s.cor, s.ball = {}, {}, {}, {}, {}, {}, {}
        for side, k in (('L', 1), ('R', -1)):
            e = s.eye[side] = empty(n + 'eye' + side, hd, T((k * s.ex, fy + .006, s.ez)))
            s.ball[side] = one(n + 'ew' + side, blob(s.ew, dep, s.eh, 2.2, 14), white, parent=e); s.cor[side] = one(n + 'co' + side, blob(s.ew * .985, dep + .022, s.eh * .985, 2.1, 16), cornea(), parent=e)
            i = s.iris[side] = empty(n + 'ir' + side, e); q = .102 if not big else .086; b = Build(); iris = iris_mat('iris_' + n, ec, q)
            b.add(blob(q, .010, q, 2, 14), iris, T((0, -dep * .5 - .001, 0))); b.add(blob(q * .44, .012, q * .44, 2, 10), black, T((0, -dep * .5 - .0015, 0))); b.obj(n + 'irm' + side, i)
            s.lid[side] = empty(n + 'lid' + side, e, T((0, 0, s.eh / 2))); lw = s.ew * 1.08
            one(n + 'lidm' + side, blob(lw, dep + .036, 1, 2.5, 14), mat('lid_' + n, tuple(c * q for c, q in zip(o.get('skin'), (.92, .71, .61))), .5, photo=False, wear=.3), T((0, -.0, -.5)), parent=s.lid[side])
            s.lash[side] = empty(n + 'lash' + side, e); one(n + 'lam' + side, tube([(-lw * .53, 0, -.008), (-lw * .25, -.012, .003), (lw * .25, -.012, .003), (lw * .53, 0, -.008)], [.002, .0042, .0042, .002], 8), lashm, T((0, -dep * .5 - .015, 0)), parent=s.lash[side]); m_ = 120; v_ = np.linspace(-1, 1, m_) + nr.normal(0, .012, m_); L_ = (.026 if not big else .022) * (1 - .35 * v_ ** 2) * nr.uniform(.7, 1.1, m_); u_ = np.linspace(0, 1, 6); P_ = np.zeros((m_, 6, 3)); P_[..., 0] = (v_ * lw * .52)[:, None] + (v_ * .5 + nr.normal(0, .12, m_))[:, None] * L_[:, None] * u_; P_[..., 1] = -dep * .5 - .016 + .012 * (v_ ** 2)[:, None] - L_[:, None] * u_ * .85; P_[..., 2] = -.008 * (v_ ** 2)[:, None] + L_[:, None] * (-.55 * u_ + .75 * u_ ** 2); curves(n + 'lash' + side, P_, .0011, hair('lashhair', (.018, .010, .008), .4, .2), s.lash[side], .15)
            s.brow[side] = empty(n + 'br' + side, hd); g = []; bm = hair('browh_' + n, tuple(GINGER(o.get('brow', (.05, .02, .01)))), .4)
            for q in range(26 if big else 15):
                v = q / (25 if big else 14); x = k * (v - .5) * (.2 if big else .17); z = (.018 if big else .008) * math.sin(v * math.pi) - (0 if big else .010 * v); h = (1 if big else .42) * (.65 + .5 * math.sin(v * 2.6 + .3)); dx = k * (.016 + .030 * v)
                g.append(([(x, .012, z - .016 * h), (x + dx * .4, -.016 * h, z + .012 * h), (x + dx, -.022 * h, z + .030 * h + rng.uniform(-.005, .005) * h), (x + dx * 2.1, -.008 * h, z + (.040 - .030 * v) * h)], [.018 * h, .016 * h, .010 * h, .002]))
            curves(n + 'brh' + side, locks(g, 90 if big else 46, 7, grow=1.2, stray=.08, seed=7), .00085 if big else .0006, bm, s.brow[side], .2)
        # mouth
        s.mz = .115 if not big else .085; s.mouth = empty(n + 'mouth', hd, T((0, fy + .004, s.mz))); s.mopen = empty(n + 'mop', s.mouth); b = Build(); mw = .15 if not big else .2
        b.add(blob(mw, .03, .13, 2.3, 10), mat('mouthin', (.05, .004, .004), .6)); b.add(blob(mw * .78, .03, .03, 5, 6), white, T((0, -.006, .044))); b.add(blob(mw * .6, .03, .05, 2, 7), mat('tongue', (.5, .08, .07), .4), T((0, -.005, -.04)))
        if big: b.add(torus(.5, .09, 32, 8), mat('lip_' + n, tuple(c * q for c, q in zip(o.get('skin'), (1, .62, .6))), .4), S(mw * 1.0, .04, .135), R('X', 90))
        b.obj(n + 'mopm', s.mopen); s.mline = {}
        for nm, c in (('flat', 0), ('smile', -.022), ('frown', .022)):
            s.mline[nm] = one(n + 'ml' + nm, tube([(-mw * .5, .004, -c), (-mw * .2, -.006, c * .5), (mw * .2, -.006, c * .5), (mw * .5, .004, -c)], [.0015, .0048, .0048, .0015], 8), dark, parent=s.mouth)
        s.beard = s.crown = None; s.cap = None
        if o.get('hair'):   # clay-like tufts all around, under the cap
            hm = mat('haircore_' + n, tuple(c * .35 for c in o['hair']), .95); g = []; b = Build()
            b.add(blob(HW * 1.03, HD * 1.03, HH * .62, 3.2, 12), hm, T((0, .03, .43)))
            for ly in range(3):
                for q in range(30):
                    a = math.radians(-62 + q / 29 * 304); ca, sa = math.cos(a), math.sin(a); front = sa < -.45; ln = (.10 if front else .34) * rng.uniform(.8, 1.15)
                    r0 = Vector((ca * HW * .5, .03 + sa * HD * .5, .50 - ly * .03)); out = Vector((ca, sa, 0)); sw = Vector((-sa, ca, 0)) * rng.uniform(-.05, .09)
                    g.append((bez(r0, r0 + out * .07 + Vector((0, 0, -ln * .3)), r0 + out * .075 + sw + Vector((0, 0, -ln * .7)), r0 + out * (.035 + .02 * ly) + sw * 1.7 + Vector((0, 0, -ln)), 7), [.03, .046, .050, .044, .033, .018, .003]))
            for q in range(7):  # fringe swept to the side
                x = -.2 + q * .066; g.append((bez((x, fy + .03, .54), (x + .02, fy - .06, .52), (x + .06, fy - .055, .49), (x + .09, fy - .02, .445 + .015 * math.sin(q * 2)), 7), [.03, .040, .042, .036, .027, .015, .002]))
            b.obj(n + 'hairm', hd); curves(n + 'hairs', locks(g, 130, 10, flat=.7, seed=2, stray=.07), .00075, hair('hair_' + n, o['hair']), hd, .25)
        if o.get('nightcap'):
            s.cap = empty(n + 'cap', hd, T((0, .02, .50))); cm = sweater_mat(n + '_cap', o['nightcap']); cw = sweater_mat(n + '_capw', (.72, .66, .55)); b = Build()
            b.add(torus(.305, .062, 60, 14, lambda a, c: 1 + .14 * math.cos(a * 34), 1.35), cw, S(1.04, .96, 1)); pts = bez((0, 0, .0), (.02, .02, .42), (.28, .05, .56), (.47, .03, .22), 16); rad = [.30, .30, .292, .28, .262, .24, .215, .19, .165, .142, .12, .10, .08, .062, .048, .035]
            g = tube(pts, rad, 36, up=(0, 1, 0)); b.add(g, cm); 
            c = np.array([.475, .03, .15]); b.add(blob(.11, .11, .11, 2, 8), mat('pomcore', (.45, .42, .36), .95), T(c)); wool(b.obj(n + 'capm', s.cap), 9000, .026); r2 = np.random.default_rng(3); d = r2.normal(0, 1, (2600, 3)); d /= np.linalg.norm(d, axis=1)[:, None]; e = r2.normal(0, .012, d.shape); ln = r2.uniform(.075, .108, 2600)[:, None]
            curves(n + 'pom', np.stack([c + d * ln * u + e * u ** 2 for u in (.3, .6, .85, 1)], 1), .0016, fibre('pomwool', (.72, .66, .55)), s.cap, .6)
        if o.get('crown'):
            s.crown = empty(n + 'crown', hd, T((0, .01, .565))); crown_mesh(n + 'crownm', s.crown)
        if o.get('beard'):
            s.beard = empty(n + 'beard', hd); beard_mesh(n + 'beardm', s.beard, o['beard'], fy, rng)
            g = []
            for q in range(30):
                a = math.radians(-25 + q / 29 * 230); ca, sa = math.cos(a), math.sin(a); r0 = Vector((ca * .29, .03 + sa * .26, .50)); g.append(([r0, r0 + Vector((ca * .045, sa * .045, -.09)), r0 + Vector((ca * .035, sa * .04, -.18)), r0 + Vector((ca * .02, sa * .03, -.27))], [.045, .045, .032, .006]))
            s.sidehair = curves(n + 'sideh', locks(g, 190, 9, flat=.7, seed=6), .0009, hair('beardhair', GINGER(o['beard'])), hd, .25)

    # ---- posing
    def pose(s, P, F, loc, yaw, t, wind=0):
        g = P.get; br = math.sin(t * 2.1) * .6; w = s.W; q = lambda k, d=0.: g(k, d)
        s.root.matrix_basis = T(loc) @ R('Z', yaw) @ R('Y', q('lean')) @ R('X', q('tilt')) @ S(s.scale)
        s.hip.matrix_basis = T((q('hipx'), 0, .80 + q('hip'))) @ R('X', q('hippitch'))
        s.torso.matrix_basis = T((0, 0, .06)) @ R('Z', q('tyaw')) @ R('Y', q('troll')) @ R('X', q('tpitch') + br * .5) @ S(1 + .006 * br)
        s.head.matrix_basis = T((0, -.01, .68)) @ R('Z', q('hyaw')) @ R('Y', q('hroll')) @ R('X', q('hpitch') - br * .5) @ S(1)
        for sd, k in (('L', 1), ('R', -1)):
            f, o, tw, el = P.get('arm' + sd, (0, 8, 0, 10)); s.arm[sd].matrix_basis = T((k * s.sh, 0, .47)) @ R('Y', -k * (o + br)) @ R('X', -f) @ R('Z', -k * tw); s.fore[sd].matrix_basis = T((0, 0, -.27)) @ R('X', -el)
            f, o, kn = P.get('leg' + sd, (0, 3, 0)); s.leg[sd].matrix_basis = T((k * s.hx, 0, -.05)) @ R('Y', -k * o) @ R('X', -f); s.shin[sd].matrix_basis = T((0, 0, -.35)) @ R('X', kn)
        if s.cape: s.cape.matrix_basis = T((0, .24 * w, .60)) @ R('X', 8 + 70 * wind + (2 + 9 * wind) * math.sin(t * (3 + 9 * wind)) - q('tpitch')) @ R('Y', 4 * wind * math.sin(t * 7))
        # face
        f = F.get; es = f('eye', 1.); gx, gz = f('gx', 0.), f('gz', 0.)
        for sd, k in (('L', 1), ('R', -1)):
            top = min(1, max(.03, f('lid', .2) if sd == 'L' else f('lidR', f('lid', .2)))); eh = s.eh
            s.eye[sd].matrix_basis = T((k * s.ex, s.fy + .006, s.ez)) @ S(es, 1, es); s.iris[sd].matrix_basis = T((gx * .03, 0, gz * .03 - .008)) @ S(f('iris', 1.), 1, f('iris', 1.))
            hide(s.iris[sd], top > .8); hide(s.cor[sd], top > .8); hide(s.ball[sd], top > .8 and s.dep < .05); hide(s.lid[sd], top > .8 and s.dep < .05); s.lid[sd].matrix_basis = T((0, 0, eh * .56)) @ S(1, .8, max(.001, eh * 1.12 * top)); zl = eh * (.56 - 1.12 * top); s.lash[sd].matrix_basis = T((0, s.dep * .5 * (1 - math.sqrt(max(0, 1 - min(1, abs(zl) / (eh * .56)) ** 2))) , zl))
            s.brow[sd].matrix_basis = T((k * s.ex * 1.03, s.fy - .022 - (s.dep * .35 if s.dep > .05 else 0), s.ez + .118 * (1 if s.dep < .05 else 1.18) + f('brow', 0.) * (.05 if s.dep < .05 else .026) + (f('browone', 0) * .04 if sd == 'L' else 0))) @ R('Y', -k * f('angry', 0.) * 24)
        mo = f('mouth', 0.); ww = f('mwide', 1.); s.mopen.matrix_basis = S(ww * (.6 + .4 * min(1, mo * 2)), 1, max(.001, mo)); hide(s.mopen, mo < .06)
        kind = 'smile' if f('smile', 0) > .3 else 'frown' if f('smile', 0) < -.3 else 'flat'
        for nm, ob in s.mline.items(): hide(ob, mo >= .06 or nm != kind)

def hide(o, h):
    for c in [o, *o.children_recursive]:
        if c.hide_render != h: c.hide_render = h

def crown_mesh(name, parent=None):
    gold = mat('gold', (.62, .36, .08), rough=.3, metal=1, tex='noise', scale=2, bump=.2, dark=.6); b = Build(); b.add(torus(.285, .03, 44, 10, sz=2.3), gold, S(1, .93, 1)); b.add(torus(.295, .016, 44, 8), gold, T((0, 0, .07)), S(1, .93, 1))
    for k in range(9):
        a = 2 * math.pi * k / 9 - math.pi / 2; h = .34 if k == 0 else .2 + .07 * (k % 2); c, s_ = math.cos(a), math.sin(a); b.add(tube([(c * .285, s_ * .265, .03), (c * .31, s_ * .29, .03 + h * .5), (c * .345, s_ * .325, .03 + h)], [.05, .032, .006], 8), gold); b.add(blob(.05, .05, .05, 2, 6), gold, T((c * .35, s_ * .33, .05 + h)))
        b.add(blob(.055, .03, .055, 2, 6), mat('rubygem', (.16, .003, .008), .06, coat=1, wear=.1) if k % 2 == 0 else mat('sapph', (.015, .05, .30), .06, coat=1, wear=.1), T((c * .315, s_ * .295, .0)), R('Z', math.degrees(a) + 90))
    return b.obj(name, parent)

def beard_mesh(name, parent, col, fy=-.28, rng=None):
    """Huge braided-looking beard + twirled moustache, modelled in head space (so it can be worn, fly off, or be a pillow)."""
    rng = rng or random.Random(4); core = mat('beardcore', tuple(c * .30 for c in col), .95); g = []; st = []; b = Build()
    for ly in range(4):
        for q in range(25):
            u = q / 24 * 2 - 1; a = u * 1.45; x0 = math.sin(a) * .30; y0 = fy * math.cos(a) * 1.0 + (.0 if abs(u) < .8 else .02); z0 = .10 + .17 * abs(u) ** 2.2 - ly * .035; ln = (.74 - .46 * abs(u) ** 1.4) * rng.uniform(.88, 1.1) * (1 - ly * .10)
            if ly == 0 and abs(u) < .33: z0 = -.0
            dp = rng.uniform(-.03, .03); p0 = Vector((x0, y0 + .03, z0)); fw = Vector((math.sin(a) * .5, -math.cos(a), 0)); sw = rng.uniform(-.04, .04)
            p3 = Vector((x0 * .55 + sw, y0 - .13 - .02 * (3 - ly) + dp, z0 - ln)); g.append((bez(p0, p0 + fw * .11 + Vector((0, 0, -.06)), Vector((x0 * 1.0 + sw, y0 - .17 + dp, z0 - ln * .55)), p3, 13), [.025, .036, .042, .046, .047, .046, .043, .039, .033, .026, .018, .010, .002]))
    for k in (1, -1):
        for q in range(6):
            o = (q - 2.5) * .016; st.append((bez((k * .012, fy - .075 - abs(o) * .5, .135 + o), (k * .15, fy - .15, .13 + o), (k * .30, fy - .07, .02 + o * 1.3), (k * .40, fy - .05, .19 + o * .5), 12), [.016, .024, .029, .031, .031, .029, .026, .022, .017, .012, .007, .002]))
    for p, r in g: b.add(tube(p, [x * .62 for x in r], 7, up=(0, 1, 0)), core)
    for p, r in st: b.add(tube(p, [x * .6 for x in r], 7, up=(0, 1, 0)), core)
    hm = hair('beardhair', GINGER(col)); curves(name + 'h', locks(g, 180, 16, wave=.75, seed=1, stray=.16, grow=1.2), .0009, hm, parent, .25); curves(name + 's', locks(st, 280, 14, wave=.5, seed=2, stray=.13, grow=1.2), .0009, hm, parent, .25)
    return b.obj(name, parent)
