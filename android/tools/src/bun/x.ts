// `bun x pakiet …` i `bun run polecenie` z node_modules/.bin: na wyjściu „liczba zużytych argumentów, spacja, plik” albo nic; `links node_modules` tworzy .bin bez dowiązań (launcher.sh).
declare const require: NodeJS.Require;   // no imports: Bun runs the file as it is

interface Package { bin?: string | Record<string, unknown>; scripts?: Record<string, unknown>; dependencies?: Record<string, string> }

const fs = require("node:fs") as typeof import("node:fs"), path = require("node:path") as typeof import("node:path");
const args = process.argv.slice(2);
const json = (f: string): Package | null => { try { return JSON.parse(fs.readFileSync(f, "utf8")); } catch { return null; } };
const up = (name: string) => { for (let d = process.cwd(); ; d = path.dirname(d)) { const f = path.join(d, name); if (fs.existsSync(f)) return f; if (d === path.dirname(d)) return null; } };
const fail: (text: string) => never = (text) => { console.error("error: " + text); process.exit(1); };
const found = (used: number, file: string): never => { fs.writeSync(1, used + " " + fs.realpathSync(file)); process.exit(0); };
const local = (name: string) => /^[\w.-]+$/.test(name) && up("node_modules/.bin/" + name);

if (args[0] === "links") {
  const root = args[1] ?? "", bin = path.join(root, ".bin"), dirs = (d: string) => { try { return fs.readdirSync(d).filter((n) => !n.startsWith(".")); } catch { return []; } };
  const packs = dirs(root).flatMap((n) => (n.startsWith("@") ? dirs(path.join(root, n)).map((m) => n + "/" + m) : n)), text: Record<string, string> = {};
  for (const pack of packs) {
    const own = json(path.join(root, pack, "package.json"))?.bin;
    for (const [key, file] of Object.entries(typeof own === "string" ? { [pack]: own } : own ?? {})) {
      const name = path.posix.basename(key), target = path.posix.join(pack, String(file));
      if (!/^[\w.-]+$/.test(name) || /["$`\\\n]/.test(target) || target.startsWith("..")) continue;
      let head = "";
      try { head = fs.readFileSync(path.join(root, target)).subarray(0, 200).toString("latin1").split("\n")[0]!; } catch { continue; }
      const program = head.startsWith("\x7fELF") || (head.startsWith("#!") && !/node|bun/.test(head)) ? "bun-file" : "node";
      text[name] = '#!/bin/sh\nexec ' + program + ' "${0%/*}/../' + target + '" "$@"\n';
    }
  }
  if (Object.keys(text).length === 0) process.exit(0);
  try {
    fs.mkdirSync(bin, { recursive: true });
    for (const [name, body] of Object.entries(text)) fs.writeFileSync(path.join(bin, name), body);
    fs.writeFileSync(path.join(bin, ".links"), "");
  } catch {}   // folder tylko do odczytu: bez poleceń z .bin
  process.exit(0);
}

if (args[0] !== "x") {
  const used = args[0] === "run" ? 2 : 1, name = args[used - 1] ?? "";
  const scripts = json(up("package.json") ?? "")?.scripts;
  const file = !(scripts && Object.hasOwn(scripts, name)) && local(name);
  if (file) found(used, file);
  process.exit(0);
}

let i = 1, from: string | undefined, install = true;
for (; i < args.length && args[i]!.startsWith("-"); i++) {
  const arg = args[i]!;
  if (arg === "-p" || arg === "--package") from = args[++i];
  else if (arg.startsWith("--package=")) from = arg.slice(10);
  else if (arg === "--no-install") install = false;
}
const target = args[i++] ?? fail("bun x <package>[@version] [arguments]");
const at = target.indexOf("@", 1), plain = at < 0 ? target : target.slice(0, at), name = path.posix.basename(plain);
const near = at < 0 && !from && local(name);
if (near) found(i, near);
if (!install) fail(target + " is not installed");

// pakiet w pamięci aplikacji; bez dokładnej wersji pobierany od nowa po dobie
const spec = from ?? target;
if (/^\.*$/.test(spec)) fail("wrong package name");
const dir = path.join(process.env.HOME!, "bunx", spec.replace(/[^\w.@-]/g, "+")), own = path.join(dir, "package.json");
const fixed = /@\d+\.\d+\.\d+/.test(spec), ready = path.join(dir, ".ready");
if (!fs.existsSync(ready) || (!fixed && Date.now() - fs.statSync(ready).mtimeMs > 864e5)) {
  const next = dir + "+new", drop = (d: string) => fs.rmSync(d, { recursive: true, force: true });   // starsza kopia zostaje, dopóki nowa nie jest gotowa (brak sieci)
  drop(next);
  fs.mkdirSync(next, { recursive: true });
  fs.writeFileSync(path.join(next, "package.json"), "{}");
  const r = Bun.spawnSync([process.execPath, "add", spec], { cwd: next, stdin: "ignore", stdout: "pipe", stderr: "pipe" });
  if (r.exitCode === 0) {
    fs.writeFileSync(path.join(next, ".ready"), "");
    drop(dir);
    fs.renameSync(next, dir);
  } else {
    drop(next);
    if (!fs.existsSync(ready)) { process.stderr.write(r.stderr); process.exit(1); }
  }
}
const pack = Object.keys(json(own)?.dependencies ?? {})[0] ?? spec, root = path.join(dir, "node_modules", pack);
const bin = json(path.join(root, "package.json"))?.bin, list = typeof bin === "string" ? { [path.posix.basename(pack)]: bin } : bin ?? {};
const file = list[from ? target : name] ?? (Object.keys(list).length === 1 ? Object.values(list)[0] : null) ?? fail(spec + " has no command " + (from ? target : name) + (Object.keys(list).length ? " (" + Object.keys(list).join(", ") + ")" : ""));
found(i, path.join(root, String(file)));
