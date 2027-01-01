"""Quality report, following the 'roblox-in-this-town' skill (pipeline section 9)."""
import subprocess, json, re
import numpy as np, cv2
from .director import Timeline
def report(mp4, story):
    tl = Timeline(story); p = json.loads(subprocess.run(['ffprobe', '-v', 'error', '-show_streams', '-show_format', '-of', 'json', mp4], capture_output=True, text=True).stdout); v = next(s for s in p['streams'] if s['codec_type'] == 'video')
    c = cv2.VideoCapture(mp4); F = []
    while True:
        ok, im = c.read()
        if not ok: break
        F.append(cv2.resize(im, (108, 192), interpolation=cv2.INTER_AREA).astype(np.float32))
    F = np.array(F); mx = F.max(3); sat = np.mean((mx - F.min(3)) / np.maximum(mx, 1)); d = np.abs(np.diff(F, axis=0)).mean((1, 2, 3)); cuts = {s['f0'] for s in tl.shots}; e = subprocess.run(['ffmpeg', '-i', mp4, '-af', 'ebur128=peak=true,silencedetect=n=-45dB:d=0.4', '-vn', '-f', 'null', '-'], capture_output=True, text=True).stderr
    jump = [i + 1 for i in range(1, len(d) - 1) if d[i] > 22 and d[i] > 3 * max(d[i - 1], d[i + 1], 1) and not any(abs(i + 1 - q) <= 1 for q in cuts)]
    sp = sum(l['len'] for l in tl.st['lines']); L = sorted(s['d'] for s in tl.shots)
    for k, x in (('size', f"{v['width']}x{v['height']} @ {v['r_frame_rate']} {v['codec_name']}, {float(p['format']['duration']):.1f}s, {int(p['format']['size']) / 1e6:.1f} MB"), ('frames', f'{len(F)} (plan {tl.frames})'), ('shots', f'{len(L)}, median {L[len(L) // 2]:.2f}s, first cut {tl.shots[1]["t0"] if len(L) > 1 else 0:.2f}s'), ('frozen frames', int((d < .12).sum())), ('black frames', int((F.mean((1, 2, 3)) < 8).sum())), ('unplanned jumps', jump or 'none'), ('saturation', f'{sat:.2f}'), ('brightness', f'{F.mean() / 255:.2f}'), ('speech share', f'{sp / tl.dur:.0%}'), ('loudness', re.findall(r'I:\s+(-?[\d.]+) LUFS', e)[-1] + ' LUFS, peak ' + re.findall(r'Peak:\s+(-?[\d.]+) dBFS', e)[-1] + ' dB'), ('silences', len(re.findall('silence_start', e)))): print(f'  {k:16} {x}')
