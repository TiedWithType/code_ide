// `bun x pakiet …` i `bun run polecenie` z node_modules/.bin: na wyjściu „liczba zużytych argumentów, spacja, plik” albo nic (launcher.sh).
const fs = require("node:fs"), path = require("node:path");
const args = process.argv.slice(2);
const json = (f) => { try { return JSON.parse(fs.readFileSync(f, "utf8")); } catch { return null; } };
const up = (name) => { for (let d = process.cwd(); ; d = path.dirname(d)) { const f = path.join(d, name); if (fs.existsSync(f)) return f; if (d === path.dirname(d)) return null; } };
const fail = (text) => { console.error("error: " + text); process.exit(1); };
const found = (used, file) => { fs.writeSync(1, used + " " + fs.realpathSync(file)); process.exit(0); };
const local = (name) => /^[\w.-]+$/.test(name) && up("node_modules/.bin/" + name);

if (args[0] !== "x") {
  const used = args[0] === "run" ? 2 : 1, name = args[used - 1];
  const scripts = json(up("package.json") ?? "")?.scripts;
  const file = !(scripts && Object.hasOwn(scripts, name)) && local(name);
  if (file) found(used, file);
  process.exit(0);
}

let i = 1, from = null, install = true;
for (; i < args.length && args[i].startsWith("-"); i++) {
  if (args[i] === "-p" || args[i] === "--package") from = args[++i];
  else if (args[i].startsWith("--package=")) from = args[i].slice(10);
  else if (args[i] === "--no-install") install = false;
}
const target = args[i++];
if (!target) fail("bun x <package>[@version] [arguments]");
const at = target.indexOf("@", 1), plain = at < 0 ? target : target.slice(0, at), name = plain.split("/").pop();
const near = at < 0 && !from && local(name);
if (near) found(i, near);
if (!install) fail(target + " is not installed");

// pakiet w pamięci aplikacji; bez dokładnej wersji pobierany od nowa po dobie
const spec = from ?? target, dir = path.join(process.env.HOME, "bunx", spec.replace(/[^\w.@-]/g, "+")), own = path.join(dir, "package.json");
const fixed = /@\d+\.\d+\.\d+/.test(spec), ready = path.join(dir, ".ready");
if (!fs.existsSync(ready) || (!fixed && Date.now() - fs.statSync(ready).mtimeMs > 864e5)) {
  fs.rmSync(dir, { recursive: true, force: true });
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(own, "{}");
  const r = Bun.spawnSync([process.execPath, "add", spec], { cwd: dir, stdin: "ignore", stdout: "pipe", stderr: "pipe" });
  if (r.exitCode !== 0) { fs.rmSync(dir, { recursive: true, force: true }); process.stderr.write(r.stderr); process.exit(1); }
  fs.writeFileSync(ready, "");
}
const pack = Object.keys(json(own)?.dependencies ?? {})[0] ?? spec, root = path.join(dir, "node_modules", pack);
const bin = json(path.join(root, "package.json"))?.bin, list = typeof bin === "string" ? { [pack.split("/").pop()]: bin } : bin ?? {};
const file = list[from ? target : name] ?? (Object.keys(list).length === 1 ? Object.values(list)[0] : null);
if (!file) fail(spec + " has no command " + (from ? target : name) + (Object.keys(list).length ? " (" + Object.keys(list).join(", ") + ")" : ""));
found(i, path.join(root, file));
