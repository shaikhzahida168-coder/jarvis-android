"""Materials. Every material carries distance+height fog, so atmosphere costs no render time."""
import bpy
from . import textures, photo as photolib
_m = {}; _img = {}; FOG = {}

def img(n):
    if n not in _img:
        d = textures.ensure(); _img[n] = bpy.data.images.load((photolib.sky() or f'{d}/{n}.png') if n == 'sky' else f'{d}/{n}.png')
        if n != 'sky': _img[n].colorspace_settings.name = 'Non-Color'
    return _img[n]

def _fog():
    g = bpy.data.node_groups.get('Fog')
    if g: return g
    g = bpy.data.node_groups.new('Fog', 'ShaderNodeTree'); N, L = g.nodes, g.links
    g.interface.new_socket('In', in_out='INPUT', socket_type='NodeSocketShader'); g.interface.new_socket('Out', in_out='OUTPUT', socket_type='NodeSocketShader')
    i, o = N.new('NodeGroupInput'), N.new('NodeGroupOutput')
    cam, geo, lp, sep = N.new('ShaderNodeCameraData'), N.new('ShaderNodeNewGeometry'), N.new('ShaderNodeLightPath'), N.new('ShaderNodeSeparateXYZ')
    def M(op, a, b=None):
        n = N.new('ShaderNodeMath'); n.operation = op
        for k, x in enumerate((a, b)):
            if x is None: continue
            if isinstance(x, (int, float)): n.inputs[k].default_value = x
            else: L.new(x, n.inputs[k])
        return n.outputs[0]
    L.new(geo.outputs['Position'], sep.inputs[0])
    D, H, G = (N.new('ShaderNodeValue') for _ in range(3)); D.outputs[0].default_value = 150; H.outputs[0].default_value = 2.2; G.outputs[0].default_value = 70
    dist = cam.outputs['View Distance']
    far = M('SUBTRACT', 1, M('EXPONENT', M('DIVIDE', M('MULTIPLY', dist, -1), D.outputs[0])))
    low = M('MULTIPLY', M('SUBTRACT', 1, M('EXPONENT', M('DIVIDE', M('MULTIPLY', dist, -1), G.outputs[0]))), M('EXPONENT', M('DIVIDE', M('MULTIPLY', M('MAXIMUM', sep.outputs[2], 0), -1), H.outputs[0])))
    fac = M('MULTIPLY', M('MAXIMUM', far, low), lp.outputs['Is Camera Ray'])
    em = N.new('ShaderNodeEmission'); em.inputs[0].default_value = (.215, .285, .38, 1); em.inputs[1].default_value = 1
    mx = N.new('ShaderNodeMixShader'); L.new(fac, mx.inputs[0]); L.new(i.outputs[0], mx.inputs[1]); L.new(em.outputs[0], mx.inputs[2]); L.new(mx.outputs[0], o.inputs[0])
    FOG.update(dist=D.outputs[0], height=H.outputs[0], ground=G.outputs[0], color=em.inputs[0]); return g

# which photo set a procedural texture name stands for
def _slot(name, tex):
    for k, v in (('giantrock', 'rock'), ('ridge', 'ridge'), ('basewall', 'base'), ('paver', 'paver'), ('timber', 'timber'), ('wall', 'wall'), ('grass', 'grass'), ('dirt', 'dirt'), ('stone', 'stone'), ('thatch', 'thatch'), ('slateroof', 'slate'), ('wood', 'wood'), ('linen', 'linen'), ('cape', 'cloth'), ('tabard', 'cloth'), ('trouser', 'cloth'), ('boot', 'leather'),
                 ('iron', 'rust')):
        if name.startswith(k): return v

