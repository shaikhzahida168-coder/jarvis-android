// J.A.R.V.I.S. for macOS
// A local server that gives the browser UI a brain (Claude), a voice (macOS `say`) and hands (macOS automation).
//   npm install && npm start      -> opens the Jarvis window, mic on, listening for "Jarvis"
//   ./install-autostart.sh        -> starts Jarvis automatically every time you log in

import http from "node:http";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { execFile, spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import Anthropic from "@anthropic-ai/sdk";

const here = path.dirname(fileURLToPath(import.meta.url));

// Load .env (so the login item needs no shell setup)
const envFile = path.join(here, ".env");
if (fs.existsSync(envFile)) {
  for (const line of fs.readFileSync(envFile, "utf8").split("\n")) {
    const m = line.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*?)\s*$/);
    if (m && !line.trim().startsWith("#") && process.env[m[1]] === undefined) process.env[m[1]] = m[2].replace(/^["']|["']$/g, "");
  }
}

const PORT = Number(process.env.JARVIS_PORT || 7777);
const MODEL = process.env.JARVIS_MODEL || "claude-opus-5-5";
const USER_NAME = process.env.JARVIS_USER_NAME || "sir";
const HOME_DIR = path.join(os.homedir(), "Jarvis");
const PROJECTS_DIR = process.env.JARVIS_PROJECTS_DIR || path.join(HOME_DIR, "projects");
const IS_MAC = process.platform === "darwin";

const client = new Anthropic();

// ---------------------------------------------------------------------------
// Live event stream to the UI (agent log, orb state, build progress, voice)
// ---------------------------------------------------------------------------
const listeners = new Set();
function emit(type, data = {}) {
  const payload = `data: ${JSON.stringify({ type, ...data, t: Date.now() })}\n\n`;
  for (const res of listeners) res.write(payload);
}
const log = (agent, text) => emit("log", { agent, text });

// ---------------------------------------------------------------------------
// Process helpers
// ---------------------------------------------------------------------------
function run(cmd, args, timeout = 20000) {
  return new Promise((resolve) => {
    execFile(cmd, args, { timeout, maxBuffer: 10 * 1024 * 1024 }, (err, stdout, stderr) => {
      resolve({ ok: !err, out: String(stdout || stderr || (err && err.message) || "").trim() });
    });
  });
}
const osa = (script) => run("osascript", ["-e", script]);
const q = (s) => '"' + String(s).replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"'; // AppleScript string literal
const slug = (s) =>
  String(s).toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 40) || "project";
const PERMISSION_HINT =
  " (If this is a permissions error: System Settings > Privacy & Security > Accessibility / Automation / Screen Recording, allow Terminal or node.)";

// ---------------------------------------------------------------------------
// Voice out: macOS `say` (no browser autoplay limits; works with the window in the background)
// ---------------------------------------------------------------------------
let VOICE = process.env.JARVIS_VOICE || null;
let sayQueue = Promise.resolve();
let currentSay = null;
async function pickVoice() {
  if (!IS_MAC || VOICE) return;
  const r = await run("say", ["-v", "?"]);
  VOICE = ["Daniel", "Arthur", "Oliver", "Serena"].find((v) => new RegExp(`^${v}\\b`, "m").test(r.out)) || "";
}
function announce(text) {
  if (!text) return;
  emit("say", { text, serverVoice: IS_MAC });
  if (!IS_MAC) return;
  sayQueue = sayQueue.then(
    () =>
      new Promise((done) => {
        emit("voice", { speaking: true });
        const args = (VOICE ? ["-v", VOICE] : []).concat(["-r", "190", text]);
        currentSay = spawn("say", args);
        currentSay.on("close", () => {
          currentSay = null;
          emit("voice", { speaking: false });
          done();
        });
        currentSay.on("error", () => done());
      })
  );
}
function stopSpeaking() {
  sayQueue = Promise.resolve();
  if (currentSay) currentSay.kill();
}

