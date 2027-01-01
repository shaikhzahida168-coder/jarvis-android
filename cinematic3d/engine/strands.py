"""Real fibres: hair, beard, fur, wool fuzz and grass as render curves (not clay tubes)."""
import math
import numpy as np, bpy

def curves(name, P, rad, mat, parent=None, tip=.25):
    """P: (strands, points, 3). rad: root radius in metres (number or one per strand); tapers to tip*rad."""
    P = np.asarray(P, np.float32); n, k = P.shape[:2]; c = bpy.data.hair_curves.new(name); c.add_curves([k] * n)
    c.points.foreach_set('position', P.reshape(-1)); u = np.linspace(0, 1, k); prof = (1 - (1 - tip) * u ** 2.2)
    c.points.foreach_set('radius', (np.broadcast_to(np.asarray(rad, np.float32).reshape(-1, 1), (n, 1)) * prof).astype(np.float32).reshape(-1))
    c.materials.append(mat); o = bpy.data.objects.new(name, c); bpy.context.scene.collection.objects.link(o)
    if parent: o.parent = parent
    return o

def _frames(p):
    t = np.gradient(p, axis=0); t /= np.linalg.norm(t, axis=1)[:, None] + 1e-9; up = np.array([.13, .21, .97]); a = np.cross(t, up); a /= np.linalg.norm(a, axis=1)[:, None] + 1e-9; return a, np.cross(t, a)

def _resample(p, r, k):
    d = np.r_[0, np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))]; x = np.linspace(0, d[-1], k); return np.stack([np.interp(x, d, p[:, i]) for i in range(3)], 1), np.interp(x, d, r), d[-1]

def locks(tufts, per, k=11, grow=1.12, stray=.05, wave=.25, seed=0, flat=1.0):
    """tufts: [(points, radii)] guide shapes -> loose strands that fill them, clump to the tip, with waves and a few strays."""
    rng = np.random.default_rng(seed); out = []
    for pts, rad in tufts:
        p, r, L = _resample(np.array([tuple(q) for q in pts], float), np.broadcast_to(np.asarray(rad, float), (len(pts),)), k); a, b = _frames(p)
        ang = rng.uniform(0, 2 * np.pi, per); q = rng.uniform(.25, 1, per) ** .5 * grow; fly = rng.random(per) < stray; q = np.where(fly, q * rng.uniform(1.2, 2.0, per), q); u = np.linspace(0, 1, k)
        tw = rng.normal(0, .5, per) + .5; an = ang[:, None] + tw[:, None] * u[None] * 1.6; w = r[None] * q[:, None]; w = w + (fly[:, None] * u[None] ** 1.6 * .030)
        ph = rng.uniform(0, 6.28, (per, 2)); am = wave * r.max() * rng.uniform(.2, 1, per)[:, None] * u[None]; f = rng.uniform(5, 13, per)[:, None]
        x = w * np.cos(an) + am * np.sin(u[None] * f + ph[:, :1]); y = (w * np.sin(an)) * flat + am * np.cos(u[None] * f * .9 + ph[:, 1:])
        cut = rng.uniform(.80, 1.03, per); base = np.stack([[np.interp(u * c, u, p[:, i]) for i in range(3)] for c in cut]).transpose(0, 2, 1)
        out.append(base + x[..., None] * a[None] + y[..., None] * b[None])
    return np.concatenate(out)

def scatter(obj, mats, dens, seed=0):
    """dens random points per m2, with normals, on the faces of obj that use one of mats (names)."""
    me = obj.data; idx = [i for i, m in enumerate(me.materials) if m.name in mats]; rng = np.random.default_rng(seed); V = np.empty(len(me.vertices) * 3, np.float32); me.vertices.foreach_get('co', V); V = V.reshape(-1, 3)
    me.calc_loop_triangles(); k = len(me.loop_triangles); tri = np.empty(k * 3, np.int32); me.loop_triangles.foreach_get('vertices', tri); tri = tri.reshape(-1, 3); mi = np.empty(k, np.int32); me.loop_triangles.foreach_get('material_index', mi); tri = tri[np.isin(mi, idx)]
    if not len(tri): return np.zeros((0, 3)), np.zeros((0, 3))
    A, B, C = V[tri[:, 0]], V[tri[:, 1]], V[tri[:, 2]]; N = np.cross(B - A, C - A); ar = np.linalg.norm(N, axis=1); n = max(1, int(ar.sum() / 2 * dens)); t = rng.choice(len(tri), n, p=ar / ar.sum()); u, v = rng.random(n), rng.random(n); f = u + v > 1; u, v = np.where(f, 1 - u, u), np.where(f, 1 - v, v)
    return A[t] + (B[t] - A[t]) * u[:, None] + (C[t] - A[t]) * v[:, None], N[t] / (ar[t][:, None] + 1e-12)

def fuzz(obj, mats, mat, dens, ln=.02, rad=.0006, curl=.8, droop=.15, seed=0, k=5):
    """Loose wool fibres / short fur standing off a surface."""
    p, nn = scatter(obj, mats, dens, seed)
    if not len(p): return None
    rng = np.random.default_rng(seed + 1); d = nn + rng.normal(0, .55, nn.shape); d /= np.linalg.norm(d, axis=1)[:, None]; e = rng.normal(0, 1, nn.shape); L = ln * rng.uniform(.35, 1.2, len(p)) ** 1.3; u = np.linspace(0, 1, k)
    P = p[:, None] + d[:, None] * (L[:, None] * u[None])[..., None] + e[:, None] * (L[:, None] * curl * .4 * u[None] ** 2)[..., None]; P[..., 2] -= L[:, None] * droop * u[None] ** 2
    return curves(obj.name + '_fuzz', P, rad * rng.uniform(.6, 1.2, len(p)), mat, obj.parent if obj.parent else None, .4)