def mat(name, col=(.5, .5, .5), rough=.6, metal=0, tex=None, scale=3, bump=.3, dark=.55, emit=0, col2=None, sss=0, sheen=0, moss=None, fog=True, coat=0, alpha=None, noisy=0, photo=True, wear=.5):
    """One physically based material. Colour = photo scan tinted to `col` (or procedural map), and EVERY material also gets
    uneven roughness, fine surface grain, large-scale grime and (metal) worn edges - nothing is left perfectly smooth."""
    if name in _m: return _m[name]
    m = _m[name] = bpy.data.materials.new(name)
    if m.node_tree is None: m.use_nodes = True
    N, L = m.node_tree.nodes, m.node_tree.links; N.clear()
    out, p = N.new('ShaderNodeOutputMaterial'), N.new('ShaderNodeBsdfPrincipled'); c = (*col, 1)
    p.inputs['Base Color'].default_value = c; p.inputs['Metallic'].default_value = metal; p.inputs['Coat Weight'].default_value = coat; p.inputs['Coat Roughness'].default_value = .06; p.inputs['Sheen Weight'].default_value = sheen; p.inputs['Sheen Roughness'].default_value = .45
    if emit: p.inputs['Emission Color'].default_value = c; p.inputs['Emission Strength'].default_value = emit
    if alpha is not None: p.inputs['Alpha'].default_value = alpha
    co = N.new('ShaderNodeTexCoord').outputs['Object']
    def tx(im, sc, blend=.12):
        mp, t = N.new('ShaderNodeMapping'), N.new('ShaderNodeTexImage'); mp.inputs['Scale'].default_value = (sc,) * 3; t.image = im if not isinstance(im, str) else img(im); t.projection = 'BOX'; t.projection_blend = blend
        L.new(co, mp.inputs[0]); L.new(mp.outputs[0], t.inputs[0]); return t.outputs[0]
    def put(s, q):
        if isinstance(q, (int, float, tuple)): s.default_value = q
        else: L.new(q, s)
    def mix(f, a, b, mode='MIX'):
        x = N.new('ShaderNodeMix'); x.data_type = 'RGBA'; x.blend_type = mode; put(x.inputs[0], f); put(x.inputs[6], a); put(x.inputs[7], b); return x.outputs[2]
    def M(op, a, b=0., c_=None, clamp=False):
        n = N.new('ShaderNodeMath'); n.operation = op; n.use_clamp = clamp; put(n.inputs[0], a); put(n.inputs[1], b)
        if c_ is not None: put(n.inputs[2], c_)
        return n.outputs[0]
    def rng_(x, a, b, c_, d):
        n = N.new('ShaderNodeMapRange'); put(n.inputs[0], x); [put(n.inputs[i + 1], v) for i, v in enumerate((a, b, c_, d))]; return n.outputs[0]
    def pn(sc, det=3, dist=0):
        n = N.new('ShaderNodeTexNoise'); L.new(co, n.inputs['Vector']); n.inputs['Scale'].default_value = sc; n.inputs['Detail'].default_value = det; n.inputs['Distortion'].default_value = dist; return n.outputs[0]
    skin = sss > 0; slot = _slot(name, tex) if photo else None; has = slot and photolib.have(slot, 'diff'); big = {'rock': .012, 'ridge': .004}.get(slot, 1)
    grime = tx('noise', .22 * big if has or not skin else 1.1); micro = tx('noise', (2.3 if not skin else 5) * max(big, .1)); H = None; r = rough; cur = None
    if has:
        sc = 1 / photolib.SETS[slot][1]; ph = tx(_photo(slot, 'diff'), sc); mean = _mean(slot); t = tuple(min(6, a / max(.01, b)) for a, b in zip(col, mean)) if metal or slot in ('cloth', 'leather', 'linen', 'rock', 'ridge', 'paver', 'stone', 'thatch', 'slate', 'wood') else tuple(min(3, .45 + .55 * a / max(.01, b)) for a, b in zip(col, mean))
        cur = mix(1., ph, (*t, 1), 'MULTIPLY')
        if metal: cur = mix(.55, c, cur)
        rm = tx(_photo(slot, 'rough'), sc); r = rng_(rm, 0, 1, rough - .22, rough + .22) if metal else M('MAXIMUM', rm, .42)
        H = (tx(_photo(slot, 'disp'), sc), bump if not metal else .25, photolib.SETS[slot][1] * (.022 if not metal else .004))
    if tex and (not has or tex in ('knit', 'scroll')) and not (has and tex == 'knit' and slot == 'cloth'):
        h = tx(tex, scale); H = (h, min(1, bump * 1.6), bump * .12 / max(scale, .05) * 1.2); cur = mix(h, cur and mix(1., cur, (.45, .45, .45, 1), 'MULTIPLY') or (*(col2 or tuple(x * dark for x in col)), 1), cur or c)
    if skin:      # blotches, freckles, pores
        def ch(im, sc):
            q = N.new('ShaderNodeSeparateColor'); L.new(tx(im, sc), q.inputs[0]); return q.outputs
        big_, fine = ch('skin', .9), ch('skin', 2.1)      # R blotches, G freckles, B pores + fine lines
        cur = mix(rng_(big_[0], .32, .72, 0, .85), c, (min(1, col[0] * 1.04), col[1] * .66, col[2] * .60, 1)); cur = mix(M('MULTIPLY', big_[1], .5), cur, (col[0] * .50, col[1] * .33, col[2] * .26, 1)); r = rng_(fine[0], .3, .7, rough - .09, rough + .13); H = (fine[2], .6, .006)
        p.subsurface_method = 'RANDOM_WALK'; p.inputs['Subsurface Weight'].default_value = 1; p.inputs['Subsurface Radius'].default_value = (1., .36, .18); p.inputs['Subsurface Scale'].default_value = sss * .16; p.inputs['Specular IOR Level'].default_value = .42
    else:
        cur = mix(rng_(grime, .30, .72, .55 * wear, 0), cur or c, tuple(x * .30 for x in col) + (1,)) if not emit else cur or c
        if noisy: cur = mix(grime, cur, tuple(x * .45 for x in col) + (1,))
        r = M('ADD', r, rng_(micro, .25, .75, -.10, .14), clamp=True)
        if metal:       # bare bright edges, dull hollows
            g = N.new('ShaderNodeNewGeometry').outputs['Pointiness']; e = M('MULTIPLY', rng_(g, .505, .56, 0, 1), rng_(micro, .35, .6, .2, 1)); k = rng_(g, .40, .49, 1, 0); cur = mix(e, cur, tuple(min(1, x * 1.9 + .06) for x in col) + (1,)); cur = mix(k, cur, tuple(x * .18 for x in col) + (1,)); r = M('ADD', M('SUBTRACT', r, M('MULTIPLY', e, .12)), M('MULTIPLY', k, .25), clamp=True); p.inputs['Metallic'].default_value = metal
    if moss and not (has and slot in ('ridge',)):
        g, s, q = N.new('ShaderNodeNewGeometry'), N.new('ShaderNodeSeparateXYZ'), N.new('ShaderNodeMapRange'); L.new(g.outputs['Normal'], s.inputs[0]); L.new(s.outputs[2], q.inputs[0]); q.inputs[1].default_value = .35; q.inputs[2].default_value = .85; cur = mix(M('MULTIPLY', q.outputs[0], rng_(grime, .35, .6, .15, .85)), cur or c, (*moss, 1))
    nrm = None
    for h, st, ds in ([(micro, .22 if not skin else .05, .004 if big == 1 else .15)] if not emit else []) + ([H] if H else []):
        b = N.new('ShaderNodeBump'); b.inputs['Strength'].default_value = min(1, st); b.inputs['Distance'].default_value = ds; L.new(h, b.inputs['Height'])
        if nrm: L.new(nrm, b.inputs['Normal'])
        nrm = b.outputs[0]
    if nrm: L.new(nrm, p.inputs['Normal'])
    if cur: put(p.inputs['Base Color'], cur)
    put(p.inputs['Roughness'], r)
    return _finish(m, p, fog)

