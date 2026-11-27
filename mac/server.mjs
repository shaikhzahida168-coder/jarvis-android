// J.A.R.V.I.S. for macOS: 100% free
// A local server that gives the browser UI a brain (a free AI model), a voice (macOS `say`) and hands (macOS automation).
//   npm start                     -> opens the Jarvis window, mic on, listening for "Jarvis"
//   ./install-autostart.sh        -> starts Jarvis automatically every time you log in
//
// Brains (set JARVIS_PROVIDER in .env):
//   groq   (default) free account at console.groq.com, no credit card. Fast, runs in the cloud.
//   ollama runs AI models on your own Mac. No account, no key, works offline. Install from ollama.com.
// No npm packages needed: just Node.js.

import http from "node:http";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { execFile, spawn } from "node:child_process";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));

// Load .env (so the login item needs no shell setup)
const envFile = path.join(here, ".env");
if (fs.existsSync(envFile)) {
  for (const line of fs.readFileSync(envFile, "utf8").split("\n")) {
    const m = line.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*?)\s*$/);
    if (m && !line.trim().startsWith("#") && process.env[m[1]] === undefined) process.env[m[1]] = m[2].replace(/^["']|["']$/g, "");
  }
}

const PROVIDERS = {
  groq: {
    base: "https://api.groq.com/openai/v1",
    key: () => process.env.GROQ_API_KEY,
    model: "openai/gpt-oss-120b",
    vision: "qwen/qwen3.8-27b",
    buildTokens: 6500, // free plan: 8,000 tokens per minute per model
    extra: { reasoning_effort: "low" },
  },
  ollama: {
    base: (process.env.OLLAMA_HOST || "http://localhost:11434") + "/v1",
    key: () => "ollama",
    model: "qwen3:8b",
    vision: "qwen2.5vl:7b",
    buildTokens: 16000,
    extra: {},
  },
};
const PROVIDER_NAME = (process.env.JARVIS_PROVIDER || "groq").toLowerCase();
const PROVIDER = PROVIDERS[PROVIDER_NAME] || PROVIDERS.groq;
const MODEL = process.env.JARVIS_MODEL || PROVIDER.model;
const VISION_MODEL = process.env.JARVIS_VISION_MODEL || PROVIDER.vision;
const BUILD_TOKENS = Number(process.env.JARVIS_BUILD_MAX_TOKENS || PROVIDER.buildTokens);