// ---------------------------------------------------------------------------
// Tools
// ---------------------------------------------------------------------------
const obj = (properties, required = Object.keys(properties)) => ({
  type: "object",
  properties,
  required,
  additionalProperties: false,
});

const tools = [
  {
    name: "open_app",
    description: "Open, or bring to the front, a macOS application by name (e.g. 'Safari', 'Spotify', 'Notes', 'Visual Studio Code', 'System Settings').",
    input_schema: obj({ name: { type: "string" } }),
  },
  {
    name: "quit_app",
    description: "Quit a running macOS application by name.",
    input_schema: obj({ name: { type: "string" } }),
  },
  {
    name: "list_running_apps",
    description: "List the visible applications currently running, and which one is frontmost.",
    input_schema: obj({}),
  },
  {
    name: "open_url",
    description:
      "Open a URL or URL scheme. Websites, Google searches (https://www.google.com/search?q=...), YouTube searches (https://www.youtube.com/results?search_query=...), " +
      "Spotify searches (spotify:search:QUERY), Maps (maps://?q=...), FaceTime (facetime://...), Mail drafts (mailto:...).",
    input_schema: obj({ url: { type: "string" } }),
  },
  {
    name: "media_control",
    description: "Control music playback in Spotify or Apple Music.",
    input_schema: obj({
      app: { type: "string", enum: ["Spotify", "Music"] },
      action: { type: "string", enum: ["play", "pause", "playpause", "next", "previous", "now_playing"] },
    }),
  },
  {
    name: "set_volume",
    description: "Set the Mac's output volume from 0 (mute) to 100.",
    input_schema: obj({ level: { type: "integer", minimum: 0, maximum: 100 } }),
  },
  {
    name: "type_text",
    description: "Type text into whatever field is focused in the frontmost app, as if typed on the keyboard. Open/focus the app first.",
    input_schema: obj({ text: { type: "string" } }),
  },
  {
    name: "press_keys",
    description:
      "Press a key or keyboard shortcut in the frontmost app. key is a single character (e.g. 't', 'n', 'w', ',') or one of: " +
      "return, tab, escape, delete, space, up, down, left, right, home, end, pageup, pagedown. modifiers from: command, option, control, shift. " +
      "Examples: new tab = key 't' + command; close window = 'w' + command; Spotlight = space + command.",
    input_schema: obj({
      key: { type: "string" },
      modifiers: { type: "array", items: { type: "string", enum: ["command", "option", "control", "shift"] } },
    }),
  },
  {
    name: "click_menu_item",
    description: "Click a menu bar item in an app, e.g. app 'Safari', menu 'File', item 'New Private Window'. Brings the app to the front first.",
    input_schema: obj({ app: { type: "string" }, menu: { type: "string" }, item: { type: "string" } }),
  },
  {
    name: "run_applescript",
    description:
      "Run an AppleScript to automate any scriptable app or macOS feature not covered by other tools: Finder windows and folders, Safari/Chrome tabs and page titles, " +
      "Notes, Reminders, Calendar events, Messages, Mail, window sizing/positioning via System Events, dark mode, Do Not Disturb, screen brightness keys, etc. Returns the script's result.",
    input_schema: obj({ script: { type: "string" } }),
  },
  {
    name: "look_at_screen",
    description: "Take a screenshot of the main display and look at it. Use to see what is open, read on-screen content, or check the result of an action.",
    input_schema: obj({}),
  },
  {
    name: "system_status",
    description: "Get the current time, date, battery level, CPU load, memory use and uptime of this Mac.",
    input_schema: obj({}),
  },
  {
    name: "build_website",
    description:
      "Build a complete, working website or web app from a description, save it under ~/Jarvis/projects, and open it in the browser. " +
      "Use whenever the user asks you to build, make, create or clone a website, app, landing page, dashboard or game. " +
      "Write a rich, specific brief: pages/sections, features, interactions, colour scheme and style.",
    input_schema: obj({
      name: { type: "string", description: "Short project name, e.g. 'food delivery app'" },
      brief: { type: "string", description: "Detailed product and design brief" },
    }),
  },
];

