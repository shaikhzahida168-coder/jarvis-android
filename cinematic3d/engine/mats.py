"""Materials. Every material carries distance+height fog, so atmosphere costs no render time."""
import bpy
from . import textures
_m = {}; _img = {}; FOG = {}

def img(n):
    if n not in _img:
        _img[n] = bpy.data.images.load(f'{textures.ensure()}/{n}.png')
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
    D, H, G = (N.new('ShaderNodeValue') for _ in range(3)); D.outputs[0].default_value = 150; H.outputs[0].default_value = 2.2; G.outputs[0].default_value = 34
    dist = cam.outputs['View Distance']
    far = M('SUBTRACT', 1, M('EXPONENT', M('DIVIDE', M('MULTIPLY', dist, -1), D.outputs[0])))
    low = M('MULTIPLY', M('SUBTRACT', 1, M('EXPONENT', M('DIVIDE', M('MULTIPLY', dist, -1), G.outputs[0]))), M('EXPONENT', M('DIVIDE', M('MULTIPLY', M('MAXIMUM', sep.outputs[2], 0), -1), H.outputs[0])))
    fac = M('MULTIPLY', M('MAXIMUM', far, low), lp.outputs['Is Camera Ray'])
    em = N.new('ShaderNodeEmission'); em.inputs[0].default_value = (.215, .285, .38, 1); em.inputs[1].default_value = 1
    mx = N.new('ShaderNodeMixShader'); L.new(fac, mx.inputs[0]); L.new(i.outputs[0], mx.inputs[1]); L.new(em.outputs[0], mx.inputs[2]); L.new(mx.outputs[0], o.inputs[0])
    FOG.update(dist=D.outputs[0], height=H.outputs[0], ground=G.outputs[0], color=em.inputs[0]); return g

def mat(name, col=(.5, .5, .5), rough=.6, metal=0, tex=None, scale=3, bump=.3, dark=.55, emit=0, col2=None, sss=0, sheen=0, moss=None, fog=True, coat=0, alpha=None, noisy=0):
    if name in _m: return _m[name]
    m = _m[name] = bpy.data.materials.new(name)
    if m.node_tree is None: m.use_nodes = True
    N, L = m.node_tree.nodes, m.node_tree.links; N.clear()
    out, p = N.new('ShaderNodeOutputMaterial'), N.new('ShaderNodeBsdfPrincipled'); c = (*col, 1)
    p.inputs['Base Color'].default_value = c; p.inputs['Roughness'].default_value = rough; p.inputs['Metallic'].default_value = metal
    p.inputs['Coat Weight'].default_value = coat; p.inputs['Sheen Weight'].default_value = sheen
    if sss: p.inputs['Subsurface Weight'].default_value = sss; p.inputs['Subsurface Radius'].default_value = (.06, .025, .015); p.inputs['Subsurface Scale'].default_value = .5
    if emit: p.inputs['Emission Color'].default_value = c; p.inputs['Emission Strength'].default_value = emit
    if alpha is not None: p.inputs['Alpha'].default_value = alpha
    cur = None
    def tx(n, sc):
        co, mp, t = N.new('ShaderNodeTexCoord'), N.new('ShaderNodeMapping'), N.new('ShaderNodeTexImage')
        mp.inputs['Scale'].default_value = (sc,) * 3; t.image = img(n); t.projection = 'BOX'; t.projection_blend = .25
        L.new(co.outputs['Object'], mp.inputs[0]); L.new(mp.outputs[0], t.inputs[0]); return t.outputs[0]
    def mix(f, a, b):
        x = N.new('ShaderNodeMix'); x.data_type = 'RGBA'; L.new(f, x.inputs[0])
        for s, q in ((x.inputs[6], a), (x.inputs[7], b)):
            if isinstance(q, tuple): s.default_value = q
            else: L.new(q, s)
        return x.outputs[2]
    if tex:
        h = tx(tex, scale); b = N.new('ShaderNodeBump'); b.inputs['Strength'].default_value = min(1, bump * 2); b.inputs['Distance'].default_value = bump * .12 / max(scale, .05) * 1.2
        L.new(h, b.inputs['Height']); L.new(b.outputs[0], p.inputs['Normal'])
        cur = mix(h, (*(col2 or tuple(x * dark for x in col)), 1), c)
    if noisy:
        nn = tx('noise', .35 if noisy == True else noisy); cur = mix(nn, cur or c, tuple(x * .45 for x in col) + (1,))
    if moss:
        g, s, r = N.new('ShaderNodeNewGeometry'), N.new('ShaderNodeSeparateXYZ'), N.new('ShaderNodeMapRange'); L.new(g.outputs['Normal'], s.inputs[0]); L.new(s.outputs[2], r.inputs[0])
        r.inputs[1].default_value = .35; r.inputs[2].default_value = .8; cur = mix(r.outputs[0], cur or c, (*moss, 1))
    if cur: L.new(cur, p.inputs['Base Color'])
    if fog:
        f = N.new('ShaderNodeGroup'); f.node_tree = _fog(); L.new(p.outputs[0], f.inputs[0]); L.new(f.outputs[0], out.inputs[0])
    else: L.new(p.outputs[0], out.inputs[0])
    return m

def glow(name, col, e): 
    """Pure emission with fog-free look (magic, fire, windows)."""
    if name in _m: return _m[name]
    m = _m[name] = bpy.data.materials.new(name)
    if m.node_tree is None: m.use_nodes = True
    N, L = m.node_tree.nodes, m.node_tree.links; N.clear(); o, q = N.new('ShaderNodeOutputMaterial'), N.new('ShaderNodeEmission')
    q.inputs[0].default_value = (*col, 1); q.inputs[1].default_value = e; L.new(q.outputs[0], o.inputs[0]); return m
def reset(): _m.clear(); _img.clear(); FOG.clear()
