// Screenshots of the running portal for the README (docs/img), taken with headless Chrome over the DevTools
// Protocol: 1440x900 at 2x. Needs Node 22+ and google-chrome, the stack with --profile rag and the full import.
//   PASS=$(python3 scripts/demo_account.py --login pokaz --name "Zespół EpPKa" | sed -n 's/^Password: //p')
//   PASS="$PASS" node scripts/screenshots.mjs docs/img
//   python3 scripts/demo_account.py --login pokaz --delete
import { spawn } from "node:child_process";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const BASE = "http://127.0.0.1:8081";
const out = process.argv[2];
const profile = mkdtempSync(join(process.env.SCRATCH ?? tmpdir(), "chrome-"));
const chrome = spawn("google-chrome", ["--headless=new", "--remote-debugging-port=9333", "--user-data-dir=" + profile,
    "--no-first-run", "--hide-scrollbars", "--lang=pl-PL", "about:blank"], { stdio: "ignore" });
const sleep = ms => new Promise(r => setTimeout(r, ms));

let targets;
for (let i = 0; i < 50 && !targets; i++) {
    await sleep(200);
    targets = await fetch("http://127.0.0.1:9333/json").then(r => r.json()).catch(() => null);
}
const page = targets.find(t => t.type === "page");
const ws = new WebSocket(page.webSocketDebuggerUrl);
await new Promise(r => ws.addEventListener("open", r));
let id = 0;
const pending = new Map();
ws.addEventListener("message", e => {
    const msg = JSON.parse(e.data);
    if (msg.id && pending.has(msg.id)) { pending.get(msg.id)(msg); pending.delete(msg.id); }
});
const send = (method, params = {}) => new Promise((resolve, reject) => {
    const n = ++id;
    pending.set(n, msg => msg.error ? reject(new Error(method + ": " + msg.error.message)) : resolve(msg.result));
    ws.send(JSON.stringify({ id: n, method, params }));
});
const run = async expression => {
    const r = await send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true });
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? expression);
    return r.result.value;
};
const waitFor = async (expression, timeout = 60000) => {
    const end = Date.now() + timeout;
    while (Date.now() < end) {
        if (await run(expression).catch(() => false)) return;
        await sleep(250);
    }
    throw new Error("timeout: " + expression);
};
const go = async url => { await send("Page.navigate", { url }); await sleep(1500); };
const shot = async name => {
    await sleep(600);
    const { data } = await send("Page.captureScreenshot", { format: "png" });
    writeFileSync(join(out, name), Buffer.from(data, "base64"));
    console.log("saved", name);
};
const ask = async question => {
    await run(`(() => { const q = document.getElementById("question"); q.value = ${JSON.stringify(question)};
        document.getElementById("question-form").requestSubmit(); return true; })()`);
    await sleep(500);
    await waitFor(`document.getElementById("chat-status").textContent === ""`, 120000);
    await sleep(800);
};

try {
    await send("Page.enable");
    await send("Emulation.setDeviceMetricsOverride", { width: 1440, height: 900, deviceScaleFactor: 2, mobile: false });

    await go(BASE + "/");
    await waitFor(`!!document.getElementById("haslo")`);
    await run(`(() => { document.getElementById("login").value = "pokaz";
        document.getElementById("haslo").value = ${JSON.stringify(process.env.PASS)};
        document.querySelector("form").requestSubmit(); return true; })()`);
    await sleep(2500);
    await shot("01-portal.png");

    await go(BASE + "/asystent/");
    await waitFor(`!document.getElementById("workspace").hidden`);
    await ask("W jakim terminie składa się reklamację u Hydronetu?");
    await shot("02-fakty-sprzecznosci.png");

    await ask("A dla Pensjonatu Jakubowski?");
    await ask("A okres wypowiedzenia?");
    await run(`document.getElementById("chat-scroll").scrollTop = 1e6`);
    await shot("03-pytania-uzupelniajace.png");

    await go(BASE + "/asystent/");
    await waitFor(`!document.getElementById("workspace").hidden`);
    await ask("Kto rozstrzyga spory z Hydronet s.c.?");
    await run(`document.querySelector(".source-chip")?.click(); true`);
    await shot("04-odpowiedz-modelu.png");

    await run(`(() => { const s = document.getElementById("client");
        s.value = [...s.options].find(o => o.text === "Hydronet s.c.").value;
        s.dispatchEvent(new Event("change", { bubbles: true })); return true; })()`);
    await sleep(1500);
    await run(`document.getElementById("facts-tab").click(); true`);
    await sleep(1500);
    await shot("05-parametry-umowy.png");
} finally {
    ws.close();
    chrome.kill();
}
