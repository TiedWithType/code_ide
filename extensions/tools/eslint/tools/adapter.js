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

  // src/messages.ts
  var name = (m, i = 0) => [...m.matchAll(/'([^']*)'/g)][i]?.[1] ?? "?";
  var part = (m, r) => r.exec(m)?.[1] ?? "?";
  function atRule(m) {
    const rule = "@" + part(m, /at-rule '@([\w-]+)'/i);
    if (m.startsWith("Unknown at-rule"))
      return `Nieznana reguła „${rule}”`;
    if (m.startsWith("Unknown descriptor"))
      return `Nieznana właściwość „${name(m)}” w ${rule}`;
    if (m.startsWith("Invalid value"))
      return `Błędna wartość „${part(m, /^Invalid value '(.*)' for descriptor/s)}” w ${rule}`;
    if (m.startsWith("Invalid prelude"))
      return `Błędny zapis „${part(m, /^Invalid prelude '(.*)' found/s)}” w ${rule}`;
    if (m.startsWith("Invalid @charset"))
      return "Błędny zapis @charset";
    return /should not/.test(m) ? `${rule} nie przyjmuje parametrów` : `Brakuje parametru ${rule}`;
  }
  function property(m) {
    if (m.startsWith("Unknown property"))
      return `Nieznana właściwość „${name(m)}”`;
    const value = part(m, /^Invalid value '(.*)' for property/s), of = part(m, /for property '([^']*)'/);
    return value ? `Błędna wartość „${value}” dla ${of}` : `Brakuje wartości dla ${of}`;
  }
  var KINDS = { Property: "Właściwość", Value: "Wartość", "At-rule": "Reguła", Function: "Funkcja", Media: "Warunek", Selector: "Selektor", Unit: "Jednostka" };
  var baseline = (m) => `${KINDS[/^[\w-]+/.exec(m)?.[0] ?? ""] ?? ""} „${name(m)}” nie działa jeszcze we wszystkich przeglądarkach`;
  var messages = {
    "constructor-super": (m) => /not a constructor/.test(m) ? "super(): klasa bazowa nie jest konstruktorem" : /duplicate/.test(m) ? "super() wywołano drugi raz" : "Brakuje wywołania super()",
    "css/font-family-fallbacks": (m) => /fallback/.test(m) ? "Dodaj czcionki zapasowe, na końcu ogólną, np. sans-serif" : "Na końcu dodaj ogólną czcionkę, np. sans-serif",
    "css/no-duplicate-imports": (m) => `Powtórzony import „${name(m)}”`,
    "css/no-duplicate-keyframe-selectors": (m) => `Powtórzony krok animacji „${name(m)}”`,
    "css/no-empty-blocks": () => "Pusta reguła",
    "css/no-important": () => "Użyte !important",
    "css/no-invalid-at-rule-placement": (m) => /@charset must/.test(m) ? "@charset musi być na samym początku pliku" : /@import must/.test(m) ? "@import musi być przed innymi regułami" : "@namespace musi być przed innymi regułami",
    "css/no-invalid-at-rules": atRule,
    "css/no-invalid-named-grid-areas": (m) => /at least one/.test(m) ? "Pusty obszar siatki" : /same number/.test(m) ? "Wiersze siatki mają różną liczbę pól" : `Obszar „${name(m)}” musi być prostokątem`,
    "css/no-invalid-properties": property,
    "css/no-unmatchable-selectors": (m) => `Selektor „${name(m)}” nigdy nie pasuje`,
    "css/use-baseline": baseline,
    "eqeqeq": (m) => `Użyj „${name(m)}” zamiast „${name(m, 1)}”`,
    "getter-return": () => "Getter nie zwraca wartości",
    "no-async-promise-executor": () => "Funkcja przekazana do Promise nie powinna być async",
    "no-class-assign": (m) => `Przypisanie do klasy „${name(m)}”`,
    "no-cond-assign": () => "Przypisanie w warunku, może miało być porównanie",
    "no-console": () => "Pozostawione wywołanie console",
    "no-const-assign": (m) => `„${name(m)}” to stała, nie można jej zmienić`,
    "no-constant-condition": () => "Warunek ma zawsze tę samą wartość",
    "no-debugger": () => "Pozostawiona instrukcja debugger",
    "no-dupe-args": (m) => `Powtórzony parametr „${name(m)}”`,
    "no-dupe-class-members": (m) => `Powtórzona nazwa w klasie: „${name(m)}”`,
    "no-dupe-else-if": () => "Ten warunek był już wcześniej, gałąź nigdy się nie wykona",
    "no-dupe-keys": (m) => `Powtórzony klucz „${name(m)}”`,
    "no-duplicate-case": () => "Powtórzona wartość case",
    "no-empty": () => "Pusty blok",
    "no-empty-pattern": () => "Pusta destrukturyzacja",
    "no-eval": () => "eval może być niebezpieczne",
    "no-fallthrough": () => "Brakuje break przed następnym case",
    "no-func-assign": (m) => `Przypisanie do funkcji „${name(m)}”`,
    "no-import-assign": (m) => `„${name(m)}” z importu jest tylko do odczytu`,
    "no-invalid-regexp": (m) => "Błędne wyrażenie regularne: " + m.replace(/\.$/, ""),
    "no-loss-of-precision": () => "Liczba straci dokładność",
    "no-obj-calls": (m) => `„${name(m)}” nie jest funkcją`,
    "no-redeclare": (m) => `„${name(m)}” już zadeklarowano`,
    "no-self-assign": (m) => `„${name(m)}” przypisane samo do siebie`,
    "no-self-compare": () => "Porównanie wartości z nią samą",
    "no-setter-return": () => "Setter nie może zwracać wartości",
    "no-shadow": (m) => `„${name(m)}” zasłania zmienną z zewnątrz`,
    "no-sparse-arrays": () => "Zbędny przecinek w tablicy",
    "no-this-before-super": (m) => `„${name(m)}” użyte przed super()`,
    "no-undef": (m) => `„${name(m)}” nie jest zdefiniowane`,
    "no-unreachable": () => "Ten kod nigdy się nie wykona",
    "no-unsafe-finally": () => "Ta instrukcja w finally zastąpi wynik try albo catch",
    "no-unsafe-negation": (m) => `Zaprzeczona jest tylko lewa strona „${name(m)}”`,
    "no-unsafe-optional-chaining": () => "Wynik ?. może być undefined i spowoduje błąd",
    "no-unused-labels": () => "Nieużywana etykieta",
    "no-unused-vars": (m) => /is assigned/.test(m) ? `„${name(m)}” ma wartość, ale nie jest używane` : `„${name(m)}” nie jest używane`,
    "no-useless-escape": (m) => `Zbędny ukośnik: ${m.slice(m.indexOf("\\")).replace(/\.$/, "")}`,
    "no-var": () => "Użyj let albo const zamiast var",
    "prefer-const": (m) => `„${name(m)}” się nie zmienia, użyj const`,
    "use-isnan": (m) => /switch|case|indexOf|method/.test(m) ? "NaN nie jest równe niczemu, użyj Number.isNaN()" : "Porównanie z NaN zawsze da false, użyj Number.isNaN()",
    "valid-typeof": () => "typeof nigdy nie zwraca takiej wartości"
  };

  // src/eslint.ts
  var ERRORS = new Set([
    "constructor-super",
    "getter-return",
    "no-const-assign",
    "no-dupe-args",
    "no-dupe-class-members",
    "no-dupe-keys",
    "no-func-assign",
    "no-import-assign",
    "no-invalid-regexp",
    "no-obj-calls",
    "no-redeclare",
    "no-setter-return",
    "no-this-before-super",
    "no-undef",
    "no-unsafe-optional-chaining",
    "use-isnan",
    "valid-typeof",
    "css/no-invalid-at-rule-placement",
    "css/no-invalid-named-grid-areas"
  ]);
  var NOT_TYPESCRIPT = new Set(["no-undef", "no-redeclare", "no-dupe-class-members"]);
  var UNUSED = "no-unused-vars";
  var TYPED = "@typescript-eslint/" + UNUSED;
  var AT_RULES = /^Unknown at-rule '@(tailwind|apply|theme|config|plugin|source|utility|variant|custom-variant|reference|screen|responsive|variants|custom-media|custom-selector|mixin|define-mixin|include)'/;
  function unsure(text, start, message) {
    if (/^Unknown property '-|^Invalid value '-(webkit|moz|ms|o)-|for property '-/.test(message))
      return true;
    if (!message.startsWith("Invalid value"))
      return false;
    const from = Math.max(text.lastIndexOf(";", start - 1), text.lastIndexOf("{", start - 1)) + 1;
    return /\b(var|env|attr)\(/i.test(/^[^;}]*/.exec(text.slice(from, from + 5000))[0]);
  }
  var MAX = 500;
  function kind(r) {
    if (/\.[mc]ts$|\.mjs$/i.test(r.name) || r.language !== "javascript")
      return "module";
    if (/\.cjs$/i.test(r.name))
      return "commonjs";
    if (/^\s*(import\b\s*[\w${*'"]|export\b)/m.test(r.text))
      return "module";
    return /\bmodule\.exports\b|\bexports\.\w|\brequire\s*\(/.test(r.text) ? "commonjs" : "script";
  }
  function config(r, sourceType) {
    const ts = r.language === "typescript" || r.language === "tsx";
    const picked = Array.isArray(r.settings["rules"]) ? r.settings["rules"] : [];
    const rules = {};
    for (const id of picked) {
      if (!Object.hasOwn(messages, id) || ts && NOT_TYPESCRIPT.has(id))
        continue;
      const level = ERRORS.has(id) ? "error" : "warn";
      if (id === UNUSED)
        rules[ts ? TYPED : id] = [level, {
          vars: sourceType === "script" ? "local" : "all",
          args: "after-used",
          caughtErrors: "none",
          ignoreRestSiblings: true,
          varsIgnorePattern: "^(_|React$)",
          argsIgnorePattern: "^_"
        }];
      else if (id === "no-redeclare")
        rules[id] = [level, { builtinGlobals: false }];
      else if (id === "no-empty")
        rules[id] = [level, { allowEmptyCatch: true }];
      else if (id === "eqeqeq")
        rules[id] = [level, "always", { null: "ignore" }];
      else if (id === "prefer-const")
        rules[id] = [level, { destructuring: "all" }];
      else if (id === "no-constant-condition")
        rules[id] = [level, { checkLoops: "allExceptWhileTrue" }];
      else
        rules[id] = level;
    }
    return [{
      files: ["**/*.{js,jsx,ts,tsx}"],
      languageOptions: {
        ecmaVersion: "latest",
        sourceType,
        globals: globalThis.eslint.globals,
        ...ts ? { parser: globalThis.eslintTypeScript.parser } : {},
        parserOptions: { ecmaFeatures: { jsx: r.language !== "typescript" } }
      },
      linterOptions: { reportUnusedDisableDirectives: "off" },
      ...ts ? { plugins: { "@typescript-eslint": globalThis.eslintTypeScript.plugin } } : {},
      rules
    }];
  }
  function cssConfig(r) {
    const rules = {};
    for (const id of Array.isArray(r.settings["css"]) ? r.settings["css"] : []) {
      if (!id.startsWith("css/") || !Object.hasOwn(messages, id))
        continue;
      const level = ERRORS.has(id) ? "error" : "warn";
      rules[id] = id === "css/no-invalid-properties" ? [level, { allowUnknownVariables: true }] : level;
    }
    return [{ files: ["**/*.css"], plugins: { css: globalThis.eslintCss }, language: "css/css", linterOptions: { reportUnusedDisableDirectives: "off" }, rules }];
  }
  globalThis.tool = {
    check(r) {
      const css = r.language === "css";
      const linter = new globalThis.eslint.Linter({ configType: "flat" });
      const ext = { typescript: "ts", tsx: "tsx", jsx: "jsx" }[r.language] ?? "js";
      const run = (type) => linter.verify(r.text, config(r, type), { filename: "file." + ext });
      const type = css ? "script" : kind(r);
      let found = css ? linter.verify(r.text, cssConfig(r), { filename: "file.css" }) : run(type);
      if (css && found.some((m) => m.fatal))
        found = found.filter((m) => m.fatal).slice(0, 1);
      if (!css && type === "script" && found.some((m) => m.fatal)) {
        const module = run("module");
        if (!module.some((m) => m.fatal))
          found = module;
      }
      const at = offsets(r.text, !css);
      const out = [];
      for (const m of found) {
        const rule = (m.ruleId ?? "").replace("@typescript-eslint/", "");
        if (!m.fatal && (!Object.hasOwn(messages, rule) || !m.messageId))
          continue;
        if (css && AT_RULES.test(m.message))
          continue;
        let start = at(m.line || 1, (m.column || 1) - 1);
        if (css && m.ruleId === "css/no-invalid-properties" && unsure(r.text, start, m.message))
          continue;
        let end = m.endLine && m.endColumn ? at(m.endLine, m.endColumn - 1) : start;
        const line = /[\r\n]/.exec(r.text.slice(start, end));
        if (line?.index)
          end = start + line.index;
        if (end <= start || line?.index === 0)
          [start, end] = word(r.text, start);
        out.push({ start, end, severity: m.severity === 2 ? "error" : "warning", message: m.fatal ? syntaxMessage(m.message, r.lang) : r.lang === "pl" ? messages[rule](m.message) : m.message, ...rule ? { rule } : {} });
        if (out.length >= MAX)
          break;
      }
      return out;
    }
  };
})();
