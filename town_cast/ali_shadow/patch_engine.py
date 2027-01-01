"""Adds what "Ali's Shadow" needs to a fresh clone of town-story-engine. Safe to run twice.
    python patch_engine.py <engine root>
New: actor scale, launching people into the sky ("yeet"), sun dimming, timed stills, props, shadow characters."""
import json, os, shutil, sys
from PIL import Image, ImageDraw
R = sys.argv[1]; P = lambda *a: os.path.join(R, *a)


def sub(path, *pairs):
    s = open(P(path), encoding="utf8").read()
    for mark, old, new in pairs:
        if mark in s: continue
        assert s.count(old) == 1, (path, s.count(old), old[:60])
        s = s.replace(old, new)
    open(P(path), "w", encoding="utf8").write(s)


sub("bounce/core/anim.py", ("extra_data", 'extra = {"look": self.look} if self.look else {}',
    'extra = {"look": self.look} if self.look else {}\n        extra.update(getattr(self, "extra_data", {}))'))
sub("bounce/tools/plan_story.py",
    ("def yeet", "def add_followers(", '''def yeet(S, a, t, dx, dy, h, dur=1.0, spin=2.0):
    """Launch somebody into the sky, tumbling; gone after dur."""
    a.face(max(0.0, t - 0.05), "scream")

    @a.layer
    def fn(actor, tt):
        if tt < t:
            return {}
        u = min(1.3, (tt - t) / dur)
        w = math.sin(tt * 40)
        return {"root.x": dx * u, "root.y": dy * u, "root.z": h * (1 - (1 - min(1, u)) ** 2), "torso.pitch": 360 * spin * u,
                "torso.roll": 60 * u, "larm.raise": 80 + 20 * w, "rarm.raise": 80 - 20 * w, "lleg.swing": 40 * w, "rleg.swing": -40 * w}
    a.visible = list(getattr(a, "visible", None) or [(0.0, True)]) + [(t + dur, False)]


def add_followers('''),
    ("S.extra_data", '    cast = plan.p["cast"]\n    who = set(b.get("place"', '''    S.extra_data = {"scales": b.get("scale", {}), "dim": [[_at(b, k[0], T0), k[1]] for k in b.get("dim", [])]}
    cast = plan.p["cast"]\n    who = set(b.get("place"'''),
    ('fd.get("faces")', 'a.face(0.0, rng.choice(("happy", "neutral", "joy", "smug")))',
     '''a.face(0.0, rng.choice(fd.get("faces") or ("happy", "neutral", "joy", "smug")))
            _n0 = 0
            for yk in fd.get("yeet", []):
                if _n0 <= i < _n0 + yk["n"]:
                    ty = at(yk["at"]) + (i - _n0) * yk.get("step", 0.025)
                    yeet(S, a, ty, rng.uniform(-16, 16), rng.uniform(-14, -2), rng.uniform(22, 36), rng.uniform(0.8, 1.1), rng.choice((-2, 2)))
                _n0 += yk["n"]'''),
    ('verb == "yeet"', '        elif verb == "hide":', '''        elif verb == "yeet":
            yeet(S, a, t, d.get("dx", 8), d.get("dy", -6), d.get("h", 28), d.get("dur", 1.0), d.get("spin", 2))
            S.effect(t, "sfx", name="whoosh", gain=0.9)
            S.effect(t, "sfx", name="punch", gain=1.0)
            S.effect(t, "impact", pos=(a.value("root.x", t), a.value("root.y", t), 3.0))
        elif verb == "whirl":                       # spins like a top
            t_e = at(d["until"]) if "until" in d else dur

            @a.layer
            def _wh(actor, tt, t=t, t_e=t_e, r=d.get("rate", 900)):
                return {"root.yaw": r * (tt - t)} if t <= tt <= t_e else ({"root.yaw": 360 * round(r * (t_e - t) / 360)} if tt > t_e else {})
        elif verb == "hide":'''))
sub("bounce/tools/plan_story.py", ('d.get("pre")', '        a = actors[d["who"]]\n        busy.add(d["who"])\n',
    '        a = actors[d["who"]]\n        busy.add(d["who"])\n        if d.get("pre"):                            # already settled when the shot opens\n            t = -1.6 if verb in ("sit", "lie", "sleep") else -0.5\n'))