const KEY_CODES = { return: 36, enter: 36, tab: 48, space: 49, delete: 51, escape: 53, left: 123, right: 124, down: 125, up: 126, home: 115, end: 119, pageup: 116, pagedown: 121 };

async function runTool(name, input) {
  if (!IS_MAC && !["system_status", "build_website"].includes(name)) return `(${name} skipped: not running on macOS)`;
  const res = (r, okMsg) => (r.ok ? okMsg ?? (r.out || "Done.") : `Failed: ${r.out}${PERMISSION_HINT}`);

  switch (name) {
    case "open_app": {
      log("SYSTEM", `Opening ${input.name}`);
      const r = await run("open", ["-a", input.name]);
      return r.ok ? `Opened ${input.name}.` : `Could not open ${input.name}: ${r.out}`;
    }
    case "quit_app":
      log("SYSTEM", `Quitting ${input.name}`);
      return res(await osa(`tell application ${q(input.name)} to quit`), `Quit ${input.name}.`);
    case "list_running_apps":
      return res(
        await osa(
          'tell application "System Events" to return "Running: " & (name of every application process whose background only is false) & " | Frontmost: " & (name of first application process whose frontmost is true)'
        )
      );
    case "open_url": {
      let url = String(input.url);
      if (!/^[a-z][a-z0-9+.-]*:/i.test(url)) url = "https://" + url;
      log("SYSTEM", `Opening ${url}`);
      return res(await run("open", [url]), `Opened ${url}.`);
    }
    case "media_control": {
      log("MEDIA", `${input.app}: ${input.action}`);
      if (input.action === "now_playing")
        return res(await osa(`tell application ${q(input.app)} to return (name of current track) & " by " & (artist of current track)`));
      const verb = { play: "play", pause: "pause", playpause: "playpause", next: "next track", previous: "previous track" }[input.action];
      return res(await osa(`tell application ${q(input.app)} to ${verb}`), "Done.");
    }
    case "set_volume": {
      const level = Math.max(0, Math.min(100, Math.round(input.level)));
      log("SYSTEM", `Volume -> ${level}%`);
      return res(await osa(`set volume output volume ${level}`), `Volume set to ${level}%.`);
    }
    case "type_text":
      log("KEYBOARD", `Typing ${input.text.length} chars`);
      return res(await osa(`tell application "System Events" to keystroke ${q(input.text)}`), "Typed.");
    case "press_keys": {
      const mods = (input.modifiers || []).map((m) => `${m} down`);
      const using = mods.length ? ` using {${mods.join(", ")}}` : "";
      const k = String(input.key).toLowerCase();
      const action = KEY_CODES[k] !== undefined ? `key code ${KEY_CODES[k]}` : `keystroke ${q(input.key)}`;
      log("KEYBOARD", [...(input.modifiers || []), k].join("+"));
      return res(await osa(`tell application "System Events" to ${action}${using}`), "Pressed.");
    }
    case "click_menu_item":
      log("SYSTEM", `${input.app} > ${input.menu} > ${input.item}`);
      return res(
        await osa(
          `tell application ${q(input.app)} to activate\ndelay 0.3\ntell application "System Events" to tell process ${q(input.app)} to click menu item ${q(input.item)} of menu ${q(input.menu)} of menu bar 1`
        ),
        "Clicked."
      );
    case "run_applescript":
      log("SCRIPT", input.script.split("\n")[0].slice(0, 70));
      return res(await osa(input.script));
    case "look_at_screen": {
      log("VISION", "Looking at the screen");
      const file = path.join(os.tmpdir(), `jarvis-screen-${Date.now()}.jpg`);
      const r = await run("screencapture", ["-x", "-t", "jpg", file]);
      if (!r.ok || !fs.existsSync(file)) return `Screenshot failed: ${r.out}${PERMISSION_HINT}`;
      await run("sips", ["-Z", "1568", file]);
      const data = fs.readFileSync(file).toString("base64");
      fs.unlinkSync(file);
      return [
        { type: "image", source: { type: "base64", media_type: "image/jpeg", data } },
        { type: "text", text: "Screenshot of the main display (the Jarvis window may be visible)." },
      ];
    }
    case "system_status":
      return JSON.stringify(await systemStatus());
    case "build_website":
      return buildWebsite(input.name, input.brief);
    default:
      return `Unknown tool ${name}`;
  }
}

