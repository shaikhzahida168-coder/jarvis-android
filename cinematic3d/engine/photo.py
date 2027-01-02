"""Photo-scanned materials and HDR skies from Poly Haven (CC0, free, no key). Downloaded once into assets/pbr (not in git).
  python3 -m engine.photo      fetch everything that is missing
Without them the engine still runs on its own procedural maps (engine/textures.py)."""
import os, sys, urllib.request, subprocess
from concurrent.futures import ThreadPoolExecutor
DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', 'assets', 'pbr')); URL = 'https://dl.polyhaven.org/file/ph-assets'
# slot: (Poly Haven id, width of one tile in metres)
SETS = dict(stone=('rock_boulder_dry', 1.9), paver=('rock_surface', 1.5), base=('medieval_blocks_03', 2.6), wall=('worn_plaster_wall', 2.4), timber=('weathered_brown_planks', 1.5), wood=('rough_wood', 1.2), thatch=('thatch_roof_angled', 2.6),
  slate=('roof_slates_02', 2.4), grass=('leafy_grass', 2.6), dirt=('brown_mud_leaves_01', 2.2), rock=('rock_face_03', 16.), ridge=('cliff_side', 70.), rust=('rust_coarse_01', 1.1), leather=('brown_leather', .45), cloth=('poly_wool_herringbone', .35), bark=('bark_brown_02', 1.2), linen=('cotton_jersey', .3))
MAPS = {'diff': ('diff', 'jpg'), 'rough': ('rough', 'jpg'), 'disp': ('disp', 'png')}; ALT = {'diff': ['diff', 'albedo', 'col_1', 'col_01', 'diffuse']}
SKY = 'industrial_sunset_puresky'; SKY_TURN = 171.3      # degrees: puts the glow in the clouds where our sun lamp is
def have(slot, m):
    if slot not in SETS: return None
    p = f'{DIR}/{SETS[slot][0]}_{m}.' + MAPS[m][1]; return p if os.path.exists(p) else None
def sky(): p = f'{DIR}/{SKY}.hdr'; return p if os.path.exists(p) else None
def _get(url, p):
    r = subprocess.run(['curl', '-sSfL', '-m', '180', '-o', p + '.part', url], capture_output=True, text=True)
    if r.returncode: return r.stderr.strip()[-160:]
    os.replace(p + '.part', p)
def fetch(res='1k', skyres='2k'):
    os.makedirs(DIR, exist_ok=True); jobs = []
    for s, (i, _) in SETS.items():
        for m, (suf, ext) in MAPS.items():
            if not have(s, m): jobs.append((f'{DIR}/{i}_{m}.{ext}', [f'{URL}/Textures/{ext}/{res}/{i}/{i}_{a}_{res}.{ext}' for a in ALT.get(m, [suf])]))
    if not sky(): jobs.append((f'{DIR}/{SKY}.hdr', [f'{URL}/HDRIs/hdr/{skyres}/{SKY}_{skyres}.hdr']))
    def go(j):
        for u in j[1]:
            e = _get(u, j[0])
            if e is None: return None
        return f'{os.path.basename(j[0])}: {e}'
    new = not sky()
    with ThreadPoolExecutor(6) as ex: bad = [e for e in ex.map(go, jobs) if e]
    if new and sky():      # the sun disc is our own lamp (sharper, noise free): cap it in the picture
        import cv2, numpy as np
        cv2.imwrite(sky(), np.minimum(cv2.imread(sky(), -1), 12.))
    print(f'{len(jobs) - len(bad)} of {len(jobs)} maps fetched'); [print('  missing', b) for b in bad]; return not bad
if __name__ == '__main__': sys.exit(0 if fetch() else 1)
