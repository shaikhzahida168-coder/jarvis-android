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
def main(story, frames, out):
    tl = Timeline(story); sz = None; caps = []
    for l in tl.st['lines']:
        if 'start' not in l: continue
        c = l['caps']
        for i, (o, t) in enumerate(c): caps.append((l['start'] + o, l['start'] + (c[i + 1][0] if i + 1 < len(c) else l['len'] + .28), caption(t, l['who']), l['who'], len(t)))
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32); vig = 1 - .42 * np.clip(np.hypot((xx - W / 2) / W * 1.05, (yy - H / 2) / H * 1.1) - .28, 0, 1)[..., None] ** 1.2; rng = np.random.default_rng(0); grain = rng.normal(0, 1.5, (8, H, W, 1)).astype(np.float32)
    flashes = [(s['t0'] + s['flash'], 1.) for s in tl.shots if 'flash' in s]
    def fr(f):
        im = cv2.imread(f'{frames}/%05d.jpg' % f); t = f / FPS
        im = cv2.resize(im, (W, H), interpolation=cv2.INTER_LANCZOS4).astype(np.float32); im += (im - cv2.GaussianBlur(im, (0, 0), 1.6)) * .55
        sm = cv2.resize(im, (W // 4, H // 4), interpolation=cv2.INTER_AREA); br = np.clip(sm - 165, 0, 255) * 1.0; bl = cv2.GaussianBlur(br, (0, 0), 7) * .55 + cv2.GaussianBlur(br, (0, 0), 26) * .5; im += cv2.resize(bl, (W, H))
        g = im.mean(2, keepdims=True); im = g + (im - g) * 1.20; x = np.clip(im / 255, 0, 1); x = x + .10 * (x - .5) * (1 - np.abs(2 * x - 1)) * 2; L = x.mean(2, keepdims=True)
        x = x * (1.05 + np.array([.05, .0, -.03], np.float32) * (1 - L) + np.array([-.06, .0, .05], np.float32) * L); im = x * 255 * vig + grain[f % 8]
        for a, k in flashes:
            q = t - a
            if 0 <= q < .30: im = im + (np.array([170, 225, 255]) - im * .3) * (.75 * k * (1 - q / .30) ** 2)
        for a, b, (al, s, col), who, n in caps:
            if a <= t < b:
                q = min(1, (t - a) / .10); o = min(1, (b - t) / .08) * (.35 + .65 * q); sc = 1 + (.22 if who == 'king' else .06) * (1 - q) ** 2; y0 = 250 if who == 'narrator' else 1270; A, B, C = al, s, col
                if sc > 1.005:
                    M = cv2.getRotationMatrix2D((W / 2, al.shape[0] / 2), 0, sc); A, B = (cv2.warpAffine(np.ascontiguousarray(z[..., 0]), M, (W, al.shape[0]))[..., None] for z in (al, s))
                h = A.shape[0]; jx = int(5 * math.sin(t * 90)) if who == 'king' and t - a < .5 else 0; R = im[y0:y0 + h]; R *= 1 - np.roll(B, jx, 1) * o * .88; R *= 1 - np.roll(A, jx, 1) * o; R += C * np.roll(A, jx, 1) * o
        if caps and t < caps[0][1] and tl.st.get('ornament', True):       # small gold rule under the title line
            o = min(1, t / .15 + .4); w = 190; y = 236 + caps[0][2][0].shape[0]; im[y - 1:y + 2, W // 2 - w:W // 2 + w] = im[y - 1:y + 2, W // 2 - w:W // 2 + w] * (1 - o) + np.array([140, 205, 235]) * o; cv2.circle(im, (W // 2, y), 9, (140, 205, 235), 3, cv2.LINE_AA)
        return np.clip(im, 0, 255).astype(np.uint8).tobytes()
    a = sound.mix(tl); tmp = out + '.wav'; sf.write(tmp, a, 48000)
    p = subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'bgr24', '-s', f'{W}x{H}', '-r', str(FPS), '-i', '-', '-i', tmp, '-af', 'loudnorm=I=-14.5:TP=-1.5:LRA=11', '-ar', '48000', '-c:v', 'libx264', '-preset', 'medium', '-crf', '19', '-maxrate', '16M', '-bufsize', '32M', '-pix_fmt', 'yuv420p', '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', '-c:a', 'aac', '-b:a', '192k', '-movflags', '+faststart', '-shortest', out], stdin=subprocess.PIPE)
    with ThreadPoolExecutor(4) as ex:
        for i in range(0, tl.frames, 16):
            for b in ex.map(fr, range(i, min(tl.frames, i + 16))): p.stdin.write(b)
    p.stdin.close(); assert p.wait() == 0; os.remove(tmp); print(out, '%.1fs' % tl.dur)
if __name__ == '__main__': main(*sys.argv[1:4])
