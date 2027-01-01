"""python3 -m engine.steady <story dir> <frames dir> <out dir>  -> removes render flicker.
Few light samples + denoising leave soft blotches that change every frame. Neighbour frames of the same shot are moved
onto each frame (optical flow) and averaged, only where they show the same thing: real motion stays untouched."""
import sys, os, shutil
import numpy as np, cv2
from multiprocessing import Pool
from .director import Timeline
REACH = 4
def _one(job):
    cv2.setNumThreads(1); src, dst, a, n, f = job; R = {}; D = cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_FAST)
    def rd(i):
        if i not in R: q = cv2.imread(f'{src}/%05d.jpg' % i); R[i] = (q.astype(np.float32), cv2.GaussianBlur(cv2.cvtColor(q, cv2.COLOR_BGR2GRAY), (0, 0), 1.2))
        return R[i]
    im, g = rd(f); H, W = g.shape; yy, xx = np.mgrid[0:H, 0:W].astype(np.float32); acc, tot = im.copy(), np.ones((H, W, 1), np.float32); lo = cv2.GaussianBlur(im, (0, 0), 2.5)
    for k in [s * i for i in range(1, REACH + 1) for s in (-1, 1)]:
        if not a <= f + k < a + n: continue
        o, og = rd(f + k); fl = D.calc(g, og, None); mx, my = xx + fl[..., 0], yy + fl[..., 1]; w = cv2.remap(o, mx, my, cv2.INTER_CUBIC, borderMode=cv2.BORDER_REFLECT)
        d = np.abs(cv2.GaussianBlur(w, (0, 0), 2.5) - lo).max(2); back = D.calc(og, g, None); b = cv2.remap(back, mx, my, cv2.INTER_LINEAR); loop = np.hypot(*(np.moveaxis(fl + b, -1, 0)))
        c = np.exp(-(d / 15.) ** 2 - (loop / 1.6) ** 2) * ((mx >= 0) & (mx < W) & (my >= 0) & (my < H)); c = cv2.GaussianBlur(c.astype(np.float32), (0, 0), 1.5)[..., None] * (1 - .12 * (abs(k) - 1)); acc += w * c; tot += c
    cv2.imwrite(f'{dst}/%05d.jpg' % f, np.clip(acc / tot + .5, 0, 255).astype(np.uint8), [cv2.IMWRITE_JPEG_QUALITY, 96])
def main(story, src, dst, only=None):
    mid = dst + '_pass1'; shots = [s for s in Timeline(story).shots if not only or s['id'][:2] in only]
    with Pool(os.cpu_count()) as p:
        for a, b in ((src, mid), (mid, dst)):      # the second pass reaches further and settles slow blotches
            os.makedirs(b, exist_ok=True); p.map(_one, [(a, b, s['f0'], s['n'], f) for s in shots for f in range(s['f0'], s['f0'] + s['n'])], 4)
    shutil.rmtree(mid); print(sum(s['n'] for s in shots), 'steady frames ->', dst)
if __name__ == '__main__': main(*sys.argv[1:4], sys.argv[4].split(',') if len(sys.argv) > 4 else None)