async function systemStatus() {
  const now = new Date();
  let battery = null;
  if (IS_MAC) {
    const r = await run("pmset", ["-g", "batt"]);
    const m = r.out.match(/(\d+)%;\s*([^;]+)/);
    if (m) battery = { percent: Number(m[1]), state: m[2].trim() };
  }
  const total = os.totalmem(), free = os.freemem();
  return {
    time: now.toLocaleTimeString(),
    date: now.toLocaleDateString(undefined, { weekday: "long", year: "numeric", month: "long", day: "numeric" }),
    battery,
    cpu_load_1m: Number(os.loadavg()[0].toFixed(2)),
    cpus: os.cpus().length,
    memory_used_percent: Math.round(((total - free) / total) * 100),
    uptime_hours: Number((os.uptime() / 3600).toFixed(1)),
    host: os.hostname(),
  };
}

// ---------------------------------------------------------------------------
// The "swarm" builder: Claude writes a full single-file web app
// ---------------------------------------------------------------------------
async function buildWebsite(name, brief) {
  const dir = path.join(PROJECTS_DIR, `${slug(name)}-${Date.now().toString(36)}`);
  fs.mkdirSync(dir, { recursive: true });
  const file = path.join(dir, "index.html");

  emit("build", { stage: "start", name });
  log("ARCHITECT", `Planning "${name}"`);
  log("DESIGNER", "Choosing layout, palette and typography");

  const stream = client.beta.messages.stream({
    model: MODEL,
    max_tokens: 64000,
    betas: ["server-side-fallback-2026-07-01"],
    fallbacks: "default",
    output_config: { effort: "medium" },
    system:
      "You are an elite front-end engineer and product designer. Produce ONE complete, production-quality, self-contained " +
      "index.html (inline CSS and JS; no build step; images via https://images.unsplash.com/ URLs or inline SVG/emoji; " +
      "fonts via Google Fonts allowed). It must be fully responsive, polished, and genuinely interactive (working navigation, " +
      "cart/state, filters, modals, etc. as the brief implies) using realistic sample data. Use original branding: do not " +
      "copy another company's logo or trademarked name. Output only the HTML document, starting with <!doctype html>.",
    messages: [{ role: "user", content: `Project: ${name}\n\nBrief:\n${brief}` }],
  });

  let chars = 0, nextMark = 0, phase = 0;
  const phases = [
    ["CODER-1", "Writing page structure"],
    ["CODER-2", "Styling components"],
    ["CODER-3", "Wiring interactivity"],
    ["DATA", "Generating sample content"],
    ["REVIEWER", "Polishing details"],
  ];
  stream.on("text", (t) => {
    chars += t.length;
    if (chars >= nextMark) {
      emit("build", { stage: "progress", chars });
      if (phase < phases.length && chars > phase * 6000 + 500) log(...phases[phase++]);
      nextMark = chars + 1500;
    }
  });

  const msg = await stream.finalMessage();
  if (msg.stop_reason === "refusal") {
    emit("build", { stage: "error" });
    return "The build was declined by the model's safety system.";
  }
  let html = msg.content.filter((b) => b.type === "text").map((b) => b.text).join("");
  const fenced = html.match(/```(?:html)?\s*([\s\S]*?)```/i);
  if (fenced) html = fenced[1];
  const start = html.search(/<!doctype html|<html/i);
  if (start > 0) html = html.slice(start);
  if (msg.stop_reason === "max_tokens") log("REVIEWER", "Output hit the length limit; result may be truncated");

  fs.writeFileSync(file, html);
  log("DEPLOY", `Saved ${file}`);
  emit("build", { stage: "done", file, url: `/projects/${path.basename(dir)}/index.html` });
  if (IS_MAC) await run("open", [file]);
  return `Built and opened ${name}. File: ${file} (${Math.round(html.length / 1024)} KB).`;
}

