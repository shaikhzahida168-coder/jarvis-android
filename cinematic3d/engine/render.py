"""python3 -m engine.render <story dir> <out dir> [--stills id:sec,...|all] [--part i/n] [--res 720x1280] [--spp 12]"""
import sys, os, time, argparse
import bpy
def main():
    a = argparse.ArgumentParser(); a.add_argument('story'); a.add_argument('out'); a.add_argument('--stills'); a.add_argument('--part', default='0/1'); a.add_argument('--res', default='648x1152'); a.add_argument('--spp', type=int, default=4); a.add_argument('--threads', type=int, default=0); a.add_argument('--noblur', action='store_true'); a.add_argument('--shots'); a.add_argument('--step', type=int, default=1); a = a.parse_args()
    bpy.ops.wm.read_factory_settings(use_empty=True)
    from .director import Timeline, Director
    tl = Timeline(a.story); t0 = time.time(); d = Director(tl); print('built in %.1fs, %d frames, %.1fs film' % (time.time() - t0, tl.frames, tl.dur), flush=True); os.makedirs(a.out, exist_ok=True)
    s = bpy.context.scene; r = s.render; r.resolution_x, r.resolution_y = map(int, a.res.split('x')); r.engine = 'CYCLES'; c = s.cycles; c.samples = a.spp; c.use_adaptive_sampling = False; c.use_light_tree = False; s.cycles_curves.shape = 'RIBBONS'; s.cycles_curves.subdivisions = 2; c.use_fast_gi = True; c.fast_gi_method = 'REPLACE'; c.ao_bounces = c.ao_bounces_render = 2; s.world.light_settings.distance = 4;      # two real bounces, the rest from sky visibility
    c.use_denoising = True; c.use_denoising = True; c.denoiser = 'OPENIMAGEDENOISE'; c.denoising_prefilter = 'ACCURATE'; c.denoising_input_passes = 'RGB_ALBEDO_NORMAL'
    c.max_bounces = 5; c.diffuse_bounces = 3; c.glossy_bounces = 3; c.transmission_bounces = 5; c.volume_bounces = 0; c.transparent_max_bounces = 10; c.sample_clamp_indirect = 4; c.blur_glossy = .5; c.caustics_reflective = c.caustics_refractive = False; r.use_persistent_data = True; s.view_settings.look = 'AgX - Medium High Contrast'; s.view_settings.exposure = .25
    r.use_motion_blur = not a.noblur; r.motion_blur_shutter = .5; r.motion_blur_position = 'CENTER'      # 180 degree film shutter; the world is posed again at shutter open and close
    now = {}
    def shutter(sc, *_):
        if now: d.frame(max(now['sh']['f0'], min(now['sh']['f0'] + now['sh']['n'] - 1, sc.frame_current_final)), now['sh'])
    bpy.app.handlers.frame_change_pre.append(shutter)
    for m in bpy.data.materials:      # small glowing bits look bright but need not act as lamps
        if m.name not in ('flame', 'window'): m.cycles.emission_sampling = 'NONE'
    if a.threads: r.threads_mode = 'FIXED'; r.threads = a.threads
    r.image_settings.file_format = 'JPEG'; r.image_settings.quality = 95
    i, n = map(int, a.part.split('/'))
    if a.stills:
        fr = []
        for q in ([f"{x['id']}:{x['d'] * .6}" for x in tl.shots] if a.stills == 'all' else a.stills.split(',')):
            k, x = q.split(':'); sh = next(z for z in tl.shots if z['id'].startswith(k)); fr.append((sh['f0'] + min(sh['n'] - 1, int(float(x) * 24)), f'{k}_{float(x):.2f}'))
        fr = fr[i::n]
    else:
        fr = [(f, '%05d' % f) for f in range(0, tl.frames, a.step) if not a.shots or any(tl.at(f)['id'].startswith(z) for z in a.shots.split(','))]; fr = fr[i::n]
    for f, nm in fr:
        p = f'{a.out}/{nm}.jpg'
        if os.path.exists(p) and not a.stills: continue
        t1 = time.time(); now['sh'] = tl.at(f); s.frame_set(f); d.frame(f); c.seed = f; r.filepath = p + '.tmp.jpg'; bpy.ops.render.render(write_still=True); os.replace(p + '.tmp.jpg', p); print('frame', nm, '%.1fs' % (time.time() - t1), flush=True)
if __name__ == "__main__": main()
