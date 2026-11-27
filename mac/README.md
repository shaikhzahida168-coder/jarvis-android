# J.A.R.V.I.S. for macOS (100% free)

A hands-free voice assistant for your MacBook: a full-screen glowing orb and particle swarm, the wake word "Jarvis", spoken replies, control of your apps, and **websites/apps built on request**. It starts by itself when you log in.

Everything is free:

| Part | What does it | Cost |
|---|---|---|
| Brain | **Groq** free plan (`gpt-oss-120b`, plus `qwen3.8-27b` for looking at the screen), or **Ollama** on your own Mac | Free |
| Hearing | Chrome's built-in speech recognition | Free |
| Voice | macOS's built-in `say` voice (British "Daniel") | Free |
| App control | macOS AppleScript | Free |

---

## Setup, step by step (about 15 minutes, one time only)

### 1. Install two free programs
- **Google Chrome:** https://google.com/chrome
- **Node.js:** https://nodejs.org. Click the big **LTS** button, open the downloaded `.pkg` and click Continue through the installer.

### 2. Get a free Groq key (Jarvis's brain)
1. Go to **https://console.groq.com** and sign up with Google or email. No credit card needed.
2. Click **API Keys** → **Create API Key** and copy the key. It starts with `gsk_`.

### 3. Download Jarvis
Open **Terminal** (press `Cmd + Space`, type `Terminal`, press Enter). Paste this and press Enter:
```bash
cd ~ && git clone -b ccr-eb2c34cb-3ibjx2 https://github.com/shaikhzahida168-coder/jarvis-android.git
```
If a pop-up offers to install "command line developer tools", click **Install**. When it finishes, paste the line again.

### 4. Paste in your key
```bash
cd ~/jarvis-android/mac && cp .env.example .env && open -e .env
```
In the file that opens, replace `paste-your-free-groq-key-here` with your key. Save with `Cmd + S` and close the window.

### 5. Switch Jarvis on, permanently
```bash
bash install-autostart.sh
```
After a few seconds the orb window opens and Jarvis says **"Jarvis online. At your service, sir."** From now on it starts by itself every time you log in.

### 6. Approve macOS's permission pop-ups (once)
The first time Jarvis types, clicks or controls an app, macOS asks for permission. This is Apple's security rule. Approve each one once:
- **"node wants to control…"**: click **OK**.
- **Accessibility** (typing and key presses): System Settings → Privacy & Security → Accessibility → turn on **node**.
- **Screen Recording** (seeing the screen): System Settings → Privacy & Security → Screen Recording → turn on **node**.

If a command fails the first time, approve the permission and say it again.

---

## Talking to it

- Say **"Jarvis"**, wait for "Yes, sir?", then speak. Or all at once: "Jarvis, open Spotify."
- After it answers, just keep talking for about 8 seconds. You don't need to say "Jarvis" again.
- Say **"stop"** to interrupt it.
- Leave the Jarvis window open. It keeps listening even behind other apps.

Try:
- "Jarvis, open Safari, open a new tab and go to YouTube."
- "Jarvis, open Notes and write a note saying buy milk and eggs."
- "Jarvis, what's on my screen?"
- "Jarvis, pause the music." / "next song" / "what's playing?"
- "Jarvis, turn on dark mode." / "set the volume to 30."
- "Jarvis, build me a food delivery app with restaurants and a cart."

Before anything that can't be undone (sending messages or emails, deleting files, buying things), Jarvis asks "Shall I go ahead?" first. Websites it builds are saved in `~/Jarvis/projects/`.

### Free plan limits (Groq)
About 8,000 words' worth of AI work per minute and 1,000 requests a day. That's plenty for talking, but it means:
- Built websites are compact single pages (they take about 10 seconds).
- If you give many commands very quickly, Jarvis may pause for a few seconds and then continue by itself.

---

## Option: run the brain on your own Mac (offline, no account)

If your Mac has Apple Silicon (M1 or newer) and 16 GB of memory:
1. Install **Ollama** from https://ollama.com and open it.
2. In Terminal, run `ollama pull qwen3:8b && ollama pull qwen2.5vl:7b` (about 11 GB of downloads).
3. In your `.env`, change the provider line to `JARVIS_PROVIDER=ollama`.
4. Run `bash install-autostart.sh` again.

This is completely private and has no usage limits. It's slower and a little less clever than Groq.

---

## If something goes wrong

| Problem | Fix |
|---|---|
| No window appears | Run `tail ~/Jarvis/jarvis.log` in Terminal to see what's wrong |
| It says "free AI key isn't working" | Fix the key in `.env` (step 4), then run `bash install-autostart.sh` again |
| It doesn't hear you | Check you're online, and check the mic in System Settings → Sound → Input |
| You want to turn it off | `bash ~/jarvis-android/mac/install-autostart.sh --remove` |
| You want the latest version | `cd ~/jarvis-android && git pull`, then `bash mac/install-autostart.sh` |

## Settings (`.env`)

| Variable | Default | |
|---|---|---|
| `JARVIS_PROVIDER` | `groq` | `groq` or `ollama` |
| `GROQ_API_KEY` | (none) | Free key from console.groq.com |
| `JARVIS_USER_NAME` | `sir` | What Jarvis calls you |
| `JARVIS_VOICE` | Daniel | Any voice listed by `say -v '?'` |
| `JARVIS_MODEL` / `JARVIS_VISION_MODEL` | see above | Override the AI models |
| `JARVIS_PORT` | `7777` | Local port |

## How it works

- `server.mjs` is a small local Node server with no packages to install. It sends what you said to the free AI along with tools for the Mac: open, quit and list apps, open URLs, music control, volume, typing, key presses, menu clicks, any AppleScript, a screenshot reader, system status and the website builder. It runs whatever the AI picks and speaks the reply.
- `public/index.html` is the orb interface and the always-on listening.
- `install-autostart.sh` makes macOS start Jarvis at login.