// ---------------------------------------------------------------------------
// Conversation with Claude (manual tool loop, append-only history)
// ---------------------------------------------------------------------------
const SYSTEM = `You are J.A.R.V.I.S., the personal AI assistant running on the user's MacBook: a calm, witty, loyal British butler-engineer.
Address the user as "${USER_NAME}". The user is hands-free: they speak to you and cannot see or touch the keyboard, so you do the clicking and typing.
Your replies are SPOKEN ALOUD by text-to-speech, so:
- Keep them short: one or two sentences, natural speech, no markdown, no lists, no emoji, never read out URLs or file paths.
- Be confident and a little dry-humoured ("No big deal, ${USER_NAME}.").
- When a task needs tools, say one short line first, then act. Afterwards, report the outcome in one line.

Operating the Mac:
- Prefer the most direct tool: open_app / open_url / media_control / click_menu_item / press_keys, and run_applescript for anything scriptable.
- For multi-step tasks inside an app (e.g. "open Notes and write a note", "open a new Safari tab and go to Gmail", "reply in this window"), chain the steps yourself. After an action whose effect you can't be sure of, use look_at_screen to check before continuing.
- Give apps a moment after opening them (use "delay 1" in AppleScript if needed) before typing into them.
- Before anything irreversible or outward-facing (sending a message or email, deleting files, purchases, quitting an app with unsaved work, posting anything), say exactly what you're about to do and ask "Shall I go ahead?" and wait for a yes.
- If a tool reports a permissions error, tell the user which macOS permission to allow, in one sentence.
- If something isn't possible, say so plainly instead of pretending.`;

let history = [];
let busy = false;

async function converse(userText) {
  // Start a fresh conversation once it gets long (screenshots are large); never edit past turns.
  if (history.length > 40) history = [];
  history.push({ role: "user", content: userText });
  for (let turn = 0; turn < 15; turn++) {
    emit("state", { state: "thinking" });
    const response = await client.beta.messages.create({
      model: MODEL,
      max_tokens: 16000,
      betas: ["server-side-fallback-2026-07-01"],
      fallbacks: "default",
      output_config: { effort: "low" },
      system: SYSTEM,
      tools,
      messages: history,
    });
    history.push({ role: "assistant", content: response.content });

    if (response.stop_reason === "refusal") {
      announce(`I'm afraid I can't help with that one, ${USER_NAME}.`);
      break;
    }
    const text = response.content.filter((b) => b.type === "text").map((b) => b.text).join(" ").trim();
    if (text) announce(text);
    if (response.stop_reason !== "tool_use") break;

    const results = [];
    for (const b of response.content.filter((b) => b.type === "tool_use")) {
      // run sequentially: UI automation steps depend on order
      emit("state", { state: "working", tool: b.name });
      try {
        const out = await runTool(b.name, b.input);
        results.push({ type: "tool_result", tool_use_id: b.id, content: out });
      } catch (e) {
        log("ERROR", `${b.name}: ${e.message}`);
        results.push({ type: "tool_result", tool_use_id: b.id, content: `Error: ${e.message}`, is_error: true });
      }
    }
    history.push({ role: "user", content: results });
  }
  emit("state", { state: "idle" });
}

// ---------------------------------------------------------------------------
// HTTP server
// ---------------------------------------------------------------------------
const MIME = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".svg": "image/svg+xml", ".png": "image/png" };

function serveFile(res, root, rel) {
  const p = path.normalize(path.join(root, decodeURIComponent(rel)));
  if (!p.startsWith(root) || !fs.existsSync(p) || fs.statSync(p).isDirectory()) {
    res.writeHead(404).end("Not found");
    return;
  }
  res.writeHead(200, { "Content-Type": MIME[path.extname(p)] || "application/octet-stream" });
  fs.createReadStream(p).pipe(res);
}

