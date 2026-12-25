/*!
Prettier 3.10.3 (prettier.js and the plugins next to it: official files, unchanged)

Copyright © James Long and contributors

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
*/
(() => {
  // src/tool.ts
  function offsets(text, script) {
    const starts = [0];
    for (const m of text.matchAll(script ? /\r\n|[\n\r\u2028\u2029]/g : /\r\n|[\n\r]/g))
      starts.push(m.index + m[0].length);
    return (line, column) => Math.min(text.length, (starts[Math.max(0, Math.min(line, starts.length) - 1)] ?? 0) + Math.max(0, column));
  }
  function word(text, at) {
    let start = Math.max(0, Math.min(at, text.length));
    if (start === text.length || /\s/.test(text.charAt(start))) {
      while (start > 0 && (start === text.length || /\s/.test(text.charAt(start))))
        start--;
      return [start, Math.min(text.length, start + 1)];
    }
    const m = /^[\p{L}\p{N}_$]+/u.exec(text.slice(start, start + 100));
    return [start, start + (m ? m[0].length : 1)];
  }
  var SYNTAX = [
    [/^Unexpected end of (file|input)\b.*/i, "Nieoczekiwany koniec pliku"],
    [/^Unexpected token, expected "(.+)"\.?$/i, "Błąd składni, oczekiwano „$1”"],
    [/^'(.+)' expected\.?$/, "Oczekiwano „$1”"],
    [/^Unexpected token[:,]? ['"“]?(.+?)['"”]?\.?$/i, "Nieoczekiwane „$1”"],
    [/^Unexpected token\.?$/i, "Nieoczekiwany znak"],
    [/^Unexpected (character|keyword|reserved word) ['"“](.+?)['"”]\.?.*$/i, "Nieoczekiwane „$2”"],
    [/^Missing semicolon\.?.*$/i, "Brakuje średnika"],
    [/^Unterminated string (constant|literal)\.?$/i, "Niezamknięty tekst"],
    [/^Unterminated template( literal)?\.?$/i, "Niezamknięty szablon `…`"],
    [/^Unterminated comment\.?$|^Unclosed comment$/i, "Niezamknięty komentarz"],
    [/^Unterminated regular expression( literal)?\.?$/i, "Niezamknięte wyrażenie regularne"],
    [/^Unclosed block$/i, "Niezamknięty blok"],
    [/^Missing closing \}$/i, "Niezamknięty blok"],
    [/^Missing opening \{$/i, "Zbędne „}”"],
    [/^Missing closing (.)$/i, "Brakuje „$1”"],
    [/^"?(.+?)"? is expected$/i, "Oczekiwano „$1”"],
    [/^Unexpected input$/i, "Nieoczekiwany znak"],
    [/^Unclosed string$/i, "Niezamknięty tekst"],
    [/^Unclosed bracket$/i, "Niezamknięty nawias"],
    [/^Unexpected \}$/i, "Zbędne „}”"],
    [/^Unknown word\b ?(.*)$/i, "Nieznane słowo $1"],
    [/^Identifier ['"](.+?)['"] has already been declared\.?.*$/i, "„$1” już zadeklarowano"],
    [/^(Expression|Type|Declaration or statement|Statement|Property assignment|Identifier|Argument expression) expected\.?$/i, "Błąd składni, brakuje dalszej części"],
    [/^Unexpected closing tag "(.+?)".*$/i, "Zbędny znacznik zamykający „$1”"],
    [/^Unclosed element "(.+?)".*$/i, "Niezamknięty znacznik „$1”"],
    [/^JSX element '(.+?)' has no corresponding closing tag\.?$/i, "Niezamknięty znacznik „$1”"]
  ];
  function syntaxMessage(message, lang) {
    const text = message.replace(/^(Parsing error|\w*Syntax ?Error):\s*/, "").split(`
`)[0].replace(/\s*\(\d+:\d+\)\s*$/, "").trim();
    if (lang === "pl") {
      for (const [from, to] of SYNTAX)
        if (from.test(text))
          return text.replace(from, to).trim();
    }
    return text;
  }

  // src/prettier.ts
  var PARSERS = {
    javascript: "babel",
    jsx: "babel",
    typescript: "typescript",
    tsx: "typescript",
    json: "json",
    jsonc: "jsonc",
    json5: "json5",
    css: "css",
    scss: "scss",
    less: "less",
    "css-plus": "scss",
    html: "html",
    vue: "vue",
    markdown: "markdown",
    yaml: "yaml",
    graphql: "graphql"
  };
  var STRINGIFY = new Set(["package.json", "package-lock.json", "composer.json"]);
  var RANGES = new Set(["babel", "typescript", "json", "jsonc", "json5", "json-stringify", "graphql"]);
  var ALLOWED = new Set([
    "printWidth",
    "tabWidth",
    "useTabs",
    "semi",
    "singleQuote",
    "jsxSingleQuote",
    "quoteProps",
    "trailingComma",
    "bracketSpacing",
    "objectWrap",
    "bracketSameLine",
    "arrowParens",
    "proseWrap",
    "htmlWhitespaceSensitivity",
    "vueIndentScriptAndStyle",
    "endOfLine",
    "embeddedLanguageFormatting",
    "singleAttributePerLine",
    "experimentalTernaries",
    "experimentalOperatorPosition"
  ]);

  class ConfigError extends Error {
  }
  var isObject = (v) => typeof v === "object" && v !== null && !Array.isArray(v);
  function yaml(text) {
    const out = {};
    for (const line of text.split(/\r?\n/)) {
      if (/^\s*(#.*)?$|^---\s*$|^\s/.test(line))
        continue;
      const m = /^["']?([\w-]+)["']?\s*:\s*(.*?)\s*(?:\s#.*)?$/.exec(line);
      if (!m)
        throw new ConfigError(line.trim().slice(0, 60));
      const v = m[2].replace(/^(["'])(.*)\1$/, "$2");
      out[m[1]] = v === "true" ? true : v === "false" ? false : /^\d+$/.test(v) ? Number(v) : v;
    }
    return out;
  }
  function matches(glob, name) {
    if (glob.length > 200)
      return false;
    const source = glob.slice(glob.lastIndexOf("/") + 1).replace(/[.+^$()|[\]\\]/g, "\\$&").replace(/\*+/g, "*").replace(/[*?]/g, (c) => c === "*" ? "[^]*" : "[^]").replace(/\{([^{}]*)\}/g, (_, list) => `(?:${list.split(",").join("|")})`).replace(/[{}]/g, "\\$&");
    return new RegExp(`^${source}$`).test(name);
  }
  function project(config, name) {
    if (!config.text.trim())
      return {};
    let data;
    if (/^\s*\{/.test(config.text))
      try {
        data = JSON.parse(config.text);
      } catch (e) {
        throw new ConfigError(e.message);
      }
    else
      data = yaml(config.text);
    if (!isObject(data))
      throw new ConfigError("?");
    const out = {};
    const add = (from) => {
      for (const k of Object.keys(from))
        if (ALLOWED.has(k))
          out[k] = from[k];
    };
    add(data);
    for (const o of Array.isArray(data["overrides"]) ? data["overrides"] : []) {
      if (!isObject(o) || !isObject(o["options"]))
        continue;
      const list = (v) => (Array.isArray(v) ? v : [v]).filter((s) => typeof s === "string");
      if (list(o["files"]).some((g) => matches(g, name)) && !list(o["excludeFiles"]).some((g) => matches(g, name)))
        add(o["options"]);
    }
    return out;
  }
  function options(r) {
    const parser = r.language === "json" && STRINGIFY.has(r.name) ? "json-stringify" : PARSERS[r.language];
    const indent = r.settings["indent"];
    const unit = indent === "tab" ? "\t" : indent === "2" || indent === "4" ? " ".repeat(Number(indent)) : r.indent;
    const width = Number(r.settings["width"]);
    const own = r.config && r.settings["project"] !== false ? project(r.config, r.name) : { useTabs: unit.startsWith("\t"), tabWidth: unit.startsWith("\t") ? r.tabSize : unit.length || 2, printWidth: width > 0 ? width : 80 };
    return {
      parser,
      plugins: Object.values(globalThis.prettierPlugins),
      filepath: r.language === "tsx" ? "file.tsx" : r.language === "typescript" ? "file.ts" : undefined,
      endOfLine: r.text.includes(`\r
`) ? "crlf" : "lf",
      ...own
    };
  }
  function failure(e, r) {
    const loc = e.loc;
    const from = loc?.start ?? (loc?.line ? loc : undefined);
    if (!from)
      return null;
    const at = offsets(r.text, false);
    const start = at(from.line, from.column - 1);
    const end = loc?.end ? at(loc.end.line, loc.end.column - 1) : start;
    const line = /[\r\n]/.exec(r.text.slice(start, end));
    const [a, b] = end > start && line?.index !== 0 ? [start, line ? start + line.index : end] : word(r.text, start);
    return { message: syntaxMessage(e.message, r.lang), start: a, end: b };
  }
  function error(e, r) {
    if (e instanceof ConfigError)
      return { error: { code: "config", message: e.message } };
    const at = failure(e, r);
    return { error: at ? { code: "syntax", ...at } : { code: r.config ? "config" : "syntax", message: String(e?.message ?? e).split(`
`)[0] } };
  }
  async function lines(r, o) {
    const start = Math.max(r.text.lastIndexOf(`
`, r.start - 1) + 1, 0);
    let end = r.end;
    if (end > start && r.text[end - 1] === `
`)
      end--;
    const next = r.text.indexOf(`
`, end);
    end = next < 0 ? r.text.length : next;
    const part = r.text.slice(start, end);
    if (o["parser"] === "vue" || /<(pre|textarea|script|style)\b/i.test(part))
      return { error: { code: "selection", message: "" } };
    const rows = part.split(`
`).filter((l) => l.trim());
    if (!rows.length)
      return { text: r.text };
    const base = rows.map((l) => /^[ \t]*/.exec(l)[0]).reduce((a, b) => {
      let i = 0;
      while (i < a.length && a[i] === b[i])
        i++;
      return a.slice(0, i);
    });
    const own = part.split(`
`).map((l) => l.startsWith(base) ? l.slice(base.length) : l.trimStart()).join(`
`);
    let out;
    try {
      out = await globalThis.prettier.format(own, o);
    } catch {
      return { error: { code: "selection", message: "" } };
    }
    const eol = o["endOfLine"] === "crlf" ? `\r
` : `
`;
    out = out.replace(/[\r\n]+$/, "").split(eol).map((l) => l && base + l).join(eol);
    return { text: r.text.slice(0, start) + out + (part.endsWith("\r") ? "\r" : "") + r.text.slice(end) };
  }
  globalThis.tool = {
    async format(r) {
      if (!PARSERS[r.language])
        return { error: { code: "language", message: r.language } };
      try {
        const o = options(r);
        if (r.start < r.end && !RANGES.has(o["parser"]))
          return await lines(r, o);
        return { text: await globalThis.prettier.format(r.text, r.start < r.end ? { ...o, rangeStart: r.start, rangeEnd: r.end } : o) };
      } catch (e) {
        return error(e, r);
      }
    },
    async check(r) {
      if (!PARSERS[r.language])
        return [];
      try {
        await globalThis.prettier.__debug.parse(r.text, { ...options({ ...r, config: null }) }, { massage: false });
      } catch (e) {
        const at = failure(e, r);
        return at ? [{ ...at, severity: "error" }] : [];
      }
      return [];
    }
  };
})();
