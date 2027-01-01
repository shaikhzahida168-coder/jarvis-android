"""Real rigid-body physics (Bullet, inside Blender) for the army, simulated once and cached, then read back for any time t."""
import os, math, hashlib
import numpy as np, bpy
from mathutils import Matrix, Vector, Euler
G = 9.81; RATE = 60; DIR = os.path.join(os.path.dirname(__file__), '..', 'assets', 'sim')

def _cache(key, fn):
    os.makedirs(DIR, exist_ok=True); p = f"{DIR}/{hashlib.md5((key + open(__file__).read()).encode()).hexdigest()[:12]}.npz"
    if not os.path.exists(p):
        loc, rot = fn(); t = f'{p}.{os.getpid()}.npz'; np.savez_compressed(t, loc=loc.astype(np.float32), rot=rot.astype(np.float32)); os.replace(t, p)
    d = np.load(p); return d['loc'], d['rot']

def drop(starts, secs=4.5):
    """Armoured men falling out of the sky: gravity, tumbling, men and shields hitting the ground and each other. starts: (x, y, height, r1, r2, r3)."""
    def run():
        old = bpy.context.window.scene if bpy.context.window else bpy.context.scene; sc = bpy.data.scenes.new('sim'); n = round(secs * RATE); obs = []
        sc.render.fps = RATE; sc.frame_start = 1; sc.frame_end = n + 1; sc.gravity = (0, 0, -G)
        bm = bpy.data.meshes.new('b'); from .mesh import blob
        v, f = blob(1.0, .74, 2.0, 5, 3); bm.from_pydata(v.tolist(), [], f); gm = bpy.data.meshes.new('g'); gv, gf = blob(160, 160, 4, 20, 2); gm.from_pydata(gv.tolist(), [], gf); go = bpy.data.objects.new('g', gm); go.location = (0, -20, -2.0); sc.collection.objects.link(go)
        with bpy.context.temp_override(scene=sc, view_layer=sc.view_layers[0]):
            bpy.ops.rigidbody.world_add(); w = sc.rigidbody_world; w.substeps_per_frame = 6; w.solver_iterations = 30; w.point_cache.frame_start = 1; w.point_cache.frame_end = n + 1; w.collection = bpy.data.collections.new('simc')
            w.collection.objects.link(go); go.rigid_body.type = 'PASSIVE'; go.rigid_body.collision_shape = 'BOX'; go.rigid_body.friction = .8; go.rigid_body.restitution = .15
            for i, (x, y, h, a, b, c) in enumerate(starts):
                o = bpy.data.objects.new('b%d' % i, bm); sc.collection.objects.link(o); w.collection.objects.link(o); q = o.rigid_body; q.mass = 95; q.friction = .55; q.restitution = .22; q.linear_damping = .03; q.angular_damping = .12; q.collision_shape = 'CONVEX_HULL'; q.collision_margin = .01
                # thrown in: two keyed frames give start speed and spin, then Bullet takes over
                q.kinematic = True; p = Vector((x, y, h)); e = Vector((a * 6, b * 6, c * 6)); vel = Vector(((a - .5) * 2.4, (b - .5) * 2.4 + 1.2, -4.0)); spin = Vector(((c - .5) * 9, (a - .5) * 6, (b - .5) * 4))
                for fr in (1, 3): o.location = p + vel * (fr - 1) / RATE; o.rotation_euler = Euler(e + spin * (fr - 1) / RATE); o.keyframe_insert('location', frame=fr); o.keyframe_insert('rotation_euler', frame=fr)
                q.keyframe_insert('kinematic', frame=2); q.kinematic = False; q.keyframe_insert('kinematic', frame=3); obs.append(o)
            L, Q = [], []
            for fr in range(1, n + 2):
                sc.frame_set(fr); dg = sc.view_layers[0].depsgraph; M = [o.evaluated_get(dg).matrix_world for o in obs]; L.append([m.to_translation()[:] for m in M]); Q.append([m.to_quaternion()[:] for m in M])
        bpy.data.scenes.remove(sc); [bpy.data.objects.remove(o) for o in obs + [go]]; return np.array(L), np.array(Q)
    return _cache('drop%r%r' % (secs, np.round(starts, 4).tolist()), run)

def storm(starts, secs=4.):
    """A gale picks the men up one after another: drag towards the wind, lift, gravity, tumbling. starts: (x, y, z, r1, r2, r3)."""
    def run():
        S = np.array(starts, float); n = len(S); p = S[:, :3].copy(); v = np.zeros((n, 3)); ang = np.zeros((n, 3)); w = np.zeros((n, 3)); r = S[:, 3:]; dt = 1 / (RATE * 4); L, Q = [], []
        for k in range(round(secs * RATE * 4) + 1):
            t = k * dt; on = np.clip((t - r[:, 0] * .55) / .18, 0, 1)[:, None]; gust = 1 + .25 * np.sin(t * 5 + r[:, 1] * 6.28)
            U = np.stack([(r[:, 2] - .5) * 9 + np.sign(p[:, 0]) * 1.5, 15 * gust, 7.5 + 7 * r[:, 1]], 1); rel = U - v; sp = np.linalg.norm(rel, axis=1)[:, None]; drag = (.085 + .045 * r[:, 2:3]) * sp * rel * on
            a = drag + np.array([0, 0, -G]); grounded = (p[:, 2] <= 0) & (a[:, 2] < 0); a[grounded, 2] = 0; a[grounded, :2] *= .25; v += a * dt; v[grounded, 2] = np.maximum(0, v[grounded, 2]); p += v * dt; p[:, 2] = np.maximum(p[:, 2], 0)
            tq = np.stack([-(9 + 14 * r[:, 0]) * np.where(r[:, 1] > .4, 1, -.6), (r[:, 2] - .5) * 16, (r[:, 0] - .5) * 9], 1) * on; w += (tq * .6 - w * 1.1) * dt; ang += w * dt
            if k % 4 == 0: L.append(p.copy()); Q.append([(Euler(e).to_quaternion())[:] for e in ang])
        return np.array(L), np.array(Q)
    return _cache('storm%r%r' % (secs, np.round(starts, 4).tolist()), run)

def at(sim, i, t):
    L, Q = sim; x = min(max(0., t * RATE), len(L) - 1.001); k = int(x); f = x - k; from mathutils import Quaternion
    return Matrix.Translation(Vector(L[k][i]).lerp(Vector(L[k + 1][i]), f)) @ Quaternion(Q[k][i]).slerp(Quaternion(Q[k + 1][i]), f).to_matrix().to_4x4()