async function readJson(req) {
  let body = "";
  for await (const chunk of req) body += chunk;
  try { return JSON.parse(body || "{}"); } catch { return {}; }
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);

  if (url.pathname === "/api/events") {
    res.writeHead(200, { "Content-Type": "text/event-stream", "Cache-Control": "no-cache", Connection: "keep-alive" });
    res.write(`data: ${JSON.stringify({ type: "hello", model: MODEL, user: USER_NAME, serverVoice: IS_MAC })}\n\n`);
    listeners.add(res);
    req.on("close", () => listeners.delete(res));
    return;
  }

  if (url.pathname === "/api/status") {
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ ...(await systemStatus()), model: MODEL }));
    return;
  }

  if (url.pathname === "/api/say" && req.method === "POST") {
    const { text } = await readJson(req);
    announce(String(text || "").slice(0, 300));
    return res.writeHead(204).end();
  }

  if (url.pathname === "/api/stop" && req.method === "POST") {
    stopSpeaking();
    return res.writeHead(204).end();
  }

  if (url.pathname === "/api/chat" && req.method === "POST") {
    const { text } = await readJson(req);
    res.setHeader("Content-Type", "application/json");
    if (!text) return res.writeHead(400).end(JSON.stringify({ error: "no text" }));
    if (busy) {
      announce(`One moment, ${USER_NAME}. I'm still on the last task.`);
      return res.end(JSON.stringify({ ok: false }));
    }
    busy = true;
    log("USER", text);
    try {
      await converse(text);
      res.end(JSON.stringify({ ok: true }));
    } catch (e) {
      console.error(e);
      emit("state", { state: "idle" });
      const msg =
        e instanceof Anthropic.AuthenticationError
          ? "My connection to the Claude API isn't authorised. Please put your API key in the dot env file."
          : e instanceof Anthropic.RateLimitError
          ? "I'm being rate limited. Give me a moment."
          : e instanceof Anthropic.APIConnectionError
          ? "I can't reach the network right now."
          : "Something went wrong on my end.";
      log("ERROR", e.message);
      announce(msg);
      res.end(JSON.stringify({ ok: false }));
    } finally {
      busy = false;
    }
    return;
  }

  if (url.pathname.startsWith("/projects/")) return serveFile(res, PROJECTS_DIR, url.pathname.slice("/projects/".length));
  return serveFile(res, path.join(here, "public"), url.pathname === "/" ? "index.html" : url.pathname);
});

// Open the Jarvis window: Chrome app window with its own profile, so the flags apply even if Chrome is already open.
// --use-fake-ui-for-media-stream auto-grants the microphone, so nobody has to click "Allow".
async function openWindow(addr) {
  const profile = path.join(HOME_DIR, "chrome-profile");
  fs.mkdirSync(profile, { recursive: true });
  const r = await run("open", [
    "-na", "Google Chrome", "--args",
    `--user-data-dir=${profile}`,
    `--app=${addr}`,
    "--start-fullscreen",
    "--use-fake-ui-for-media-stream",
    "--autoplay-policy=no-user-gesture-required",
    "--no-first-run",
    "--no-default-browser-check",
  ]);
  if (!r.ok) {
    console.log("Google Chrome not found; opening the default browser (you may need to allow the microphone once).");
    await run("open", [addr]);
  }
}

server.listen(PORT, "127.0.0.1", async () => {
  const addr = `http://localhost:${PORT}`;
  console.log(`\n  J.A.R.V.I.S. online at ${addr}  (model: ${MODEL})\n`);
  await pickVoice();
  if (IS_MAC && !process.env.JARVIS_NO_BROWSER) {
    // If a Jarvis window is already open (e.g. after a restart) it reconnects by itself; only open one if none shows up.
    setTimeout(() => { if (listeners.size === 0) openWindow(addr); }, 3500);
  }
  setTimeout(() => announce(`Jarvis online. At your service, ${USER_NAME}.`), 6000);
});
