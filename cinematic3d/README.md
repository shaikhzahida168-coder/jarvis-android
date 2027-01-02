# In This Town: cinematic 3D video machine

Script in, finished 9:16 Short out. Blender (Python), no paid tools, no Roblox Studio needed.

```
pip install -r requirements.txt        # Python 3.13, plus ffmpeg
python3 -m engine.photo                # once: free CC0 scanned textures and sky (Poly Haven, 56 MB)
python3 make.py all my_story script.txt
```

Look before the long render:

```
python3 make.py new    my_story script.txt    # scenes, characters, cameras, voices
python3 make.py stills my_story               # one picture per shot: out/my_story/stills.jpg
python3 make.py all    my_story --quick       # small draft film
python3 make.py render my_story               # final frames, continues where it stopped
python3 make.py film   my_story               # captions, music, sound, grade, MP4, quality report
python3 make.py render my_story --shots 04    # re-render one shot after a change (then film)
```

If a change alters a shot's length, delete `out/my_story/frames` first: later frames move.

## Script format
One line per sentence, `NAME: text`. The character named in the first narrator line is the calm, seated hero. See `stories/example_script.txt`.

Event shots go on their own line:
`[bell]` bell is struck, `[wake]` mountain opens its eyes, `[wind]` its yawn becomes a storm, `[fly]` army lifts off, `[fall]` army drops, `[sleep]` mountain lies down, `[range]` the mountain range opens its eyes.

## Your own music
Put the track at `stories/<name>/song.wav` and add to `story.json`:
`"song": {"file": "song.wav", "gain": 0.42, "cues": [["04", 0, "full", 4.48]]}` with full shot ids.
A cue is: shot id, seconds into the shot, mode (`full`, `under` = quiet, `low` = muffled, `intro`, `none` = silence), second of the song to start from (leave out to continue).
Song files are never committed. Only use tracks you may publish. Without the file the built-in music plays.

## How it works
| Step | File |
|---|---|
| Script to scenes (Groq free AI, built-in rules if offline; own key: `GROQ_API_KEY`) | `engine/planner.py` |
| Voices: any `stories/<name>/voice/<line id>.wav` you put there is used, the rest is free local Kokoro | `engine/voice.py` |
| Characters: one jointed rig; colours, hair, nightcap, beard, crown, armour, scale are options | `engine/characters.py` |
| Poses, expressions, walking, easing | `engine/anim.py` |
| Town, army, giants, wind, dust, light | `engine/world.py` |
| Shot plan, camera, lip sync, blinking | `engine/director.py` |
| Scanned stone, wood, leather, cloth, grass, sky light (CC0 Poly Haven) | `engine/photo.py` |
| Materials: skin with subsurface light, pores and freckles, worn metal, wet eyes, grime | `engine/mats.py`, `engine/textures.py` |
| Single hairs, beard, eyebrows, lashes, wool fuzz, grass | `engine/strands.py` |
| Gravity and collisions of the army (Bullet, cached in `assets/sim`) | `engine/physics.py` |
| Render (Cycles path tracing on CPU: bounced light, mist volume, depth of field, 180 degree motion blur) | `engine/render.py` |
| Music and effects, all synthesised, no vocals | `engine/sound.py` |
| Flicker removal (motion-aligned averaging of neighbour frames) | `engine/steady.py` |
| Captions, grade, bloom, loudness | `engine/assemble.py` |
| Quality report | `engine/check.py` |

`stories/<name>/story.json` is plain data: edit poses, faces, cameras or timing by hand. `stories/otto_bell/build_story.py` is a hand-directed example.

## Limits
- One place so far (`bell_town`). A new place is a new class in `engine/world.py`, added to `PLACES`.
- Frames render at 648x1152, 24 fps, 4 samples plus denoising, and are scaled to 1080x1920. About 13 s per frame on 4 CPU cores: a 45 s film takes about 4 hours. `--quick` gives a fast draft.
- Light is path traced for two bounces; further bounces are estimated from sky visibility to keep the time down.
- Materials, hair, light and physics aim at realism; the characters stay stylised block people.
- `"comic": true` in `story.json` brings back the drawn impact frames and coloured flashes.
- New actions beyond the pose list and the seven events need code.

## What came from the "roblox-in-this-town" skill
Used: voice is the clock, hero readable in frame 0, few places revisited, planted clues that pay off, one signature colour per character, pose holds with overshoot, lip sync from the voice, stills before render, -14 to -16 LUFS, quality report. Its renderer drives Roblox Studio (Windows/Mac only), so Blender replaces that part.