sub("bounce/render/blender_render.py",
    ("NO_HOLES", "    import random as _r\n    rng = _r.Random(hash(aname)", "    if os.environ.get('NO_HOLES'):\n        return\n    import random as _r\n    rng = _r.Random(hash(aname)"),
    ('data.get("scales")', '    rigs[name] = rig\n', '    rigs[name] = rig\n    rig["root"].scale = ((data.get("scales") or {}).get(name, 1.0),) * 3\n'),
    ("STILLS", 'bpy.ops.render.render(animation=True)', '''if data.get("dim"):
    _suns = [o.data for o in bpy.data.objects if o.type == "LIGHT" and o.data.type == "SUN"]
    _bgs = [n for n in scene.world.node_tree.nodes if n.type == "BACKGROUND"] if scene.world and scene.world.node_tree else []
    _base = [(l, l.energy) for l in _suns]
    _bb = [(n, n.inputs["Strength"].default_value) for n in _bgs]

    def _dim(scn, *_):
        t = (scn.frame_current - 1) / data["fps"]
        f = 1.0
        for (t0, v) in data["dim"]:
            f0 = f
            if t >= t0:
                f = f0 + (v - f0) * min(1.0, (t - t0) / 0.35)
        for l, e in _base:
            l.energy = e * f
        for n, e in _bb:
            n.inputs["Strength"].default_value = e * (0.45 + 0.55 * f)
    bpy.app.handlers.frame_change_pre.append(_dim)
if os.environ.get("STILLS"):
    for _f in os.environ["STILLS"].split(","):
        _f = max(1, min(len(frames), int(_f)))
        scene.frame_set(_f)
        scene.render.filepath = os.path.join(outdir, "%04d.png" % _f)
        bpy.ops.render.render(write_still=True)
    print("RENDERED stills")
    sys.exit(0)
bpy.ops.render.render(animation=True)'''))
sub("bounce/tools/post.py", ("cap=52.0", 'cap=34.0 / 540, base=0.61, pitch=56 / 960, stroke=5.0 / 540', 'cap=46.0 / 540, base=0.765, pitch=78 / 960, stroke=6.5 / 540  # cap=52.0 was used for Sneeze\n                     '))
sub("bounce/tools/story_render.py", ("ALI: full length", '"-b:a", "192k", "-shortest", out]', '"-b:a", "192k", out]  # ALI: full length\n               '))

