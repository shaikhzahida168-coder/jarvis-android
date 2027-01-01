"""Character factory. One jointed rig, many looks (see CAST options). Characters face -Y, feet at z=0."""
import math, random
from mathutils import Matrix, Vector
from .mesh import *
from .mats import mat, glow

def sweater_mat(n, c): return mat('knit_' + n, c, rough=.95, tex='knit', scale=2.6, bump=.9, dark=.38, sheen=.3)

class Character:
    """joints: root torso head + arm/fore/leg/shin per side. Pose = dict, see anim.POSES."""
    def __init__(s, name, o):
        s.name, s.o = name, o; s.scale = o.get('scale', 1); W = s.W = o.get('bulk', 1.0)
        rng = random.Random(name); col = o.get('color', (.6, .05, .03)); skin = o.get('skin', (.55, .31, .19))
        s.skin = mat('skin_' + name, skin, rough=.5, sss=.12, noisy=0)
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
            fur = mat('fur_' + name, o.get('fur', (.035, .03, .035)), rough=.9, sheen=.4)
            for k in range(230):
                a = rng.uniform(0, 2 * math.pi); q = rng.uniform(.6, 1.08); d = Vector((math.cos(a), math.sin(a) * .72, rng.uniform(-.55, .15))); p0 = Vector((math.cos(a) * .37 * W * q, math.sin(a) * .25 * W * q, .62 - .10 * q + rng.uniform(-.02, .03)))
                b.add(tube([p0, p0 + d * .07, p0 + d * .15 + Vector((0, 0, -.04))], [.03, .022, .002], 5), fur)
            b.add(blob(.15, .05, .15, 2, 8), trim, T((0, -.245 * W, .36))); b.add(blob(.075, .05, .075, 2, 8), mat('rubygem', (.55, .01, .015), .08, coat=1, emit=.12), T((0, -.27 * W, .36)))
        else:
            b.add(torus(.30 * W, .055, 44, 10, lambda a, c: 1 + .16 * math.cos(a * 30)), trim, T((0, 0, .02)), S(1.03, .70, 1.2))
            if o.get('scarf'):
                sc = sweater_mat(name + '_scarf', o['scarf'])
                for z, r, q in ((.60, .235, .085), (.69, .215, .08)):
                    b.add(torus(r, q, 60, 14, lambda a, c: 1 + .13 * math.cos(a * 16 + c * 1.0)), sc, T((0, -.01, z)), R('X', 5), S(1.1, .95, 1))
                b.add(blob(.17, .07, .36, 5, 8, lambda x, y, z: (x * (1 + .08 * math.cos(z * 60)), y, z)), sc, T((.13, -.235 * W, .43)), R('Y', -8), R('X', -4))
            if o.get('patch'): b.add(blob(.13, .02, .13, 8, 5), mat('patch', o['patch'], tex='knit', scale=5, bump=.6), T((-.15, -.236 * W, .15)), R('Y', 8))
        b.add(blob(.26, .24, .2, 3, 8), s.skin, T((0, 0, .65))); b.obj(name + '_body', s.torso)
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
            b.obj(name + '_ua' + side, a); b = Build()
            b.add(blob(.245, .255, .36, 3, 10, lambda x, y, z: (x * (1 - .25 * z), y * (1 - .25 * z), z)), sleeve, T((0, 0, -.10)))
            b.add(torus(.088, .034, 30, 8, lambda a, c: 1 + .2 * math.cos(a * 18), sz=1.5), trim, T((0, 0, -.27)))
            hm = boot if armor else s.skin; b.add(blob(.15, .10, .16, 3.2, 8), hm, T((0, 0, -.37)))
            for q in range(4): b.add(tube([(-k * .0 + (q - 1.5) * .036, .0, -.42), ((q - 1.5) * .037, -.015, -.475), ((q - 1.5) * .035, -.055, -.49), ((q - 1.5) * .034, -.08, -.46)], [.024, .023, .021, .014], 8), hm)
            b.add(tube([(-k * .06, -.02, -.34), (-k * .1, -.05, -.38), (-k * .085, -.085, -.42)], [.027, .025, .016], 8), hm); b.obj(name + '_fa' + side, f)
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
            s.cape = empty(name + '_cape', s.torso, T((0, .24 * W, .60))); cm = mat('cape_' + name, o['cape'], rough=.85, tex='knit', scale=7, bump=.15, dark=.7, sheen=.4); vs, fs = [], []; nx, nz = 24, 16
            for j in range(nz + 1):
                for i in range(nx + 1):
                    u = i / nx * 2 - 1; v = j / nz; vs.append((u * (.40 + .24 * v) * W, .05 * math.sin(u * 9 + v) * v ** .5 + .16 * v - .10 * u * u, -1.22 * v))
            fs = [[j * (nx + 1) + i, j * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i] for j in range(nz) for i in range(nx)]
            one(name + '_capem', (np.array(vs), fs), cm, parent=s.cape)
        else: s.cape = None

    def _head(s, o, rng, trim, armor):
        n = s.name; hd = s.head; big = o.get('face') == 'big'; HW, HD, HH = (.60, .54, .56) if not big else (.62, .56, .66); fy = -HD / 2; s.fy = fy
        b = Build(); b.add(blob(HW, HD, HH, 3.6, 16, (lambda x, y, z: (x * (1 - .22 * z + (.10 if z < -.1 else 0) * (-z - .1) * 6), y, z)) if big else None), s.skin, T((0, 0, .28)))
        for k in (1, -1): b.add(blob(.07, .12, .15, 2.4, 7), s.skin, T((k * HW * .5, .01, .27)))
        if big:
            b.add(blob(.15, .17, .15, 2.1, 10), mat('nose_' + n, tuple(c * q for c, q in zip(o.get('skin'), (1.15, .8, .75))), .45, sss=.15), T((0, fy - .05, .225)))
        b.obj(n + '_headm', hd)
        white = mat('eyewhite', (.85, .85, .82), .25, coat=.5); black = mat('pupil', (.008, .008, .01), .15, coat=1); iris = mat('iris_' + n, o.get('eyes', (.05, .30, .22)), .25, coat=1)
        hi = glow('spark', (1, 1, 1), 1.6); dark = mat('lash', (.012, .008, .008), .6); brow = mat('brow_' + n, o.get('brow', (.05, .02, .01)), .6)
        s.ex = .135 if not big else .125; s.ez = .27 if not big else .36; s.ew, s.eh = (.15, .15) if not big else (.17, .185); dep = .035 if not big else .10; s.dep = dep
        s.eye, s.iris, s.lid, s.lash, s.brow = {}, {}, {}, {}, {}
        for side, k in (('L', 1), ('R', -1)):
            e = s.eye[side] = empty(n + 'eye' + side, hd, T((k * s.ex, fy + .006, s.ez)))
            one(n + 'ew' + side, blob(s.ew, dep, s.eh, 2.2, 10), white, parent=e)
            i = s.iris[side] = empty(n + 'ir' + side, e); q = .102 if not big else .078; b = Build()
            b.add(blob(q * 1.12, .012, q * 1.12, 2, 10), dark, T((0, -dep * .5 + .002, 0))); b.add(blob(q, .016, q, 2, 10), iris, T((0, -dep * .5, 0))); b.add(blob(q * .52, .02, q * .52, 2, 8), black, T((0, -dep * .5 - .002, 0))); b.add(blob(q * .25, .01, q * .25, 2, 6), hi, T((.018, -dep * .5 - .012, .022))); b.obj(n + 'irm' + side, i)
            s.lid[side] = empty(n + 'lid' + side, e, T((0, 0, s.eh / 2))); lw = s.ew * 1.08
            one(n + 'lidm' + side, blob(lw, dep + .03, 1, 2.5, 12), s.skin, T((0, -.0, -.5)), parent=s.lid[side])
            s.lash[side] = empty(n + 'lash' + side, e); one(n + 'lam' + side, tube([(-lw * .53, 0, -.008), (-lw * .25, -.012, .003), (lw * .25, -.012, .003), (lw * .53, 0, -.008)], [.005, .0105, .0105, .005], 8), dark, T((0, -dep * .5 - .014, 0)), parent=s.lash[side])
            s.brow[side] = empty(n + 'br' + side, hd); b = Build()
            if big:
                for q in range(16):
                    x = (q / 15 - .5) * .2; b.add(tube([(x, 0, -.02), (x + k * .03, -.025, .02), (x + k * .075, -.01, .04 + rng.uniform(-.01, .01))], [.022, .019, .002], 6), brow)
            else: b.add(tube([(-k * .085, 0, -.006), (-k * .03, -.006, .006), (k * .04, -.004, .006), (k * .09, .006, -.012)], [.010, .017, .015, .004], 10, .7), brow)
            b.obj(n + 'brm' + side, s.brow[side])
        # mouth
        s.mz = .115 if not big else .085; s.mouth = empty(n + 'mouth', hd, T((0, fy + .004, s.mz))); s.mopen = empty(n + 'mop', s.mouth); b = Build(); mw = .15 if not big else .2
        b.add(blob(mw, .03, .13, 2.3, 10), mat('mouthin', (.05, .004, .004), .6)); b.add(blob(mw * .78, .03, .03, 5, 6), white, T((0, -.006, .044))); b.add(blob(mw * .6, .03, .05, 2, 7), mat('tongue', (.5, .08, .07), .4), T((0, -.005, -.04)))
        if big: b.add(torus(.5, .09, 32, 8), mat('lip_' + n, tuple(c * q for c, q in zip(o.get('skin'), (1, .62, .6))), .4), S(mw * 1.0, .04, .135), R('X', 90))
        b.obj(n + 'mopm', s.mopen); s.mline = {}
        for nm, c in (('flat', 0), ('smile', -.022), ('frown', .022)):
            s.mline[nm] = one(n + 'ml' + nm, tube([(-mw * .5, .004, -c), (-mw * .2, -.006, c * .5), (mw * .2, -.006, c * .5), (mw * .5, .004, -c)], [.004, .009, .009, .004], 8), dark, parent=s.mouth)
        s.beard = s.crown = None; s.cap = None
        if o.get('hair'):   # clay-like tufts all around, under the cap
            hm = mat('hair_' + n, o['hair'], .42, sheen=.2, coat=.15); b = Build()
            b.add(blob(HW * 1.05, HD * 1.05, HH * .62, 3.2, 12), hm, T((0, .03, .43)))
            for ly in range(3):
                for q in range(30):
                    a = math.radians(-62 + q / 29 * 304); ca, sa = math.cos(a), math.sin(a); front = sa < -.45; ln = (.10 if front else .34) * rng.uniform(.8, 1.15)
                    r0 = Vector((ca * HW * .5, .03 + sa * HD * .5, .50 - ly * .03)); out = Vector((ca, sa, 0)); sw = Vector((-sa, ca, 0)) * rng.uniform(-.05, .09)
                    b.add(tube(bez(r0, r0 + out * .07 + Vector((0, 0, -ln * .3)), r0 + out * .075 + sw + Vector((0, 0, -ln * .7)), r0 + out * (.035 + .02 * ly) + sw * 1.7 + Vector((0, 0, -ln)), 7), [.03, .05, .056, .05, .038, .02, .002], 7, .6), hm)
            for q in range(7):  # fringe swept to the side
                x = -.2 + q * .066; b.add(tube(bez((x, fy + .03, .54), (x + .02, fy - .06, .52), (x + .06, fy - .055, .49), (x + .09, fy - .02, .445 + .015 * math.sin(q * 2)), 7), [.03, .045, .048, .042, .032, .018, .002], 7, .6), hm)
            b.obj(n + 'hairm', hd)
        if o.get('nightcap'):
            s.cap = empty(n + 'cap', hd, T((0, .02, .50))); cm = sweater_mat(n + '_cap', o['nightcap']); cw = sweater_mat(n + '_capw', (.72, .66, .55)); b = Build()
            b.add(torus(.305, .062, 60, 14, lambda a, c: 1 + .14 * math.cos(a * 34), 1.35), cw, S(1.04, .96, 1)); pts = bez((0, 0, .0), (.02, .02, .42), (.28, .05, .56), (.47, .03, .22), 16); rad = [.30, .30, .292, .28, .262, .24, .215, .19, .165, .142, .12, .10, .08, .062, .048, .035]
            g = tube(pts, rad, 36, up=(0, 1, 0)); b.add(g, cm); pm = mat('pom', (.85, .8, .7), .95, sheen=.5)
            for q in range(150):
                d = Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(0, 1))).normalized(); c = Vector((.475, .03, .15)); b.add(tube([c, c + d * .07, c + d * rng.uniform(.085, .105)], [.02, .017, .004], 5), pm)
            b.obj(n + 'capm', s.cap)
        if o.get('crown'):
            s.crown = empty(n + 'crown', hd, T((0, .01, .565))); crown_mesh(n + 'crownm', s.crown)
        if o.get('beard'):
            s.beard = empty(n + 'beard', hd); beard_mesh(n + 'beardm', s.beard, o['beard'], fy, rng)
            hm = mat('beard', o['beard'], .5); b = Build()
            for q in range(26):
                a = math.radians(-25 + q / 25 * 230); ca, sa = math.cos(a), math.sin(a); r0 = Vector((ca * .29, .03 + sa * .26, .50)); b.add(tube([r0, r0 + Vector((ca * .05, sa * .05, -.1)), r0 + Vector((ca * .02, sa * .03, -.26))], [.05, .05, .01], 7, .6), hm)
            s.sidehair = b.obj(n + 'sideh', hd)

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
            hide(s.iris[sd], top > .8); s.lid[sd].matrix_basis = T((0, 0, eh * .56)) @ S(1, .6 if top > .8 else 1, max(.001, eh * 1.12 * top)); zl = eh * (.56 - 1.12 * top); s.lash[sd].matrix_basis = T((0, s.dep * .5 * (1 - math.sqrt(max(0, 1 - min(1, abs(zl) / (eh * .56)) ** 2))) , zl))
            s.brow[sd].matrix_basis = T((k * s.ex * 1.03, s.fy - .022 - (s.dep * .35 if s.dep > .05 else 0), s.ez + .118 * (1 if s.dep < .05 else 1.18) + f('brow', 0.) * .05 + (f('browone', 0) * .04 if sd == 'L' else 0))) @ R('Y', -k * f('angry', 0.) * 24)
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
        b.add(blob(.055, .03, .055, 2, 6), mat('rubygem', (.55, .01, .015), .08, coat=1, emit=.12) if k % 2 == 0 else mat('sapph', (.02, .08, .5), .1, coat=1), T((c * .315, s_ * .295, .0)), R('Z', math.degrees(a) + 90))
    return b.obj(name, parent)

