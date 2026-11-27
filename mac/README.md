# J.A.R.V.I.S. for macOS

A voice assistant for your MacBook: a full-screen glowing orb and particle swarm, a wake word ("Jarvis…"), spoken replies, and the ability to control your Mac and **build whole websites/apps on request**, which it opens in your browser when they're done.

Its "brain" is Claude (`claude-opus-5-5`), called through the Anthropic API.

## Setup (one time)

1. Install Node.js 18+ (`brew install node`, or from nodejs.org).
2. Get an Anthropic API key at https://platform.claude.com.
3. In this folder:
   ```bash
   cp .env.example .env      # then put your key in .env
   npm install
   ```

## Run it hands-free (recommended)

```bash
./install-autostart.sh
```

From now on, every time you log in, Jarvis starts by itself. It opens its full-screen window, switches the mic on (no "Allow" click; it uses its own Chrome profile with the mic pre-approved), and says "Jarvis online". You never need to touch the keyboard. To remove it: `./install-autostart.sh --remove`.

To run it just once instead, double-click **`Jarvis.command`** (or `npm start`).

### One-time macOS permissions
The first time Jarvis types, clicks menus, controls an app or looks at the screen, macOS asks you to approve it. This is Apple's security rule, and no app can skip it. Approve each one once and they stay approved:
- **Accessibility** (typing, key presses, menu clicks): System Settings → Privacy & Security → Accessibility → turn on **node** (or Terminal, if you started it from Terminal).
- **Automation** (controlling Spotify, Music, Notes, Finder…): click **OK** on each "node wants to control…" pop-up.
- **Screen Recording** (so Jarvis can see the screen): System Settings → Privacy & Security → Screen Recording → turn on **node**.

## Talking to it

| Say | What happens |
|---|---|
| **"Jarvis"** … then your command | Wakes it up and runs the command |
| **"Jarvis, open Spotify and play something chill"** | Wake word and command in one sentence |
| Just keep talking after it answers | It listens for about 8 seconds afterwards, so you don't have to repeat "Jarvis" |
| **"Stop"** (even mid-sentence) | Interrupts it |

### Things to try
- "Jarvis, open Safari, open a new tab and go to YouTube."
- "Jarvis, open Notes and write a note saying buy milk and eggs."
- "Jarvis, what's on my screen?"
- "Jarvis, pause the music." / "next song" / "what's playing?"
- "Jarvis, quit Spotify." / "which apps are open?"
- "Jarvis, turn on dark mode." / "set the volume to 30."
- "Jarvis, build me a food delivery app with restaurants, a cart and checkout."

Before anything that can't be undone (sending messages or emails, deleting files, buying things), Jarvis says what it's about to do and waits for your "yes".

Projects it builds are saved to `~/Jarvis/projects/`.

## How it works

- `server.mjs` is a small local Node server. It sends what you said to Claude along with tools for the Mac: open/quit/list apps, open URLs, music control, volume, typing, key presses, menu clicks, any AppleScript, screenshots (`look_at_screen`), system status and `build_website`. It runs whatever tools Claude picks, streams live progress to the UI, and speaks the replies with macOS `say`.
- `install-autostart.sh` installs a macOS LaunchAgent so the server runs at login. The server then opens the Jarvis window by itself.
- `public/index.html` is the interface: the canvas-drawn orb and swarm, the agent log, and always-on speech recognition (Web Speech API).
- `build_website` asks Claude to write one complete, self-contained `index.html`, shows the "swarm" progress while it writes, saves the file and opens it.

## Settings (`.env`)

| Variable | Default | |
|---|---|---|
| `ANTHROPIC_API_KEY` | (required) | Your API key |
| `JARVIS_USER_NAME` | `sir` | What Jarvis calls you |
| `JARVIS_MODEL` | `claude-opus-5-5` | Claude model |
| `JARVIS_PORT` | `7777` | Local port |
| `JARVIS_PROJECTS_DIR` | `~/Jarvis/projects` | Where builds are saved |
| `JARVIS_VOICE` | Daniel (British) | Any voice from `say -v '?'` |

Notes: Jarvis needs Google Chrome installed (for always-on speech recognition, which needs internet). Keep the Jarvis window open; it can sit behind other apps and keep listening. Each build makes a long Claude call, so it costs more API usage than a chat reply.