PROPS = '''
# ---- Ali's Shadow
def sandwich(k):
    for z, c, s in ((0.1, "#e0a458", 1.0), (0.24, "#58b94a", 1.12), (0.33, "#ef4444", 1.0), (0.42, "#facc15", 1.14), (0.56, "#e0a458", 1.0)):
        k.box((1.3 * s, 1.1 * s, 0.17 if c == "#e0a458" else 0.1), (0, 0, z), c, rough=0.8)


def birdseed(k):
    k.box((1.1, 0.7, 1.3), (0, 0, 0.65), "#d9a441", rough=0.9, bevel=0.12)
    k.box((0.8, 0.04, 0.6), (0, 0.36, 0.65), "#fff7e0", rough=0.8, bevel=0.02)
    k.sphere(0.18, (0, 0.39, 0.66), "#3b82f6", scale=(1.3, 0.3, 1))
    k.box((1.15, 0.5, 0.2), (0, 0, 1.38), "#b7791f", rough=0.9)


def shoes(k):
    for x in (-0.42, 0.42):
        k.box((0.6, 1.3, 0.2), (x, 0, 0.1), "#ffffff", bevel=0.08)
        k.box((0.56, 0.75, 0.55), (x, -0.25, 0.42), "#ef4444", bevel=0.12)
        k.box((0.54, 0.55, 0.3), (x, 0.32, 0.32), "#ef4444", bevel=0.12)


def bruno_cap(k):
    k.sphere(0.85, (0, 0, 0.1), "#d41f26", scale=(1, 1.05, 0.85), rough=0.7)
    k.box((1.3, 1.0, 0.12), (0, 1.0, 0.15), "#a3131a", rough=0.7)


def ali_bench(k):
    for y in (-1.15, -0.4, 0.35, 1.1):
        k.box((7.2, 0.66, 0.2), (0, y, 1.35), "#b5713a", rough=0.7, bevel=0.06)
    for z in (2.1, 2.9):
        k.box((7.2, 0.2, 0.6), (0, -1.65, z), "#b5713a", rough=0.7, bevel=0.06)
    for x in (-3.0, 3.0):
        k.box((0.3, 2.8, 0.25), (x, -0.1, 1.12), "#2b3040")
        k.box((0.3, 0.3, 1.1), (x, 1.0, 0.55), "#2b3040")
        k.box((0.3, 0.3, 3.2), (x, -1.45, 1.6), "#2b3040")


def zzz(k):
    for x, z, q in ((-1.1, 0.0, .55), (0.0, .7, .8), (1.3, 1.6, 1.1)):
        for dz, a, w in ((0, 0, 1), (.5, -45, 1.15), (1.0, 0, 1)):
            k.box((w * q, .16, .2 * q), (-x, 0, z + dz * q), "#ffd23f", rot=(0, a, 0), emit=1.2, bevel=.03)


def shadow_pool(k):
    k.cyl(1.0, 0.03, (0, 0, 0.11), "#020204", rough=1.0, bevel=0.0, sides=40)


def hoodie_blanket(k):
    """Ali's hoodie spread over somebody lying on the grass (head toward -y)."""
    c = "#4b4f63"
    k.box((3.0, 3.1, 0.22), (0, 0.1, 1.12), c, rough=0.95, bevel=0.1)
    for x in (-1, 1):
        k.box((0.2, 3.0, 1.0), (x * 1.5, 0.1, 0.62), c, rough=0.95, bevel=0.08)
        k.box((1.9, 0.85, 0.2), (x * 2.3, -0.9, 0.5), c, rot=(0, x * 32, x * 14), rough=0.95, bevel=0.08)
        k.box((0.12, 1.5, 0.05), (x * 0.42, 0.25, 1.26), "#ffbe28", rot=(0, 0, x * 22), rough=0.5, bevel=0.01)
    k.box((0.75, 0.12, 0.05), (0, 0.45, 1.26), "#ffbe28", rough=0.5, bevel=0.01)
    k.box((1.7, 0.6, 0.3), (0, -1.55, 1.16), "#5d6279", rough=0.95, bevel=0.12)


def streetlight(k):
    k.cyl(0.55, 0.5, (0, 0, 0.25), "#2b3040")
    k.cyl(0.2, 10.5, (0, 0, 5.4), "#2b3040")
    k.box((0.25, 2.4, 0.25), (0, 1.1, 10.6), "#2b3040")
    k.box((1.0, 1.7, 0.35), (0, 2.3, 10.5), "#3a4156")


def street_glow(k):
    k.box((0.8, 1.4, 0.2), (0, 2.3, 10.28), "#fff1b0", emit=9.0)
    L = bpy.data.lights.new("street", "SPOT"); L.energy = 9000; L.color = (1, .82, .45); L.spot_size = 1.25; L.spot_blend = .5
    o = bpy.data.objects.new("street", L); bpy.context.scene.collection.objects.link(o)
    o.parent = k.root; o.location = (0, 2.3, 10.1)


BUILDERS = {name: fn'''
sub("bounce/render/proplib.py", ("def sandwich", "\nBUILDERS = {name: fn", PROPS),
    ("bruno_cap shoes", "pizza_box_open finish_ribbon\")", "pizza_box_open finish_ribbon ali_bench zzz sandwich birdseed bruno_cap shoes shadow_pool hoodie_blanket streetlight street_glow\")"))
sub("bounce/core/propinfo.py", ('"sandwich"', '    # table / floor props\n', '''    "sandwich": dict(size=(1.3, 1.1, 0.65), hand=True),
    "birdseed": dict(size=(1.1, 0.7, 1.4), hand=True),
    "shoes": dict(size=(1.5, 1.3, 0.7), hand=True),
    "bruno_cap": dict(size=(1.7, 2.3, 0.9), hand=True),
    "zzz": dict(size=(3.4, .3, 2.8)),
    "ali_bench": dict(size=(7.2, 3.4, 3.2)),
    "shadow_pool": dict(size=(2.0, 2.0, 0.1)),
    "hoodie_blanket": dict(size=(5.0, 3.6, 1.3)),
    "streetlight": dict(size=(1.0, 3.6, 10.8)),
    "street_glow": dict(size=(1.0, 3.6, 10.8)),
    # table / floor props
'''))

# clear the park around Ali's own bench, and let the shadows' eyes glow
sub("bounce/render/sets_school.py", ("(-22.0, 34.0)", "    for x in (-22.0, -6.0, 10.0, 34.0):\n        place(\"park_bench\"", "    for x in (-22.0, 34.0):\n        place(\"park_bench\""),
    ("in ((40.0, 14.0),)", "in ((-16.0, 16.0), (14.0, 18.0), (40.0, 14.0))", "in ((40.0, 14.0),)"),
    ("(-40.0, 52.0)", "for x in (-40.0, -8.0, 22.0, 52.0):\n        place(\"lamp\"", "for x in (-40.0, 52.0):\n        place(\"lamp\""))
