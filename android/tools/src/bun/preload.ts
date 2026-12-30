// Każdy proces Buna w aplikacji (BUN_OPTIONS, tools/Bun.kt): ścieżka programu i uruchamianie plików, których Android nie uruchomi wprost (child_process też woła Bun.spawn).
declare const require: NodeJS.Require;   // no imports: Bun runs the file as it is
type Env = Record<string, string | undefined>;
interface Options { cmd?: string[]; cwd?: string; env?: Env; argv0?: string }
type Spawn = (first: string[] | Options, second?: Options) => unknown;

{
  const { BUN_DIR, BUN_REAL, BUN_LD, BUN_OPTIONS, CODE_IDE_RUN } = process.env as Record<string, string>, bin = BUN_DIR + "/bin/", path = require("node:path") as typeof import("node:path"), fs = require("node:fs") as typeof import("node:fs");
  process.execPath = process.argv[0] = bin + "bun";
  process.argv0 = "bun";
  const system = /^\/(system|apex|vendor|product)\//, launcher = fs.realpathSync(bin + "bun");
  // w pamięci telefonu pliki nie mają prawa wykonywania
  const which = (name: string, PATH: string, cwd?: string) => Bun.which(name, { PATH, ...(cwd && { cwd }) }) ?? PATH.split(":").filter((d) => d.endsWith("/node_modules/.bin")).map((d) => d + "/" + name).find((f) => fs.existsSync(f));
  const command = ([name = "", ...rest]: string[], cwd?: string, env?: Env): string[] => {
    name = String(name);
    if (/^(\/usr)?(\/bin\/)?(ba)?sh$/.test(name)) return [bin + "sh", ...rest];
    if (/^(\/usr)?\/bin\/env$/.test(name) || system.test(name)) return [name, ...rest];
    let file: string = name.includes("/") ? path.resolve(cwd ?? ".", name) : which(name, env?.PATH ?? process.env.PATH ?? "", cwd) ?? "";
    try { file = fs.realpathSync(file); if (!fs.statSync(file).isFile()) return [name, ...rest]; } catch { return [name, ...rest]; }
    return file === launcher || system.test(file) ? [name, ...rest] : [bin + "bun-file", file, ...rest];
  };
  const bun = Bun as unknown as Record<"spawn" | "spawnSync", Spawn>;
  for (const key of ["spawn", "spawnSync"] as const) {
    const native = bun[key];
    bun[key] = (first, second) => {
      const o: Options = { ...(Array.isArray(first) ? second : first) }, cmd = Array.isArray(first) ? first : o.cmd;
      if (!Array.isArray(cmd) || cmd.length === 0) return native.call(Bun, first, second);
      if (o.env) o.env = { ...o.env, BUN_DIR, BUN_REAL, BUN_LD, BUN_OPTIONS, ...(CODE_IDE_RUN && { CODE_IDE_RUN }) };
      o.cmd = command(cmd, o.cwd, o.env);
      if (o.cmd[0] !== cmd[0]) delete o.argv0;
      return native.call(Bun, o);
    };
  }
}