def _finish(m, p, fog=True):
    N, L = m.node_tree.nodes, m.node_tree.links; out = next(n for n in N if n.type == 'OUTPUT_MATERIAL')
    if fog: f = N.new('ShaderNodeGroup'); f.node_tree = _fog(); L.new(p.outputs[0], f.inputs[0]); L.new(f.outputs[0], out.inputs[0])
    else: L.new(p.outputs[0], out.inputs[0])
    return m
def _new(name):
    m = _m[name] = bpy.data.materials.new(name)
    if m.node_tree is None: m.use_nodes = True
    m.node_tree.nodes.clear(); m.node_tree.nodes.new('ShaderNodeOutputMaterial'); return m, m.node_tree.nodes, m.node_tree.links

def hair(name, col, rough=.34, vary=.45):
    """Hair fibre: light goes through and around each strand; root-to-tip and strand-to-strand colour change."""
    if name in _m: return _m[name]
    m, N, L = _new(name); p, i = N.new('ShaderNodeBsdfHairPrincipled'), N.new('ShaderNodeHairInfo'); p.parametrization = 'COLOR'; p.inputs['Roughness'].default_value = rough; p.inputs['Radial Roughness'].default_value = .45; p.inputs['Coat'].default_value = .0
    a = N.new('ShaderNodeMix'); a.data_type = 'RGBA'; L.new(i.outputs['Random'], a.inputs[0]); a.inputs[6].default_value = (*[x * (1 - vary) for x in col], 1); a.inputs[7].default_value = (*[min(1, x * (1 + vary * .55) + .012) for x in col], 1); L.new(a.outputs[2], p.inputs['Color']); return _finish(m, p)

