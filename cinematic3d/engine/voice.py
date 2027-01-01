"""Voices. Existing voice/<line id>.wav files are kept (own recording, ElevenLabs...). Missing ones are spoken by free local Kokoro."""
import os, urllib.request
import numpy as np, soundfile as sf
DIR = os.path.expanduser('~/.cache/kokoro/'); URL = 'https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/'; CAST = ['am_puck', 'bm_george', 'am_fenrir', 'af_heart', 'bm_lewis', 'am_michael']
def speak(story, folder):
    todo = [l for l in story['lines'] if not os.path.exists(f"{folder}/voice/{l['id']}.wav")]
    if not todo: return
    os.makedirs(DIR, exist_ok=True); os.makedirs(folder + '/voice', exist_ok=True)
    for f in ('kokoro-v1.0.onnx', 'voices-v1.0.bin'):
        if not os.path.exists(DIR + f): print('downloading', f); urllib.request.urlretrieve(URL + f, DIR + f + '.part'); os.replace(DIR + f + '.part', DIR + f)
    from kokoro_onnx import Kokoro
    k = Kokoro(DIR + 'kokoro-v1.0.onnx', DIR + 'voices-v1.0.bin'); who = ['narrator'] + [c for c in story['cast']]; order = ['am_puck', 'am_michael', 'am_fenrir', 'bm_george', 'af_heart', 'bm_lewis']
    for l in todo:
        v = story.get('voices', {}).get(l['who']) or order[who.index(l['who']) % len(order)]; a, sr = k.create(l['text'], voice=v, speed=1.25 if l['who'] == 'narrator' else 1.1, lang='en-us'); on = np.where(np.abs(a) > .01)[0]
        if len(on): a = a[max(0, on[0] - 400):on[-1] + 1200]
        sf.write(f"{folder}/voice/{l['id']}.wav", a, sr); print('voice', l['id'], v, '%.2fs' % (len(a) / sr))