const PORT = Number(process.env.JARVIS_PORT || 7777);
const USER_NAME = process.env.JARVIS_USER_NAME || "sir";
const HOME_DIR = path.join(os.homedir(), "Jarvis");
const PROJECTS_DIR = process.env.JARVIS_PROJECTS_DIR || path.join(HOME_DIR, "projects");
const IS_MAC = process.platform === "darwin";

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
// The brain: any OpenAI-compatible chat endpoint (Groq, Ollama)
// ---------------------------------------------------------------------------
class BrainError extends Error {
  constructor(kind, message) { super(message); this.kind = kind; }
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const stripThink = (s) => String(s || "").replace(/<think>[\s\S]*?<\/think>/g, "").trim();

async function chatRequest(body) {
  for (let attempt = 0; ; attempt++) {
    let res;
    try {
      res = await fetch(`${PROVIDER.base}/chat/completions`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${PROVIDER.key() || ""}` },
        body: JSON.stringify({ ...PROVIDER.extra, ...body }),
      });
    } catch (e) {
      throw new BrainError("offline", e.message);
    }
    if (res.status === 429 && attempt < 3) {
      // Free plan speed limit: wait as long as the server asks, then retry
      const text = await res.text();
      const hinted = Number(res.headers.get("retry-after")) || Number((text.match(/try again in ([\d.]+)s/) || [])[1]) || 10;
      const wait = Math.min(Math.ceil(hinted) + 1, 40);
      log("CORE", `Free-tier speed limit, waiting ${wait}s`);
      await sleep(wait * 1000);
      continue;
    }
    if (!res.ok) {
      const text = await res.text();
      // Free models occasionally garble a tool call; asking again usually fixes it
      if (res.status === 400 && /output_parse_failed|tool_use_failed/.test(text) && attempt < 3) continue;
      const kind = res.status === 401 || res.status === 403 ? "auth" : res.status === 429 ? "rate" : res.status === 404 ? "model" : "api";
      throw new BrainError(kind, `${res.status} ${text.slice(0, 300)}`);
    }
    return res;
  }
}

async function chat(body) {
  const data = await (await chatRequest(body)).json();
  return data.choices[0];
}

// Streaming version (for website builds, so the UI can show progress)
async function chatStream(body, onText) {
  const res = await chatRequest({ ...body, stream: true });
  const decoder = new TextDecoder();
  let buf = "", out = "", finish = null;
  for await (const chunk of res.body) {
    buf += decoder.decode(chunk, { stream: true });
    let i;
    while ((i = buf.indexOf("\n")) >= 0) {
      const line = buf.slice(0, i).trim();
      buf = buf.slice(i + 1);
      if (!line.startsWith("data:") || line === "data: [DONE]") continue;
      try {
        const c = JSON.parse(line.slice(5)).choices?.[0];
        const t = c?.delta?.content;
        if (t) { out += t; onText(t); }
        if (c?.finish_reason) finish = c.finish_reason;
      } catch {}
    }
  }
  return { text: out, finish };
}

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
  " (If this is a permissions error: System Settings > Privacy & Security > Accessibility / Automation / Screen Recording, allow node.)";

// ---------------------------------------------------------------------------
// Voice out: macOS `say` (free, offline; works with the window in the background)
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
  text = stripThink(text);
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
// Tools (descriptions kept short: every word costs free-tier tokens)
// ---------------------------------------------------------------------------
const obj = (properties, required = Object.keys(properties)) => ({ type: "object", properties, required });
const TOOL_DEFS = [
  ["open_app", "Open or bring to front a Mac app by name, e.g. Safari, Spotify, Notes.", obj({ name: { type: "string" } })],
  ["quit_app", "Quit a running Mac app.", obj({ name: { type: "string" } })],
  ["list_running_apps", "List open apps and which is frontmost.", obj({})],
  ["open_url", "Open a URL or URL scheme: websites, https://www.google.com/search?q=..., https://www.youtube.com/results?search_query=..., spotify:search:QUERY, mailto:...", obj({ url: { type: "string" } })],
  ["media_control", "Control Spotify or Apple Music.", obj({
    app: { type: "string", enum: ["Spotify", "Music"] },
    action: { type: "string", enum: ["play", "pause", "playpause", "next", "previous", "now_playing"] },
  })],
  ["set_volume", "Set output volume 0-100.", obj({ level: { type: "integer" } })],
  ["type_text", "Type text into the focused field of the frontmost app.", obj({ text: { type: "string" } })],
  ["press_keys", "Press a key or shortcut. key: a character or return/tab/escape/delete/space/up/down/left/right. modifiers: command/option/control/shift.", obj(
    { key: { type: "string" }, modifiers: { type: "array", items: { type: "string" } } }, ["key"])],
  ["click_menu_item", "Click a menu bar item, e.g. app Safari, menu File, item New Private Window.", obj({ app: { type: "string" }, menu: { type: "string" }, item: { type: "string" } })],
  ["run_applescript", "Run AppleScript for anything else scriptable: Finder, Safari tabs, Notes, Reminders, Calendar, Mail, windows, dark mode.", obj({ script: { type: "string" } })],
  ["look_at_screen", "Screenshot the display and ask a vision model about it.", obj({ question: { type: "string" } })],
  ["system_status", "Time, date, battery, CPU, memory.", obj({})],
  ["build_website", "Build a complete website/web app from a brief, save to ~/Jarvis/projects and open it. Use for any build/make/create/clone a site or app request.", obj({
    name: { type: "string" }, brief: { type: "string", description: "Sections, features, interactions, colours, style" },
  })],
];
const tools = TOOL_DEFS.map(([name, description, parameters]) => ({ type: "function", function: { name, description, parameters } }));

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
      const verb = { play: "play", pause: "pause", playpause: "playpause", next: "next track", previous: "previous track" }[input.action] || "playpause";
      return res(await osa(`tell application ${q(input.app)} to ${verb}`), "Done.");
    }
    case "set_volume": {
      const level = Math.max(0, Math.min(100, Math.round(input.level)));
      log("SYSTEM", `Volume -> ${level}%`);
      return res(await osa(`set volume output volume ${level}`), `Volume set to ${level}%.`);
    }
    case "type_text":
      log("KEYBOARD", `Typing ${String(input.text).length} chars`);
      return res(await osa(`tell application "System Events" to keystroke ${q(input.text)}`), "Typed.");
    case "press_keys": {
      const mods = (input.modifiers || []).filter((m) => ["command", "option", "control", "shift"].includes(m)).map((m) => `${m} down`);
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
      log("SCRIPT", String(input.script).split("\n")[0].slice(0, 70));
      return res(await osa(input.script));
    case "look_at_screen": {
      log("VISION", "Looking at the screen");
      const file = path.join(os.tmpdir(), `jarvis-screen-${Date.now()}.jpg`);
      const r = await run("screencapture", ["-x", "-t", "jpg", file]);
      if (!r.ok || !fs.existsSync(file)) return `Screenshot failed: ${r.out}${PERMISSION_HINT}`;
      await run("sips", ["-Z", "1280", file]);
      const data = fs.readFileSync(file).toString("base64");
      fs.unlinkSync(file);
      const choice = await chat({
        model: VISION_MODEL,
        max_tokens: 700,
        messages: [{
          role: "user",
          content: [
            { type: "text", text: `${input.question || "What is on this screen?"}\nAnswer concisely and factually: name the apps/windows, key text, and buttons relevant to the question. Ignore the dark J.A.R.V.I.S. orb window if visible.` },
            { type: "image_url", image_url: { url: `data:image/jpeg;base64,${data}` } },
          ],
        }],
      });
      return stripThink(choice.message.content) || "I couldn't make out the screen.";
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
    memory_used_percent: Math.round(((total - free) / total) * 100),
    uptime_hours: Number((os.uptime() / 3600).toFixed(1)),
  };
}

// ---------------------------------------------------------------------------
// The "swarm" builder: the AI writes a full single-file web app
// ---------------------------------------------------------------------------
async function buildWebsite(name, brief) {
  const dir = path.join(PROJECTS_DIR, `${slug(name)}-${Date.now().toString(36)}`);
  fs.mkdirSync(dir, { recursive: true });
  const file = path.join(dir, "index.html");

  emit("build", { stage: "start", name });
  log("ARCHITECT", `Planning "${name}"`);
  log("DESIGNER", "Choosing layout, palette and typography");

  let chars = 0, nextMark = 0, phase = 0;
  const phases = [
    ["CODER-1", "Writing page structure"],
    ["CODER-2", "Styling components"],
    ["CODER-3", "Wiring interactivity"],
    ["DATA", "Generating sample content"],
    ["REVIEWER", "Polishing details"],
  ];
  const { text, finish } = await chatStream(
    {
      model: MODEL,
      max_tokens: BUILD_TOKENS,
      messages: [
        {
          role: "system",
          content:
            "You are an elite front-end engineer and designer. Output ONE complete, self-contained index.html (inline CSS and JS, no build step, " +
            "images from https://images.unsplash.com/ URLs or emoji/inline SVG, Google Fonts allowed). Responsive, polished, and genuinely interactive " +
            "(working navigation, cart/state, filters, modals as the brief implies) with realistic sample data. Use original branding, not another company's " +
            `logo or trademarked name. Write compact code: the whole file must fit in about ${Math.round(BUILD_TOKENS * 0.85)} tokens and must end with </html>. ` +
            "Output only the HTML, starting with <!doctype html>.",
        },
        { role: "user", content: `Project: ${name}\n\nBrief:\n${brief}` },
      ],
    },
    (t) => {
      chars += t.length;
      if (chars >= nextMark) {
        emit("build", { stage: "progress", chars });
        if (phase < phases.length && chars > phase * 4000 + 400) log(...phases[phase++]);
        nextMark = chars + 1200;
      }
    }
  );

  let html = stripThink(text);
  const fenced = html.match(/```(?:html)?\s*([\s\S]*?)(?:```|$)/i);
  if (fenced && !/^\s*<!doctype/i.test(html)) html = fenced[1];
  const start = html.search(/<!doctype html|<html/i);
  if (start > 0) html = html.slice(start);
  if (!html.trim()) {
    emit("build", { stage: "error" });
    return "The build produced no code.";
  }
  if (finish === "length") log("REVIEWER", "Hit the free-tier length limit; page may be cut short");

  fs.writeFileSync(file, html);
  log("DEPLOY", `Saved ${file}`);
  emit("build", { stage: "done", file, url: `/projects/${path.basename(dir)}/index.html` });
  if (IS_MAC) await run("open", [file]);
  return `Built and opened ${name} (${Math.round(html.length / 1024)} KB)${finish === "length" ? ", though it was cut short by the length limit" : ""}.`;
}

// ---------------------------------------------------------------------------
// Conversation (tool loop)
// ---------------------------------------------------------------------------
const SYSTEM = `You are J.A.R.V.I.S., the AI assistant on the user's MacBook: a calm, witty, loyal British butler-engineer. Call the user "${USER_NAME}".
The user is hands-free: they speak, you do the clicking and typing. Your replies are spoken aloud, so use one or two short natural sentences, no markdown, lists, emoji, URLs or file paths.
Be confident with a dry wit ("No big deal, ${USER_NAME}."). If the task needs tools, call them directly; after they finish, report the outcome in one line.
For tasks inside apps, chain the steps yourself; use look_at_screen to check when unsure. Give apps a moment to open (AppleScript "delay 1") before typing.
Before anything irreversible or outward-facing (sending messages or email, deleting files, purchases, posting), say what you will do and ask "Shall I go ahead?".
If a tool reports a permissions error, tell the user which macOS permission to allow. Never pretend something worked.`;

let history = [];
let busy = false;

function trimHistory() {
  // Keep requests small for the free tier: last ~14 messages, starting at a user message
  if (history.length <= 14) return;
  history = history.slice(-14);
  while (history.length && history[0].role !== "user") history.shift();
}

async function converse(userText) {
  history.push({ role: "user", content: userText });
  trimHistory();
  for (let turn = 0; turn < 12; turn++) {
    emit("state", { state: "thinking" });
    const choice = await chat({
      model: MODEL,
      max_tokens: 1200,
      messages: [{ role: "system", content: SYSTEM }, ...history],
      tools,
      tool_choice: "auto",
    });
    const msg = choice.message;
    const calls = msg.tool_calls || [];
    // Store only the standard fields (drop provider-specific extras like "reasoning")
    history.push({ role: "assistant", content: msg.content || "", ...(calls.length ? { tool_calls: calls } : {}) });

    if (msg.content) announce(msg.content);
    if (!calls.length) break;

    for (const c of calls) {
      emit("state", { state: "working", tool: c.function.name });
      let out;
      try {
        out = String(await runTool(c.function.name, JSON.parse(c.function.arguments || "{}")));
      } catch (e) {
        log("ERROR", `${c.function.name}: ${e.message}`);
        if (e instanceof BrainError && e.kind !== "api") throw e;
        out = `Error: ${e.message}`;
      }
      history.push({ role: "tool", tool_call_id: c.id, content: out.slice(0, 6000) });
    }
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

function friendlyError(e) {
  if (e instanceof BrainError) {
    if (e.kind === "auth") return "My free AI key isn't working. Please check the Groq key in the dot env file.";
    if (e.kind === "rate") return "I've hit the free plan's limit for now. Give me a minute.";
    if (e.kind === "model") return "That AI model isn't available. Please check the model name in the settings.";
    if (e.kind === "offline")
      return PROVIDER_NAME === "ollama" ? "I can't reach Ollama. Please make sure the Ollama app is running." : "I can't reach the network right now.";
  }
  return "Something went wrong on my end.";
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
      log("ERROR", e.message);
      // Drop the unanswered turn so the next request starts clean
      while (history.length && history[history.length - 1].role !== "user") history.pop();
      history.pop();
      announce(friendlyError(e));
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
  console.log(`\n  J.A.R.V.I.S. online at ${addr}  (brain: ${PROVIDER_NAME} / ${MODEL})\n`);
  if (PROVIDER_NAME === "groq" && !process.env.GROQ_API_KEY) console.log("  ! GROQ_API_KEY is not set in .env (free key: console.groq.com/keys)\n");
  await pickVoice();
  if (IS_MAC && !process.env.JARVIS_NO_BROWSER) {
    // If a Jarvis window is already open (e.g. after a restart) it reconnects by itself; only open one if none shows up.
    setTimeout(() => { if (listeners.size === 0) openWindow(addr); }, 3500);
  }
  setTimeout(() => announce(`Jarvis online. At your service, ${USER_NAME}.`), 6000);
});
