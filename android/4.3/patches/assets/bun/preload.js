// Każdy proces Buna w aplikacji (BUN_OPTIONS, tools/Bun.kt): ścieżka programu i uruchamianie plików, których Android nie uruchomi wprost (child_process też woła Bun.spawn).
{
  const { BUN_DIR, BUN_REAL, BUN_LD, BUN_OPTIONS, CODE_IDE_RUN } = process.env, bin = BUN_DIR + "/bin/", path = require("node:path"), fs = require("node:fs");
  process.execPath = process.argv[0] = bin + "bun";
  process.argv0 = "bun";
  const system = /^\/(system|apex|vendor|product)\//, launcher = fs.realpathSync(bin + "bun");
  // w pamięci telefonu pliki nie mają prawa wykonywania
  const which = (name, PATH, cwd) => Bun.which(name, { PATH, cwd }) ?? PATH.split(":").filter((d) => d.endsWith("/node_modules/.bin")).map((d) => d + "/" + name).find((f) => fs.existsSync(f));
  const command = ([name, ...rest], cwd, env) => {
    name = String(name);
    if (/^(\/usr)?(\/bin\/)?(ba)?sh$/.test(name)) return [bin + "sh", ...rest];
    if (/^(\/usr)?\/bin\/env$/.test(name) || system.test(name)) return [name, ...rest];
    let file = name.includes("/") ? path.resolve(cwd ?? ".", name) : which(name, env?.PATH ?? process.env.PATH ?? "", cwd);
    try { file = fs.realpathSync(file); if (!fs.statSync(file).isFile()) return [name, ...rest]; } catch { return [name, ...rest]; }
    return file === launcher || system.test(file) ? [name, ...rest] : [bin + "bun-file", file, ...rest];
  };
  for (const key of ["spawn", "spawnSync"]) {
    const native = Bun[key];
    Bun[key] = (first, second) => {
      const list = Array.isArray(first), o = { ...(list ? second : first) }, cmd = list ? first : o.cmd;
      if (!Array.isArray(cmd) || cmd.length === 0) return native.call(Bun, first, second);
      if (o.env) o.env = { ...o.env, BUN_DIR, BUN_REAL, BUN_LD, BUN_OPTIONS, ...(CODE_IDE_RUN && { CODE_IDE_RUN }) };
      o.cmd = command(cmd, o.cwd, o.env);
      if (o.cmd[0] !== cmd[0]) delete o.argv0;
      return native.call(Bun, o);
    };
  }
}
