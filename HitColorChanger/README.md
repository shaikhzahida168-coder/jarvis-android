# Hit Color Changer

A small, separate Android app that recolours the yellow "hit effect" smoke in shooter games
(e.g. BGMI) to blue — or any colour you pick — while you play.

**It does not touch the game.** No game files, no game memory, no root. It works like a
screen recorder plus a see-through layer:

1. The screen is captured (Android's normal screen-share permission), at half resolution.
2. Pale yellow/cream pixels in the middle of the screen are detected.
3. Those pixels are painted in your colour on a transparent overlay. Touches go straight
   through the overlay to the game.

## Install
Download `HitColorChanger.apk` from the **Releases** page of this repo
(`hit-color-changer-latest`), open it on your phone and allow "Install unknown apps".

## Use
1. Pick a colour (Bright blue is the default).
2. Tap **Start** → allow *Display over other apps* → allow screen sharing
   (*Entire screen*, or the game only).
3. Open the game. Stop from the notification or the app.

Tip: open one of your recorded clips in the gallery to test before playing.

## Settings
- **Sensitivity** – higher recolours more of the smoke; lower if other yellow things change.
- **Detection area** – only the centre of the screen is checked, so yellow buttons and text
  at the edges are left alone.
- **Show detection area box** – draws a dashed box so you can see what is checked.
- **Bright crosshair** – an extra neon crosshair (dot, cross, cross + dot, circle + dot) in the
  middle of the screen. Works on its own: untick "Recolour" and no screen sharing is needed.

## Limits
- The overlay may lag the game by a frame or two.
- Android only lets touches pass through overlays that are at most 80% opaque, so a faint
  trace of the original colour still shows through.
- Anything pale-yellow inside the area (sand, lights) can also turn blue; use the sliders.

## Build
CI builds it automatically (`.github/workflows/hit-color-changer.yml`). Locally:
`gradle assembleRelease` with Android SDK 34 installed.