def fibre(name, col, trans=.3):
    """Wool, grass, fur: soft fibre, a little light shines through."""
    if name in _m: return _m[name]
    m, N, L = _new(name); d, t, x, i, a = N.new('ShaderNodeBsdfDiffuse'), N.new('ShaderNodeBsdfTranslucent'), N.new('ShaderNodeMixShader'), N.new('ShaderNodeHairInfo'), N.new('ShaderNodeMix'); a.data_type = 'RGBA'; L.new(i.outputs['Random'], a.inputs[0])
    a.inputs[6].default_value = (*[q * .62 for q in col], 1); a.inputs[7].default_value = (*[min(1, q * 1.3) for q in col], 1); L.new(a.outputs[2], d.inputs[0]); L.new(a.outputs[2], t.inputs[0]); x.inputs[0].default_value = trans; L.new(d.outputs[0], x.inputs[1]); L.new(t.outputs[0], x.inputs[2]); return _finish(m, x)

def cornea():
    """Wet clear front of the eye: only the reflection, so real lights make the highlight."""
    if 'cornea' in _m: return _m['cornea']
    m, N, L = _new('cornea'); t, g, x, f = N.new('ShaderNodeBsdfTransparent'), N.new('ShaderNodeBsdfGlossy'), N.new('ShaderNodeMixShader'), N.new('ShaderNodeFresnel'); f.inputs[0].default_value = 1.38; g.inputs['Roughness'].default_value = .04; L.new(f.outputs[0], x.inputs[0]); L.new(t.outputs[0], x.inputs[1]); L.new(g.outputs[0], x.inputs[2]); return _finish(m, x, False)

