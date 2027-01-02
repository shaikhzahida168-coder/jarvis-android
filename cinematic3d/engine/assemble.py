"""python3 -m engine.assemble <story dir> <frames dir> <out.mp4>  -> grade, bloom, captions, flashes, sound, loudness."""
import sys, os, subprocess, math
import numpy as np, cv2, soundfile as sf
from concurrent.futures import ThreadPoolExecutor
from PIL import Image, ImageDraw, ImageFont
from .director import Timeline, FPS
from . import sound
W, H = 1080, 1920; HERE = os.path.dirname(os.path.abspath(__file__)); cv2.setNumThreads(1)
FONT = HERE + '/../assets/fonts/AlegreyaSC-%s.ttf'
def caption(text, who):
    big = text.isupper() or sum(c.isupper() for c in text) > 4; size = (138 if len(text) < 14 else 112) if big else 92
    f = ImageFont.truetype(FONT % ('BoldItalic' if who == 'otto' else 'Black' if big else 'Bold'), size)
    words, lines = text.split(), ['']
    for w in words:
        if f.getlength((lines[-1] + ' ' + w).strip()) > 860 and lines[-1]: lines.append(w)
        else: lines[-1] = (lines[-1] + ' ' + w).strip()
    lh = int(size * 1.02); im = Image.new('L', (W, lh * len(lines) + 90), 0); sh = im.copy(); d, e = ImageDraw.Draw(im), ImageDraw.Draw(sh)
    for i, l in enumerate(lines): d.text((W / 2, 40 + i * lh + lh / 2), l, 255, f, 'mm'); e.text((W / 2, 46 + i * lh + lh / 2), l, 255, f, 'mm', stroke_width=9)
    a = np.array(im, np.float32) / 255; s = cv2.GaussianBlur(np.array(sh, np.float32) / 255, (0, 0), 3.); s = np.clip(s * 1.25, 0, 1); glow_ = np.clip(cv2.GaussianBlur(s, (0, 0), 16) * .6, 0, 1); s = np.maximum(s, glow_)
    y = np.linspace(0, 1, a.shape[0])[:, None, None]; top, bot = ((255, 250, 232), (240, 208, 140)) if who != 'king' else ((255, 246, 226), (255, 196, 110)); col = np.array(top)[None, None] * (1 - y) + np.array(bot)[None, None] * y
    return a[..., None], s[..., None], np.broadcast_to(col, (*a.shape, 3))[..., ::-1]
def impact(im, k, c):
    """Two-tone drawn frame on a hit: k=0 dark on cream, k=1 inverted in colour; speed lines point at c (0..1, 0..1)."""
    rng = np.random.default_rng(7 + k); g = cv2.GaussianBlur(im.mean(2), (0, 0), 2.5); loc = cv2.GaussianBlur(g, (0, 0), 90); m = np.clip((g - loc * .8 - 18) / 16 + .5, 0, 1); cx, cy = c[0] * W, c[1] * H
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32); m = np.maximum(m, np.clip(1.25 - np.hypot(xx - cx, yy - cy) / 330, 0, 1)); L = np.zeros((H, W), np.uint8)
    for a in rng.uniform(0, 2 * np.pi, 90):
        r0, w = rng.uniform(560, 900), rng.uniform(.002, .009); q = [(cx + math.cos(a) * r0, cy + math.sin(a) * r0)] + [(cx + math.cos(a + d) * 2400, cy + math.sin(a + d) * 2400) for d in (-w, w)]; cv2.fillPoly(L, [np.array(q, np.int32)], 255, cv2.LINE_AA)
    if k: m = 1 - m
    m = np.where(L > 0, (1 - m) * (L / 255.) + m * (1 - L / 255.), m)[..., None]; lo, hi = ((26, 10, 18), (205, 240, 255)) if not k else ((48, 12, 34), (60, 165, 250))
    return (np.array(lo) * (1 - m) + np.array(hi) * m).astype(np.float32)
