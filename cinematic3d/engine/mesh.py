"""Mesh toolbox: smooth 'Roblox-style' rounded blocks, tapered tubes, and a builder that joins parts."""
import math
import numpy as np
import bpy
from mathutils import Matrix, Vector, noise

T = Matrix.Translation
def R(ax, deg): return Matrix.Rotation(math.radians(deg), 4, ax)
def S(x, y=None, z=None): return Matrix.Diagonal((x, x if y is None else y, x if z is None else z, 1))

_cube = {}
def _cube_sphere(n):
    if n in _cube: return _cube[n]
    vmap, verts, faces = {}, [], []
    def vid(p):
        k = tuple(round(c, 5) for c in p)
        if k not in vmap: vmap[k] = len(verts); verts.append(p)
        return vmap[k]
    g = [math.tan((i / n * 2 - 1) * math.pi / 4) for i in range(n + 1)]
    for ax in range(3):
        for sg in (-1, 1):
            for i in range(n):
                for j in range(n):
                    q = []
                    for a, b in ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)):
                        p = [0, 0, 0]; p[ax] = sg; p[(ax + 1) % 3] = g[a]; p[(ax + 2) % 3] = g[b]
                        q.append(vid(tuple(p)))
                    faces.append(q if sg > 0 else q[::-1])
    _cube[n] = (np.array(verts, float), faces)
    return _cube[n]

def blob(dx, dy, dz, p=4.0, n=10, fn=None):
    """Rounded box (superellipsoid). p=2 is a ball, p=8 nearly a box. Sizes are full widths."""
    v, f = _cube_sphere(n)
    r = (np.abs(v) ** p).sum(1) ** (1 / p)
    v = v / r[:, None] * np.array([dx, dy, dz]) / 2
    if fn is not None: v = np.array([fn(*q) for q in v])
    return v, f

def tube(pts, radii, sides=8, flat=1.0, up=(0, 0, 1), cap=True):
    """Tapered tube along points (hair, horns, branches, handles)."""
    pts = [Vector(p) for p in pts]; n = len(pts)
    if not hasattr(radii, '__len__'): radii = [radii] * n
    vs, fs = [], []
    for i, p in enumerate(pts):
        t = (pts[min(i + 1, n - 1)] - pts[max(i - 1, 0)]).normalized()
        u = Vector(up)
        if abs(t.dot(u)) > .95: u = Vector((1, 0, 0)) if abs(t.x) < .9 else Vector((0, 1, 0))
        a = t.cross(u).normalized(); b = t.cross(a).normalized()
        for k in range(sides):
            an = 2 * math.pi * k / sides
            vs.append(p + a * math.cos(an) * radii[i] + b * math.sin(an) * radii[i] * flat)
    for i in range(n - 1):
        for k in range(sides):
            k2 = (k + 1) % sides
            fs.append([i * sides + k, i * sides + k2, (i + 1) * sides + k2, (i + 1) * sides + k])
    if cap:
        fs.append(list(range(sides))[::-1]); fs.append([(n - 1) * sides + k for k in range(sides)])
    return np.array([tuple(v) for v in vs]), fs

def lathe(profile, seg=32):
    """Revolve (r,z) points around Z."""
    vs = [(r * math.cos(2 * math.pi * k / seg), r * math.sin(2 * math.pi * k / seg), z) for r, z in profile for k in range(seg)]
    fs = [[i * seg + k, i * seg + (k + 1) % seg, (i + 1) * seg + (k + 1) % seg, (i + 1) * seg + k]
          for i in range(len(profile) - 1) for k in range(seg)]
    return np.array(vs), fs

def torus(R0, r, seg=40, sides=12, fn=None, sz=1.0):
    vs, fs = [], []
    for i in range(seg):
        a = 2 * math.pi * i / seg
        for k in range(sides):
            b = 2 * math.pi * k / sides
            rr = r * (fn(a, b) if fn else 1)
            d = R0 + rr * math.cos(b)
            vs.append((d * math.cos(a), d * math.sin(a), rr * math.sin(b) * sz))
            fs.append([i * sides + k, ((i + 1) % seg) * sides + k, ((i + 1) % seg) * sides + (k + 1) % sides, i * sides + (k + 1) % sides])
    return np.array(vs), fs

def box(dx, dy, dz, bev=.02):
    """Box with small bevel, cheap."""
    return blob(dx, dy, dz, p=14, n=4)

def bez(a, b, c, d, n=10):
    a, b, c, d = map(Vector, (a, b, c, d)); out = []
    for i in range(n):
        t = i / (n - 1); u = 1 - t
        out.append(a * u**3 + b * 3 * u * u * t + c * 3 * u * t * t + d * t**3)
    return out

class Build:
    """Collect parts, then make one object (few objects = fast render)."""
    def __init__(s): s.v = []; s.f = []; s.m = []; s.n = 0; s.mats = []
    def add(s, geo, mat, *ms):
        v, f = geo; M = Matrix()
        for q in ms: M = M @ q
        A = np.array(M); v = v @ A[:3, :3].T + A[:3, 3]
        if mat not in s.mats: s.mats.append(mat)
        mi = s.mats.index(mat); s.v.append(v)
        flip = M.determinant() < 0
        for q in f: s.f.append([i + s.n for i in (q[::-1] if flip else q)]); s.m.append(mi)
        s.n += len(v); return s
    def obj(s, name, parent=None, smooth=True):
        me = bpy.data.meshes.new(name)
        me.from_pydata(np.concatenate(s.v).tolist(), [], s.f)
        for m in s.mats: me.materials.append(m)
        me.polygons.foreach_set('material_index', s.m)
        me.polygons.foreach_set('use_smooth', [smooth] * len(s.f)); me.update()
        o = bpy.data.objects.new(name, me); bpy.context.scene.collection.objects.link(o)
        if parent: o.parent = parent
        return o

def one(name, geo, mat, *ms, parent=None): return Build().add(geo, mat, *ms).obj(name, parent)
def empty(name, parent=None, m=None):
    o = bpy.data.objects.new(name, None); bpy.context.scene.collection.objects.link(o)
    if parent: o.parent = parent
    if m is not None: o.matrix_basis = m
    return o
def fbm(x, y, z, o=4): return noise.fractal(Vector((x, y, z)), 1.0, 2.0, o)