def iris(name, col, q, shine=0):
    """Iris with radial fibres, dark outer ring and a lighter middle. q = diameter, disc in the object's XZ plane."""
    if name in _m: return _m[name]
    m, N, L = _new(name); p = N.new('ShaderNodeBsdfPrincipled'); p.inputs['Roughness'].default_value = .35; co, mp, im = N.new('ShaderNodeTexCoord'), N.new('ShaderNodeMapping'), N.new('ShaderNodeTexImage'); im.image = img('iris'); im.extension = 'EXTEND'
    mp.inputs['Rotation'].default_value = (-1.5708, 0, 0); mp.inputs['Location'].default_value = (.5, .5, 0); mp.inputs['Scale'].default_value = (1 / q,) * 3; L.new(co.outputs['Object'], mp.inputs[0]); L.new(mp.outputs[0], im.inputs[0])
    x = N.new('ShaderNodeMix'); x.data_type = 'RGBA'; L.new(im.outputs[0], x.inputs[0]); x.inputs[6].default_value = (*[c * .12 for c in col], 1); x.inputs[7].default_value = (*[min(1, c * 1.9 + .05) for c in col], 1); L.new(x.outputs[2], p.inputs['Base Color']); L.new(x.outputs[2], p.inputs['Emission Color']); p.inputs['Emission Strength'].default_value = shine; return _finish(m, p)

def smoke(name, col, dens=.55):
    """Dust cloud: thick in the middle, fading to nothing at the rim, lit by the scene."""
    if name in _m: return _m[name]
    m, N, L = _new(name); lw, n, q, a, d, t, x = (N.new('ShaderNode' + k) for k in ('LayerWeight', 'TexNoise', 'Math', 'Math', 'BsdfDiffuse', 'BsdfTransparent', 'MixShader')); co = N.new('ShaderNodeTexCoord'); L.new(co.outputs['Object'], n.inputs['Vector']); n.inputs['Scale'].default_value = 3.2; n.inputs['Detail'].default_value = 5
    lw.inputs[0].default_value = .5; i = N.new('ShaderNodeMath'); i.operation = 'SUBTRACT'; i.inputs[0].default_value = 1; L.new(lw.outputs['Facing'], i.inputs[1]); q.operation = 'POWER'; L.new(i.outputs[0], q.inputs[0]); q.inputs[1].default_value = 2.4; a.operation = 'MULTIPLY'; L.new(q.outputs[0], a.inputs[0])
    r = N.new('ShaderNodeMapRange'); L.new(n.outputs[0], r.inputs[0]); r.inputs[1].default_value = .35; r.inputs[2].default_value = .65; r.inputs[4].default_value = dens; L.new(r.outputs[0], a.inputs[1]); d.inputs[0].default_value = (*col, 1); L.new(a.outputs[0], x.inputs[0]); L.new(t.outputs[0], x.inputs[1]); L.new(d.outputs[0], x.inputs[2]); return _finish(m, x, False)

def air(dens):
    """Real volumetric mist: light rays and depth between things."""
    m, N, L = _new('air'); v = N.new('ShaderNodeVolumeScatter'); v.inputs['Color'].default_value = (.93, .96, 1, 1); v.inputs['Density'].default_value = dens; v.inputs['Anisotropy'].default_value = .55; L.new(v.outputs[0], next(n for n in N if n.type == 'OUTPUT_MATERIAL').inputs['Volume']); return m

def _photo(slot, k):
    key = f'{slot}_{k}'
    if key not in _img:
        _img[key] = bpy.data.images.load(photolib.have(slot, k))
        if k != 'diff': _img[key].colorspace_settings.name = 'Non-Color'
    return _img[key]
def _mean(slot):
    import cv2
    a = cv2.resize(cv2.imread(photolib.have(slot, 'diff')), (64, 64), interpolation=cv2.INTER_AREA)[..., ::-1] / 255.; return tuple((a ** 2.2).mean((0, 1)))

def glow(name, col, e): 
    """Pure emission with fog-free look (magic, fire, windows)."""
    if name in _m: return _m[name]
    m = _m[name] = bpy.data.materials.new(name)
    if m.node_tree is None: m.use_nodes = True
    N, L = m.node_tree.nodes, m.node_tree.links; N.clear(); o, q = N.new('ShaderNodeOutputMaterial'), N.new('ShaderNodeEmission')
    q.inputs[0].default_value = (*col, 1); q.inputs[1].default_value = e; L.new(q.outputs[0], o.inputs[0]); return m
def reset(): _m.clear(); _img.clear(); FOG.clear()