def main(story, frames, out):
    tl = Timeline(story); sz = None; caps = []
    for l in tl.st['lines']:
        if 'start' not in l: continue
        c = l['caps']; cut = min([s['t0'] + s['n'] / FPS for s in tl.shots if s['t0'] <= l['start'] + .01 < s['t0'] + s['n'] / FPS] + [1e9])
        for i, (o, t) in enumerate(c): caps.append((l['start'] + o, l['start'] + (c[i + 1][0] if i + 1 < len(c) else max(l['len'], min(l['len'] + .28, cut - l['start']))), caption(t, l['who']), l['who'], len(t)))
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32); vig = 1 - .30 * np.clip(np.hypot((xx - W / 2) / W * 1.05, (yy - H / 2) / H * 1.1) - .28, 0, 1)[..., None] ** 1.2; rng = np.random.default_rng(0); grain = np.stack([cv2.GaussianBlur(rng.normal(0, 1, (H, W)).astype(np.float32), (0, 0), .75) for _ in range(8)])[..., None] * 1.6; comic = tl.st.get('comic', False)      # drawn impact frames and coloured flashes only if the story asks for that style
    flashes = [(s['t0'] + s['flash'], 1.) for s in tl.shots if 'flash' in s and comic]
    hits = {round((s['t0'] + h[0]) * FPS) + k: (k, h[1:]) for s in tl.shots for h in s.get('impact', []) for k in (0, 1) if comic}
    def fr(f):
        im = cv2.imread(f'{frames}/%05d.jpg' % f); t = f / FPS
        im = cv2.resize(im, (W, H), interpolation=cv2.INTER_LANCZOS4).astype(np.float32); im += (im - cv2.GaussianBlur(im, (0, 0), 1.3)) * .30
        # film print: soft halation around real highlights, gentle toe and shoulder, slightly muted colour, warm light / cool shade
        sm = cv2.resize(im, (W // 4, H // 4), interpolation=cv2.INTER_AREA); br = np.clip(sm - 190, 0, 255); im += cv2.resize(cv2.GaussianBlur(br, (0, 0), 5) * np.array([.10, .16, .34], np.float32) + cv2.GaussianBlur(br, (0, 0), 24) * .22, (W, H))
        x = np.clip(im / 255, 0, 1.15) ** .90 * 1.05; L = (x @ np.array([.114, .587, .299], np.float32))[..., None]; x = L + (x - L) * (.94 - .22 * np.clip((L - .7) / .3, 0, 1)); x = x + .16 * (x - .42) * np.clip(1 - np.abs(2 * np.clip(x, 0, 1) - 1), 0, 1); x = np.where(x > .82, .82 + (1 - np.exp(-(x - .82) / .18)) * .17, x); x = .012 + x * .988
        x = x * (1.03 + np.array([.035, .004, -.02], np.float32) * (1 - L) + np.array([-.045, .0, .03], np.float32) * L); im = x * 255 * vig + grain[f % 8] * (1.25 - .7 * np.abs(2 * L - .8))
        if f in hits: im = impact(im, *hits[f])
        for a, k in flashes if f not in hits else []:
            q = t - a
            if 0 <= q < .30: im = im + (np.array([170, 225, 255]) - im * .3) * (.75 * k * (1 - q / .30) ** 2)
        for a, b, (al, s, col), who, n in caps:
            if a <= t < b:
                q = min(1, (t - a) / .10); o = min(1, (b - t) / .08) * (.35 + .65 * q); sc = 1 + (.22 if who == 'king' else .06) * (1 - q) ** 2; y0 = 250 if who == 'narrator' else 1270; A, B, C = al, s, col
                if sc > 1.005:
                    M = cv2.getRotationMatrix2D((W / 2, al.shape[0] / 2), 0, sc); A, B = (cv2.warpAffine(np.ascontiguousarray(z[..., 0]), M, (W, al.shape[0]))[..., None] for z in (al, s))
                h = A.shape[0]; jx = int(5 * math.sin(t * 90)) if who == 'king' and t - a < .5 else 0; R = im[y0:y0 + h]; R *= 1 - np.roll(B, jx, 1) * o * .88; R *= 1 - np.roll(A, jx, 1) * o; R += C * np.roll(A, jx, 1) * o
        if caps and t < caps[0][1] and tl.st.get('ornament', False):       # small gold rule under the title line
            o = min(1, t / .15 + .4); w = 190; y = 236 + caps[0][2][0].shape[0]; im[y - 1:y + 2, W // 2 - w:W // 2 + w] = im[y - 1:y + 2, W // 2 - w:W // 2 + w] * (1 - o) + np.array([140, 205, 235]) * o; cv2.circle(im, (W // 2, y), 9, (140, 205, 235), 3, cv2.LINE_AA)
        return np.clip(im, 0, 255).astype(np.uint8).tobytes()
    a = sound.mix(tl); tmp = out + '.wav'; sf.write(tmp, a, 48000)
    p = subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'bgr24', '-s', f'{W}x{H}', '-r', str(FPS), '-i', '-', '-i', tmp, '-af', 'loudnorm=I=-14.5:TP=-1.5:LRA=11', '-ar', '48000', '-c:v', 'libx264', '-preset', 'medium', '-crf', '19', '-maxrate', '16M', '-bufsize', '32M', '-pix_fmt', 'yuv420p', '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', '-c:a', 'aac', '-b:a', '192k', '-movflags', '+faststart', '-shortest', out], stdin=subprocess.PIPE)
    with ThreadPoolExecutor(4) as ex:
        for i in range(0, tl.frames, 16):
            for b in ex.map(fr, range(i, min(tl.frames, i + 16))): p.stdin.write(b)
    p.stdin.close(); assert p.wait() == 0; os.remove(tmp); print(out, '%.1fs' % tl.dur)
if __name__ == '__main__': main(*sys.argv[1:4])
