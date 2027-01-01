"""ALI, the aura farmer: recurring hero for the "In This Town" shorts.
Builds him from the engine's `jax` (same body and blond hair): black hoodie, gold cords and "A", half-closed cold eyes.

    python make_ali.py /path/to/town-story-engine      -> character "ali" and "ali_shadow", faces "aura" and "aura_glow"
"""
import json, os, shutil, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = sys.argv[1]
AV, FACES = os.path.join(ROOT, "assets/avatars_classic"), os.path.join(ROOT, "assets/generated/faces")
GOLD = (255, 190, 40)


def character(name, role):
    src, dst = os.path.join(AV, "jax"), os.path.join(AV, name)
    shutil.copytree(src, dst, dirs_exist_ok=True)
    a = json.load(open(os.path.join(src, "avatar.json"))); a["name"] = name
    json.dump(a, open(os.path.join(dst, "avatar.json"), "w"))
    s = json.load(open(os.path.join(ROOT, "avatars_classic/jax.json"))); s.update(name=name, role=role)
    json.dump(s, open(os.path.join(ROOT, "avatars_classic", name + ".json"), "w"), indent=2)
    return dst


def hoodie(dst):
    p = os.path.join(dst, "body.png"); im = Image.open(p).convert("RGBA"); x = np.asarray(im).astype(float)
    r, g, b = (x[..., i].copy() for i in range(3))
    blue = np.clip((b - r + 35) / 45, 0, 1)[..., None]                    # only the blue cloth, never skin or trousers
    lum = (b / 255)[..., None]; fold = np.clip((g / 255)[..., None], 0, 1)
    black = np.array([30, 31, 38]) * lum + np.array([62, 64, 76]) * np.clip(fold - .42, 0, 1) * 1.6
    x[..., :3] = x[..., :3] * (1 - blue) + black * blue
    cord = np.zeros(x.shape[:2], bool); cord[222:286, 212:300] = True     # the two hood cords
    cord &= (r > 110) & (abs(r - b) < 70)
    x[cord, :3] = np.array(GOLD) * (r[cord, None] / 200).clip(.6, 1)
    im = Image.fromarray(x.clip(0, 255).astype("uint8"), "RGBA")
    # the chest lies sideways in the texture (up = +x); A is drawn upright, then turned
    k = 8; e = Image.new("RGBA", (40 * k, 40 * k)); d = ImageDraw.Draw(e); q = lambda *v: [(a * k, c * k) for a, c in v]
    d.polygon(q((15, 3), (25, 3), (38, 37), (29, 37), (26, 29), (14, 29), (11, 37), (2, 37)), fill=GOLD + (255,))
    d.polygon(q((20, 12), (24, 22.5), (16, 22.5)), fill=(0, 0, 0, 0))
    e = e.resize((40, 40), Image.LANCZOS).rotate(-90); im.alpha_composite(e, (164, 302))
    im.save(p)


def faces():
    n = Image.open(os.path.join(FACES, "neutral.png")); S = 1024; out = n.size
    def draw(glow):
        im = Image.new("RGBA", (S, S)); d = ImageDraw.Draw(im); ink = (12, 12, 16, 255)
        for s in (-1, 1):
            cx, cy = 512 + s * 96, 400
            box = (cx - 40, cy - 68, cx + 40, cy + 68)
            if glow:
                h = Image.new("RGBA", (S, S)); ImageDraw.Draw(h).ellipse((cx - 70, cy - 60, cx + 70, cy + 90), fill=(255, 150, 0, 255))
                im.alpha_composite(h.filter(ImageFilter.GaussianBlur(26))); d = ImageDraw.Draw(im)
            d.pieslice(box, 0, 180, fill=(255, 205, 60, 255) if glow else ink)          # lower half only: heavy lids
            d.polygon([(cx - 62, cy - 12), (cx + 62, cy - 12), (cx + 62, cy + 10), (cx - 62, cy + 10)], fill=ink)
            if not glow: d.ellipse((cx + 4, cy + 18, cx + 22, cy + 36), fill=(255, 255, 255, 255))
            a, b = cx - s * 66, cx + s * 74                                               # brow, low toward the nose
            d.polygon([(a, cy - 62), (b, cy - 96), (b, cy - 70), (a, cy - 30)], fill=ink)
        d.polygon([(430, 655), (575, 655), (622, 626), (630, 640), (582, 677), (430, 677)], fill=ink)   # one-sided smirk
        return im.resize(out, Image.LANCZOS)
    draw(False).save(os.path.join(FACES, "aura.png")); draw(True).save(os.path.join(FACES, "aura_glow.png"))


hoodie(character("ali", "ALI the aura farmer (hero)"))
d = character("ali_shadow", "Ali's shadow")
for f in os.listdir(d):
    if f.endswith(".png") and f != "face.png":
        im = Image.open(os.path.join(d, f)).convert("RGBA"); a = im.getchannel("A")
        k = Image.new("RGBA", im.size, (5, 5, 9, 255)); k.putalpha(a); k.save(os.path.join(d, f))
j = json.load(open(os.path.join(d, "avatar.json"))); j["parts"]["Head"]["color"] = [.008, .008, .014]
json.dump(j, open(os.path.join(d, "avatar.json"), "w"))
faces(); print("ali + ali_shadow ready")
