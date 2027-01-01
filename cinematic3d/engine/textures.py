"""Procedural textures (numpy) - no downloads, no licences. Height maps, 0..1, tileable."""
import os
import numpy as np, cv2
DIR = os.path.join(os.path.dirname(__file__), '..', 'assets', 'tex')

def noise(h, w, cells, rng, octs=5, gain=.5):
    out = np.zeros((h, w), np.float32); amp = 1; tot = 0
    for _ in range(octs):
        cy, cx = max(2, int(cells * h / w)), cells
        g = np.pad(rng.random((cy, cx)).astype(np.float32), 2, mode='wrap')
        big = cv2.resize(g, None, fx=w / cx, fy=h / cy, interpolation=cv2.INTER_CUBIC)
        oy, ox = int(2 * h / cy), int(2 * w / cx)
        out += amp * big[oy:oy + h, ox:ox + w]; tot += amp; amp *= gain; cells = min(cells * 2, w // 2)
    out /= tot; return (out - out.min()) / (out.max() - out.min())

def knit(n=512, cols=8, rows=10):
    y, x = np.mgrid[0:n, 0:n] / n
    u = (x * cols) % 1; side = np.where(u < .5, 1, -1); uu = np.abs(u - .5) * 2   # 0 middle .. 1 edge
    v = (y * rows + uu * .75) % 1
    yarn = np.clip(1 - ((v - .5) / .5) ** 2, 0, 1) ** .5 * np.clip(1 - ((uu - .5) / .52) ** 2, 0, 1) ** .5
    tw = .5 + .5 * np.sin((v * 2 + uu * 3) * 2 * np.pi)
    return yarn * (.88 + .12 * tw)

def worley(n, k, rng):
    """Distance to cell edge: cobbles, cracked stone."""
    p = rng.random((k, k, 2)); y, x = np.mgrid[0:n, 0:n] / n * k
    f1 = np.full((n, n), 9.); f2 = f1.copy(); idx = np.zeros((n, n))
    cy, cx = y.astype(int), x.astype(int)
    for dy in (-1, 0, 1):
        for dx in (-1, 0, 1):
            j, i = (cy + dy) % k, (cx + dx) % k
            d = np.hypot(cx + dx + p[j, i, 0] - x, cy + dy + p[j, i, 1] - y)
            m = d < f1; f2 = np.where(m, f1, np.minimum(f2, d)); idx = np.where(m, j * k + i, idx); f1 = np.where(m, d, f1)
    return f2 - f1, idx

def scroll(n=1024):
    """Engraved vines for armour."""
    im = np.zeros((n, n), np.uint8); c = n // 4
    for j in range(4):
        for i in range(4):
            x0, y0 = i * c + c // 2, j * c + c // 2; s = 1 if (i + j) % 2 else -1
            t = np.linspace(0, 4.4 * np.pi, 120); r = np.linspace(4, c * .46, 120)
            pts = np.stack([x0 + s * r * np.cos(t), y0 + r * np.sin(t)], 1).astype(np.int32)
            cv2.polylines(im, [pts], False, 255, 7, cv2.LINE_AA)
            for k in range(20, 120, 14):
                a = np.degrees(t[k]); cv2.ellipse(im, tuple(int(q) for q in pts[k]), (13, 6), a * s + 50, 0, 360, 255, -1, cv2.LINE_AA)
    return cv2.GaussianBlur(im, (5, 5), 0) / 255.

def skin(n=2048):
    rng = np.random.default_rng(21); blot = noise(n, n, 5, rng, 5, .55); fr = np.zeros((n, n), np.float32); w = noise(n, n, 6, rng, 3)
    for _ in range(1500):
        x, y = rng.integers(0, n, 2)
        if rng.random() < w[y, x] ** 3 * 2.2: cv2.ellipse(fr, (int(x), int(y)), (int(rng.integers(3, 10)), int(rng.integers(3, 8))), float(rng.uniform(0, 180)), 0, 360, float(rng.uniform(.3, 1)), -1, cv2.LINE_AA)
    fr = cv2.GaussianBlur(fr, (0, 0), 1.8); e, _ = worley(n, 150, rng); pore = 1 - np.clip(1 - e / .22, 0, 1) ** 1.5 * .35; pits = np.ones((n, n), np.float32)
    for x, y in rng.integers(0, n, (9000, 2)): cv2.circle(pits, (int(x), int(y)), int(rng.integers(2, 4)), float(rng.uniform(.15, .6)), -1, cv2.LINE_AA)
    return np.stack([np.clip(pore * .35 + cv2.GaussianBlur(pits, (0, 0), 1.3) * .45 + noise(n, n, 40, rng, 4) * .3, 0, 1), fr, blot], -1)      # BGR on disk

def iris(n=512):
    y, x = np.mgrid[0:n, 0:n] / n * 2 - 1; r = np.hypot(x, y); a = (np.arctan2(y, x) / 2 / np.pi) % 1; rng = np.random.default_rng(9)
    f = sum(cv2.remap(cv2.resize(rng.random((4, c)).astype(np.float32), (n, n), interpolation=cv2.INTER_LINEAR), (a * (n - 1)).astype(np.float32), (np.clip(r, 0, 1) * (n - 1)).astype(np.float32), cv2.INTER_LINEAR) * w for c, w in ((90, .45), (220, .35), (30, .2)))
    return np.clip((.25 + .95 * f) * (1.15 - .5 * r) * np.clip((1.0 - r) / .16, 0, 1) ** .8 + .18 * np.exp(-((r - .58) / .07) ** 2), 0, 1)

def sky(w=2048, h=1024):
    rng = np.random.default_rng(5); el = (1 - np.arange(h) / h * 2)[:, None]; az = np.arange(w)[None] / w
    n = noise(h, w, 6, rng, 7, .55); n2 = noise(h, w, 10, rng, 6, .55)
    mapy, mapx = np.mgrid[0:h, 0:w].astype(np.float32)
    n = cv2.remap(n, (mapx + (n2 - .5) * 200) % (w - 1), np.clip(mapy + (n2 - .5) * 60, 0, h - 1), cv2.INTER_LINEAR)
    cl = np.clip((n - .38) / .35, 0, 1) ** 1.2
    e = np.clip(el, 0, 1)
    hor = np.array([.50, .57, .66]); top = np.array([.13, .19, .30]); base = hor + (top - hor) * (e[..., None] ** .55)
    light = np.array([.66, .70, .77]); dark = np.array([.17, .21, .29])
    shade = np.clip((n2 - .3) * 2, 0, 1)[..., None]; col = dark + (light - dark) * shade
    k = (cl * np.clip(e * 5, 0, 1))[..., None] * .85
    im = base * (1 - k) + col * k
    warm = np.exp(-((az - .25) ** 2) / .012) * np.exp(-(e / .22) ** 2)          # warm gap in the clouds
    im = im + warm[..., None] * np.array([.55, .28, .08]) * .8
    im = np.where(el[..., None] < 0, np.array([.22, .25, .26]), im)
    return np.clip(im, 0, 1)

def ensure():
    os.makedirs(DIR, exist_ok=True)
    if os.path.exists(DIR + '/done') and os.path.exists(DIR + '/skin.png'): return DIR
    rng = np.random.default_rng(3); W = lambda n, a: cv2.imwrite(f'{DIR}/{n}.png', (np.clip(a, 0, 1) * 255).astype(np.uint8))
    W('knit', knit())
    N = noise(1024, 1024, 8, rng, 7, .6); N2 = noise(1024, 1024, 32, rng, 5, .6)
    e, idx = worley(1024, 5, rng); crack = np.clip(e / .05, 0, 1)
    W('stone', N * .6 + N2 * .3 + crack * .1)
    e, idx = worley(1024, 8, rng); tone = rng.random(64)[idx.astype(int) % 64]
    W('cobble', np.clip(e / .28, 0, 1) ** .6 * (.72 + .2 * tone) + .08 * N2)
    y, x = np.mgrid[0:1024, 0:1024] / 1024
    g = noise(1024, 1024, 48, rng, 5, .6); st = cv2.resize(g[:64], (1024, 1024)); st2 = cv2.resize(g[:, :16], (1024, 1024))
    W('wood', .6 * (np.sin((x * 9 + .35 * cv2.GaussianBlur(st, (0, 0), 9)) * 2 * np.pi * 2) * .5 + .5) * .5 + .7 * cv2.resize(rng.random((8, 256)).astype(np.float32), (1024, 1024)))
    row = (y * 9) % 1; straw = cv2.resize(rng.random((18, 400)).astype(np.float32), (1024, 1024), interpolation=cv2.INTER_LINEAR)
    W('thatch', (.35 + .65 * straw) * (.35 + .65 * row ** .5))
    off = (np.floor(y * 14) % 2) * .5; sx = (x * 10 + off) % 1; sy = (y * 14) % 1; cell = rng.random((15, 12))[np.floor(y * 14).astype(int), np.floor(x * 10 + off).astype(int)]
    W('slate', np.clip(np.minimum(sx, 1 - sx) * 14, 0, 1) * (.3 + .7 * sy) * (.6 + .4 * cell))
    W('iris', iris()); W('skin', skin()); W('scroll', scroll()); W('noise', noise(1024, 1024, 5, rng, 8, .55))
    cv2.imwrite(DIR + '/sky.png', (sky()[..., ::-1] * 255).astype(np.uint8))
    open(DIR + '/done', 'w').write('1'); return DIR
