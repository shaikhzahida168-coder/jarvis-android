#!/usr/bin/env python3
"""In This Town - cinematic 3D video machine.
  python3 make.py new  my_story script.txt   script -> scenes, cast, cameras (story.json) + voices
  python3 make.py stills my_story            one picture per shot  -> out/my_story/stills.jpg   (look before you render)
  python3 make.py render my_story            all frames, resumable (only missing frames are made)
  python3 make.py film   my_story            captions, grade, music, sfx -> out/my_story/my_story.mp4
  python3 make.py check  my_story            quality report
  python3 make.py all    my_story [script.txt]
Options: --quick (small draft)   --shots 04,05 (re-render only these)   --no-llm"""
import sys, os, json, subprocess, argparse, glob, shutil, time
ROOT = os.path.dirname(os.path.abspath(__file__)); os.chdir(ROOT); sys.path.insert(0, ROOT)
def workers(args, n, threads):
    ps = [subprocess.Popen([sys.executable, '-m', 'engine.render', *args, '--part', f'{i}/{n}', '--threads', str(threads)], stdout=subprocess.DEVNULL, stderr=open(f'/tmp/render_{os.getpid()}_{i}.log', 'w')) for i in range(n)]
    bad = [i for i, p in enumerate(ps) if p.wait()]
    if bad: sys.exit('render failed:\n' + open(f'/tmp/render_{os.getpid()}_{bad[0]}.log').read()[-1500:])
def main():
    a = argparse.ArgumentParser(usage=__doc__); a.add_argument('cmd', choices='new stills render film check all'.split()); a.add_argument('name'); a.add_argument('script', nargs='?'); a.add_argument('--quick', action='store_true'); a.add_argument('--shots'); a.add_argument('--no-llm', action='store_true'); a = a.parse_args()
    d = f'stories/{a.name}'; out = f'out/{a.name}'; fr = out + ('/draft' if a.quick else '/frames'); res, spp = ('360x640', 2) if a.quick else ('648x1152', 4); cores = os.cpu_count() or 2; mp4 = f"{out}/{a.name}{'_draft' if a.quick else ''}.mp4"; os.makedirs(out, exist_ok=True)
    if a.cmd == 'new' or (a.cmd == 'all' and a.script):
        if not a.script: sys.exit('give a script file')
        if os.path.exists(d + '/story.json'): sys.exit(f'{d} already exists - choose a new name (approved stories are never overwritten)')
        from engine.planner import plan
        os.makedirs(d, exist_ok=True); st = plan(open(a.script).read(), a.name, not a.no_llm); json.dump(st, open(d + '/story.json', 'w'), indent=1); print(len(st['shots']), 'shots,', len(st['cast']), 'characters ->', d + '/story.json')
    if a.cmd in ('stills', 'render', 'all'):
        from engine.photo import fetch
        if not fetch(): print('some photo textures are missing: built-in textures are used there')
    from engine.voice import speak
    speak(json.load(open(d + '/story.json')), d)
    if a.cmd in ('stills', 'all'):
        shutil.rmtree(out + '/stills', ignore_errors=True); workers([d, out + '/stills', '--stills', 'all', '--res', '360x640'], max(1, cores // 2), 2); n = len(glob.glob(out + '/stills/*.jpg')); subprocess.run(['ffmpeg', '-v', 'error', '-y', '-pattern_type', 'glob', '-i', out + '/stills/*.jpg', '-vf', f'scale=270:-1,tile=7x{-(-n // 7)}', '-frames:v', '1', '-update', '1', out + '/stills.jpg'], check=True); print(out + '/stills.jpg')
    if a.cmd in ('render', 'all'):
        t = time.time(); x = [d, fr, '--res', res, '--spp', str(spp)]
        if a.shots:
            from engine.director import Timeline
            for s in Timeline(d).shots:
                if any(s['id'].startswith(q) for q in a.shots.split(',')):
                    for f in range(s['f0'], s['f0'] + s['n']):
                        if os.path.exists(f'{fr}/{f:05d}.jpg'): os.remove(f'{fr}/{f:05d}.jpg')
            x += ['--shots', a.shots]
        workers(x, max(1, cores // 2), 2); print('rendered in %.0f min' % ((time.time() - t) / 60))
    if a.cmd in ('film', 'all'):
        subprocess.run([sys.executable, '-m', 'engine.steady', d, fr, fr + '_steady'], check=True); subprocess.run([sys.executable, '-m', 'engine.assemble', d, fr + '_steady', mp4], check=True)
    if a.cmd in ('check', 'film', 'all'):
        from engine.check import report
        report(mp4, d)
main()
