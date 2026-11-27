// J.A.R.V.I.S. for macOS
// A local server that gives the browser UI a brain (Claude) and hands (macOS tools).
//   npm install && npm start      -> opens http://localhost:7777 in Chrome, full screen

import http from "node:http";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { execFile } from "node:child_process";
import { fileURLToPath } from "node:url";
import Anthropic from "@anthropic-ai/sdk";

const here = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.JARVIS_PORT || 7777);
const MODEL = process.env.JARVIS_MODEL || "claude-opus-5-5";
const USER_NAME = process.env.JARVIS_USER_NAME || "sir";
const PROJECTS_DIR = process.env.JARVIS_PROJECTS_DIR || path.join(os.homedir(), "Jarvis", "projects");
const IS_MAC = process.platform === "darwin";

const client = new Anthropic();

// ---------------------------------------------------------------------------
// Live event stream to the UI (left-hand agent log, orb state, progress)
// ---------------------------------------------------------------------------
const listeners = new Set();
function emit(type, data = {}) {
  const payload = `data: ${JSON.stringify({ type, ...data, t: Date.now() })}\n\n`;
  for (const res of listeners) res.write(payload);
}
const log = (agent, text) => emit("log", { agent, text });

// ---------------------------------------------------------------------------
// macOS helpers
// ---------------------------------------------------------------------------
function run(cmd, args) {
  return new Promise((resolve) => {
    execFile(cmd, args, { timeout: 15000 }, (err, stdout, stderr) => {
      resolve({ ok: !err, out: String(stdout || stderr || (err && err.message) || "").trim() });
    });
  });
}
async function macOnly(fn, what) {
  if (!IS_MAC) return `(${what} skipped: not running on macOS)`;
  return fn();
}
const slug = (s) =>
  String(s).toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 40) || "project";

// ---------------------------------------------------------------------------
// Tools Jarvis can use
// ---------------------------------------------------------------------------
const tools = [
  {
    name: "open_app",
    description: "Open (launch or focus) a macOS application by name, e.g. 'Safari', 'Spotify', 'Visual Studio Code', 'Notes'.",
    input_schema: {
      type: "object",
      properties: { name: { type: "string", description: "Application name as shown in /Applications" } },
      required: ["name"],
      additionalProperties: false,
    },
  },
  {
    name: "open_url",
    description: "Open a URL in the default browser. Use for websites, YouTube, Google searches (https://www.google.com/search?q=...), maps, etc.",
    input_schema: {
      type: "object",
      properties: { url: { type: "string" } },
      required: ["url"],
      additionalProperties: false,
    },
  },
  {
    name: "set_volume",
    description: "Set the Mac's output volume from 0 (mute) to 100.",
    input_schema: {
      type: "object",
      properties: { level: { type: "integer", minimum: 0, maximum: 100 } },
      required: ["level"],
      additionalProperties: false,
    },
  },
  {
    name: "system_status",
    description: "Get the current time, date, battery level, CPU load, memory use and uptime of this Mac.",
    input_schema: { type: "object", properties: {}, additionalProperties: false },
  },
  {
    name: "build_website",
    description:
      "Build a complete, working website or web app from a description, save it under ~/Jarvis/projects, and open it in the browser. " +
      "Use whenever the user asks you to build, make, create or clone a website, app, landing page, dashboard or game. " +
      "Write a rich, specific brief: pages/sections, features, interactions, colour scheme and style.",
    input_schema: {
      type: "object",
      properties: {
        name: { type: "string", description: "Short project name, e.g. 'food delivery app'" },
        brief: { type: "string", description: "Detailed product and design brief" },
      },
      required: ["name", "brief"],
      additionalProperties: false,
    },
  },
];

