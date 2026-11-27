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

## Run

Double-click **`Jarvis.command`** in Finder, or:

```bash
set -a; . ./.env; set +a; npm start
```

It opens a full-screen Chrome window at http://localhost:7777. Allow microphone access once.

| Do this | What happens |
|---|---|
| Say **"Jarvis"**, then a command | Wakes it up and runs the command |
| Say **"Jarvis, open Spotify"** in one go | Same, in one sentence |
| Hold **Space** and talk | Push-to-talk, no wake word needed |
| Type in the box and press Enter | Text command |
| Press **F** | Full screen |

### Things to try
- "Jarvis, build me a food delivery app with restaurants, a cart and checkout."
- "Jarvis, make a portfolio website for a photographer."
- "Jarvis, open YouTube and search lo-fi music."
- "Jarvis, set the volume to 30."
- "Jarvis, how's my battery?"

Projects it builds are saved to `~/Jarvis/projects/`.

## How it works

- `server.mjs` is a small local Node server. It sends your request to Claude along with a set of tools (`open_app`, `open_url`, `set_volume`, `system_status`, `build_website`), runs whatever tools Claude picks, and streams live progress to the UI.
- `public/index.html` is the interface: the canvas-drawn orb and swarm, the agent log, speech recognition (Web Speech API) and the spoken voice (macOS "Daniel" British voice when available).
- `build_website` asks Claude to write one complete, self-contained `index.html`, shows the "swarm" progress while it writes, saves the file and opens it.

## Settings (`.env`)

| Variable | Default | |
|---|---|---|
| `ANTHROPIC_API_KEY` | (required) | Your API key |
| `JARVIS_USER_NAME` | `sir` | What Jarvis calls you |
| `JARVIS_MODEL` | `claude-opus-5-5` | Claude model |
| `JARVIS_PORT` | `7777` | Local port |
| `JARVIS_PROJECTS_DIR` | `~/Jarvis/projects` | Where builds are saved |

Notes: speech recognition works best in Chrome (it uses Google's speech service, so you need internet). Each build makes a long Claude call, so it costs more API usage than a chat reply.