def beard_mesh(name, parent, col, fy=-.28, rng=None):
    """Huge braided-looking beard + twirled moustache, modelled in head space (so it can be worn, fly off, or be a pillow)."""
    rng = rng or random.Random(4); m = mat('beard', col, .5, sheen=.3, coat=.1); m2 = mat('beard2', tuple(c * .6 for c in col), .5); b = Build()
    for ly in range(4):
        for q in range(25):
            u = q / 24 * 2 - 1; a = u * 1.45; x0 = math.sin(a) * .30; y0 = fy * math.cos(a) * 1.0 + (.0 if abs(u) < .8 else .02); z0 = .10 + .17 * abs(u) ** 2.2 - ly * .035; ln = (.74 - .46 * abs(u) ** 1.4) * rng.uniform(.88, 1.1) * (1 - ly * .10)
            if ly == 0 and abs(u) < .33: z0 = -.0
            dp = rng.uniform(-.03, .03); p0 = Vector((x0, y0 + .03, z0)); fw = Vector((math.sin(a) * .5, -math.cos(a), 0)); sw = rng.uniform(-.04, .04)
            p3 = Vector((x0 * .55 + sw, y0 - .13 - .02 * (3 - ly) + dp, z0 - ln)); b.add(tube(bez(p0, p0 + fw * .11 + Vector((0, 0, -.06)), Vector((x0 * 1.0 + sw, y0 - .17 + dp, z0 - ln * .55)), p3, 13), [.025, .036, .044, .05, .053, .054, .053, .049, .043, .035, .025, .014, .002], 10, 1, up=(0, 1, 0)), m if (q + ly) % 3 else m2)
    for k in (1, -1):
        for q in range(6):
            o = (q - 2.5) * .016; b.add(tube(bez((k * .012, fy - .075 - abs(o) * .5, .135 + o), (k * .15, fy - .15, .13 + o), (k * .30, fy - .07, .02 + o * 1.3), (k * .40, fy - .05, .19 + o * .5), 12), [.02, .032, .04, .044, .044, .042, .038, .032, .026,   .019, .011, .002], 11, up=(0, 1, 0)), m if q % 2 else m2)
    return b.obj(name, parent)