async function runTool(name, input) {
  switch (name) {
    case "open_app":
      log("SYSTEM", `Opening ${input.name}`);
      return macOnly(async () => {
        const r = await run("open", ["-a", input.name]);
        return r.ok ? `Opened ${input.name}.` : `Could not open ${input.name}: ${r.out}`;
      }, "open_app");
    case "open_url": {
      let url = String(input.url);
      if (!/^https?:\/\//i.test(url)) url = "https://" + url;
      log("SYSTEM", `Opening ${url}`);
      return macOnly(async () => {
        const r = await run("open", [url]);
        return r.ok ? `Opened ${url}.` : `Failed: ${r.out}`;
      }, "open_url");
    }
    case "set_volume": {
      const level = Math.max(0, Math.min(100, Math.round(input.level)));
      log("SYSTEM", `Volume -> ${level}%`);
      return macOnly(async () => {
        const r = await run("osascript", ["-e", `set volume output volume ${level}`]);
        return r.ok ? `Volume set to ${level}%.` : `Failed: ${r.out}`;
      }, "set_volume");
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

  let chars = 0, nextMark = 0;
  const phases = [
    ["CODER-1", "Writing page structure"],
    ["CODER-2", "Styling components"],
    ["CODER-3", "Wiring interactivity"],
    ["DATA", "Generating sample content"],
    ["REVIEWER", "Polishing details"],
  ];
  let phase = 0;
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
const SYSTEM = `You are J.A.R.V.I.S., the personal AI assistant running on ${USER_NAME === "sir" ? "your user's" : USER_NAME + "'s"} MacBook, in the spirit of a calm, witty, loyal British butler-engineer.
Address the user as "${USER_NAME}". Your replies are SPOKEN ALOUD by text-to-speech, so:
- Keep them short: one to three sentences, natural speech, no markdown, no lists, no emoji, no URLs read out.
- Be confident and a little dry-humoured ("No big deal, ${USER_NAME}.").
- When a task needs a tool, say one short line about what you're doing, then use it. Afterwards, report the outcome in one line.
You can open apps and URLs, set the volume, read system status, and build complete websites/apps with build_website.
If something isn't possible with your tools, say so plainly instead of pretending.`;

const history = [];
let busy = false;

async function converse(userText) {
  history.push({ role: "user", content: userText });
  const spoken = [];
  for (let turn = 0; turn < 8; turn++) {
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
      spoken.push(`I'm afraid I can't help with that one, ${USER_NAME}.`);
      break;
    }
    const text = response.content.filter((b) => b.type === "text").map((b) => b.text).join(" ").trim();
    if (text) {
      spoken.push(text);
      emit("say", { text }); // speak the preamble right away while tools run
    }
    if (response.stop_reason !== "tool_use") break;

    const results = await Promise.all(
      response.content
        .filter((b) => b.type === "tool_use")
        .map(async (b) => {
          emit("state", { state: "working", tool: b.name });
          try {
            return { type: "tool_result", tool_use_id: b.id, content: String(await runTool(b.name, b.input)) };
          } catch (e) {
            log("ERROR", `${b.name}: ${e.message}`);
            return { type: "tool_result", tool_use_id: b.id, content: `Error: ${e.message}`, is_error: true };
          }
        })
    );
    history.push({ role: "user", content: results });
  }
  emit("state", { state: "idle" });
  return spoken;
}

// ---------------------------------------------------------------------------
// HTTP server
// ---------------------------------------------------------------------------
const MIME = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".svg": "image/svg+xml", ".png": "image/png" };

function serveFile(res, root, rel) {
  const p = path.normalize(path.join(root, rel));
  if (!p.startsWith(root) || !fs.existsSync(p) || fs.statSync(p).isDirectory()) {
    res.writeHead(404).end("Not found");
    return;
  }
  res.writeHead(200, { "Content-Type": MIME[path.extname(p)] || "application/octet-stream" });
  fs.createReadStream(p).pipe(res);
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);

  if (url.pathname === "/api/events") {
    res.writeHead(200, { "Content-Type": "text/event-stream", "Cache-Control": "no-cache", Connection: "keep-alive" });
    res.write(`data: ${JSON.stringify({ type: "hello", model: MODEL, user: USER_NAME })}\n\n`);
    listeners.add(res);
    req.on("close", () => listeners.delete(res));
    return;
  }

  if (url.pathname === "/api/status") {
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ ...(await systemStatus()), model: MODEL }));
    return;
  }

  if (url.pathname === "/api/chat" && req.method === "POST") {
    let body = "";
    for await (const chunk of req) body += chunk;
    const { text } = JSON.parse(body || "{}");
    res.setHeader("Content-Type", "application/json");
    if (!text) return res.writeHead(400).end(JSON.stringify({ error: "no text" }));
    if (busy) return res.end(JSON.stringify({ spoken: [`One moment, ${USER_NAME}. I'm still on the last task.`] }));
    busy = true;
    log("USER", text);
    try {
      res.end(JSON.stringify({ spoken: await converse(text) }));
    } catch (e) {
      console.error(e);
      emit("state", { state: "idle" });
      const msg =
        e instanceof Anthropic.AuthenticationError
          ? "My connection to the Claude API isn't authorised. Please set the ANTHROPIC_API_KEY."
          : e instanceof Anthropic.RateLimitError
          ? "I'm being rate limited. Give me a moment."
          : e instanceof Anthropic.APIConnectionError
          ? "I can't reach the network right now."
          : "Something went wrong on my end.";
      log("ERROR", e.message);
      res.end(JSON.stringify({ spoken: [msg] }));
    } finally {
      busy = false;
    }
    return;
  }

  if (url.pathname.startsWith("/projects/")) return serveFile(res, PROJECTS_DIR, url.pathname.slice("/projects/".length));
  return serveFile(res, path.join(here, "public"), url.pathname === "/" ? "index.html" : url.pathname);
});

server.listen(PORT, "127.0.0.1", async () => {
  const addr = `http://localhost:${PORT}`;
  console.log(`\n  J.A.R.V.I.S. online at ${addr}  (model: ${MODEL})\n`);
  if (IS_MAC && !process.env.JARVIS_NO_BROWSER) {
    // Chrome app window (best speech recognition); fall back to the default browser.
    const r = await run("open", ["-na", "Google Chrome", "--args", `--app=${addr}`, "--start-fullscreen"]);
    if (!r.ok) await run("open", [addr]);
  }
});
