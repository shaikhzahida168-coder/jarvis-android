"""python stills.py <engine> <clip> <out.jpg> [segs|all] [n per seg]: bakes the beats and renders a few small frames of each, 4 at a time."""
import importlib.util, json, os, subprocess, sys
from concurrent.futures import ThreadPoolExecutor
from PIL import Image, ImageDraw
R, clip, out = sys.argv[1:4]; n = int(sys.argv[5]) if len(sys.argv) > 5 else 4
B = R + "/bounce"; sys.path[:0] = [B + "/core", B + "/moves", B + "/tools"]; import anim
sp = importlib.util.spec_from_file_location("story", clip + "/story.py"); st = importlib.util.module_from_spec(sp); sp.loader.exec_module(st)
segs = list(range(len(st.SEGMENTS))) if len(sys.argv) < 5 or sys.argv[4] == "all" else [int(x) for x in sys.argv[4].split(",")]
T = out + ".d"; os.makedirs(T, exist_ok=True)
def job(i):
    d = st.build(i).bake(24); p = "%s/%d.json" % (T, i); anim.save(d, p); N = len(d["frames"])
    fs = [max(1, min(N, round(1 + (N - 1) * (k + .5) / n))) for k in range(n)]
    return i, p, fs
def run(j):
    i, p, fs = j; od = "%s/s%d" % (T, i); os.makedirs(od, exist_ok=True)
    for f in os.listdir(od): os.remove(od + "/" + f)
    r = subprocess.run(["xvfb-run", "-a", os.environ["BLENDER"], "-b", "--python", B + "/render/blender_render.py", "--", p, od, "--res", "360x640", "--samples", "3", "--blur", "0"],
                       env=dict(os.environ, STILLS=",".join(map(str, fs)), NO_HOLES="1"), capture_output=True, text=True)
    if "RENDERED" not in r.stdout: print("seg", i, r.stdout[-600:], r.stderr[-1500:])
jobs = [job(i) for i in segs]
with ThreadPoolExecutor(4) as ex: list(ex.map(run, jobs))
w, h = 252, 448; S = Image.new("RGB", (w * n * (2 if len(jobs) > 1 else 1), h * ((len(jobs) + 1) // 2)))
for k, (i, p, fs) in enumerate(jobs):
    for q, f in enumerate(fs):
        fp = "%s/s%d/%04d.png" % (T, i, f)
        if os.path.exists(fp):
            im = Image.open(fp).convert("RGB").resize((w, h)); ImageDraw.Draw(im).text((6, 6), "b%d f%d" % (i, f), fill=(255, 255, 0)); S.paste(im, ((q + (k % 2) * n) * w, (k // 2) * h))
S.save(out, quality=88)
