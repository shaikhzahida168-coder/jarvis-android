"""Ali's character card. python poster.py <engine root> <out.jpg>"""
import sys, glob, numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops
T, out = sys.argv[1:3]; O = T + "/bounce/out/thumbs/"; W, H = 1080, 1920
F = lambda s: (lambda f: (f.set_variation_by_axes([700, 100]), f)[1])(ImageFont.truetype(T + "/assets/fonts/Fredoka-var.ttf", s))
def cut(n, h):
    i = Image.open(O + n + ".png"); i = i.crop(i.getbbox()); return i.resize((int(i.width * h / i.height), h), Image.LANCZOS)
yy, xx = np.mgrid[0:H, 0:W]; g = np.exp(-(((xx - 540) / 460) ** 2 + ((yy - 900) / 720) ** 2))
bg = Image.fromarray((np.array([12, 11, 20]) + g[..., None] * np.array([120, 62, 6])).clip(0, 255).astype("uint8"))
def paste(i, x, y, aura=0):
    global bg
    if aura:
        m = Image.new("L", (W, H)); m.paste(i.getchannel("A"), (x, y)); a = np.asarray(m).astype(float); acc = np.zeros_like(a); rng = np.random.default_rng(4)
        wob = np.cumsum(rng.normal(0, 1, W)); wob = np.convolve(wob - wob.mean(), np.ones(15) / 15, "same"); wob = (wob - wob.min()) / np.ptp(wob)
        for s in range(0, 200, 8):                                  # flames: the silhouette drawn upward, column by column
            up = np.roll(a, -s, 0); acc = np.maximum(acc, up * np.clip(1.05 - s / (40 + 170 * wob[None]), 0, 1))
        fl = Image.fromarray(acc.clip(0, 255).astype("uint8"))
        for r, c, k in ((38, (255, 110, 0), 1.0), (12, (255, 170, 20), .9), (3, (255, 236, 150), .5)):
            l = np.asarray(fl.filter(ImageFilter.GaussianBlur(r)))[..., None] / 255 * np.array(c) * k * aura
            bg = ImageChops.screen(bg, Image.fromarray(l.clip(0, 255).astype("uint8")))
    bg.paste(i, (x, y), i)
s = cut("shadow_full", 1240); v = np.asarray(s).astype(float); warm = (v[..., 0] - v[..., 2] > 45)[..., None]
v[..., :3] *= np.where(warm, 1.15, .3); s = Image.fromarray(v.clip(0, 255).astype("uint8")); paste(s, (W - s.width) // 2, 250, .6)
a = cut("ali_full", 1040); paste(a, (W - a.width) // 2, 600, .32)
d = ImageDraw.Draw(bg); d.text((540, 95), "ALI", font=F(190), fill=(255, 196, 50), anchor="mt", stroke_width=10, stroke_fill=(0, 0, 0))
d.text((540, 1700), "THE AURA FARMER", font=F(98), fill="white", anchor="mt", stroke_width=9, stroke_fill=(0, 0, 0))
bg.save(out, quality=93)