sub("blender/rbx_import.py", ("glowing eyes", '    mix = nt.nodes.new("ShaderNodeMix")\n', '''    if sum(color) < 0.05:                      # glowing eyes of a shadow
        nt.links.new(tex.outputs["Color"], bsdf.inputs["Emission Color"])
        mul = nt.nodes.new("ShaderNodeMath")
        mul.operation, mul.inputs[1].default_value = "MULTIPLY", 2.5
        nt.links.new(tex.outputs["Alpha"], mul.inputs[0])
        nt.links.new(mul.outputs[0], bsdf.inputs["Emission Strength"])
    mix = nt.nodes.new("ShaderNodeMix")
'''))

AV = P("assets/avatars_classic")
def clone(src, dst, black=False, drop=None):
    d = os.path.join(AV, dst); shutil.copytree(os.path.join(AV, src), d, dirs_exist_ok=True)
    j = json.load(open(os.path.join(d, "avatar.json"))); j["name"] = dst
    if drop: j["accessories"] = [a for a in j["accessories"] if drop not in a["name"]]
    if black:
        j["parts"]["Head"]["color"] = [.008, .008, .014]
        for f in os.listdir(d):
            if f.endswith(".png") and f != "face.png":
                im = Image.open(os.path.join(d, f)).convert("RGBA"); k = Image.new("RGBA", im.size, (5, 5, 9, 255)); k.putalpha(im.getchannel("A")); k.save(os.path.join(d, f))
    json.dump(j, open(os.path.join(d, "avatar.json"), "w")); return d
clone("grandma", "gran_shadow", True); clone("pizza_guy", "bruno_shadow", True, "Red Cap"); clone("pizza_guy", "bruno_nohat", drop="Red Cap")
# Ali without the hoodie: same body, white shirt
import numpy as np
d = clone("ali", "ali_tee"); p = os.path.join(d, "body.png"); x = np.asarray(Image.open(p).convert("RGBA")).astype(float)
src = np.asarray(Image.open(os.path.join(AV, "jax", "body.png")).convert("RGBA")).astype(float)
m = np.clip((src[..., 2] - src[..., 0] + 35) / 45, 0, 1)[..., None]; lum = (src[..., 2] / 255)[..., None]
x[..., :3] = x[..., :3] * (1 - m) + np.array([250, 248, 242]) * (0.45 + 0.55 * lum) * m
Image.fromarray(x.clip(0, 255).astype("uint8"), "RGBA").save(p)
# faces: one eye open, and the glowing sleepy shadow
F = P("assets/generated/faces"); S = 1024; out = Image.open(os.path.join(F, "neutral.png")).size; ink = (12, 12, 16, 255)
def face(name, kind):
    im = Image.new("RGBA", (S, S)); q = ImageDraw.Draw(im); col = ink if kind == "one" else (255, 205, 60, 255)
    for s in (-1, 1):
        cx, cy = 512 + s * 96, 400
        if kind == "one" and s == 1:
            q.ellipse((cx - 48, cy - 66, cx + 48, cy + 66), fill=ink); q.ellipse((cx - 2, cy - 40, cx + 24, cy - 8), fill=(255, 255, 255, 255))
            q.polygon([(cx - 60, cy - 105), (cx + 66, cy - 140), (cx + 66, cy - 114), (cx - 60, cy - 78)], fill=ink)
        else:
            q.arc((cx - 58, cy - 50, cx + 58, cy + 40), 15, 165, fill=col, width=20)
    if kind == "one": q.polygon([(430, 655), (575, 655), (622, 626), (630, 640), (582, 677), (430, 677)], fill=ink)
    else: q.ellipse((484, 590, 540, 650), fill=col)
    im.resize(out, Image.LANCZOS).save(os.path.join(F, name + ".png"))
for f in ("angry", "furious", "evil"):                       # the engine's angry brows slant like worried ones: turn them over
    im = Image.open(os.path.join(F, f + ".png")).convert("RGBA"); k = im.width / 200
    for x0, x1 in ((42, 96), (104, 158)):
        b = tuple(int(v * k) for v in (x0, 40, x1, 64)); im.paste(im.crop(b).transpose(Image.FLIP_LEFT_RIGHT), b[:2])
    im.save(os.path.join(F, f + "2.png"))
face("one_eye", "one"); face("glow_sleep", "sleep")
sub("bounce/tools/story_render.py", ("upscale1080", '# ------------------------------------------------------------------ 3. word captions', 'import upscale1080  # ALI: 720p render -> 1080x1920 before the captions are drawn\nupscale1080.run(fdir)\n# ------------------------------------------------------------------ 3. word captions'))
shutil.copy(os.path.join(os.path.dirname(os.path.abspath(__file__)), "upscale1080.py"), P("bounce/tools/upscale1080.py"))
print("engine patched")
