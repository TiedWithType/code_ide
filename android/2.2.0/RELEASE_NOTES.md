# Code IDE 2.2.0 “Quill”

[English](#english) · [Polski](#polski)

## English

Code IDE 2.2.0 recognises the language of new files automatically, adds a Symbols list and custom syntax modes, and brings Emmet to JavaScript and TypeScript.

### Highlights

- **Automatic syntax detection:** a new or unnamed file (including `untitled.txt`) gets syntax highlighting from its content — over 30 languages, e.g. PHP, HTML, JSON, Python, Java, Kotlin, JavaScript, TypeScript, Rust, Go, C#, Ruby, SQL, Markdown, Dockerfile. A syntax you choose yourself is never overridden.
- **Symbols:** menu ⋮ → Symbols (Ctrl+Shift+O) lists functions, classes and headings of the current file, with a filter; tap to jump.
- **Custom syntax modes:** import jEdit mode files (XML) under Appearance → Custom syntax modes. They are validated before saving and apply to files matching their name or first-line pattern.
- **Emmet in JavaScript and TypeScript:** abbreviations expand as JSX (`div.card` → `<div className="card"></div>`). Code blocks written for JavaScript also work in TypeScript, JSX and TSX. In JS/TS files the suggestion bar shows code blocks only.
- **Editor:** Ctrl+C/X/V/A from a hardware keyboard, JSON formatting (F6).
- **Themes and fonts:** a theme can list several fonts (the first available one is used); themes can be imported as a ZIP with their fonts; “Manage fonts” and custom syntax modes are at the bottom of Appearance.
- **Fixes:** Handlebars, Jinja, Liquid and Twig highlighting loads on Android again; file and folder names with `/` or `..` are rejected; the text buffer is faster and uses less memory (the file size limit stays at 1 MiB).

Existing files, tabs and settings are preserved when updating from 2.1.0. Minimum Android version: 12 (API 31); target SDK: 34.

## Polski

Code IDE 2.2.0 samo rozpoznaje język nowych plików, dodaje listę symboli i własne tryby składni oraz Emmet w JavaScript i TypeScript.

### Najważniejsze zmiany

- **Automatyczne rozpoznawanie składni:** nowy lub nienazwany plik (także `bez_nazwy.txt`) dostaje kolorowanie na podstawie treści — ponad 30 języków, m.in. PHP, HTML, JSON, Python, Java, Kotlin, JavaScript, TypeScript, Rust, Go, C#, Ruby, SQL, Markdown, Dockerfile. Składnia wybrana ręcznie nie jest nadpisywana.
- **Symbole:** menu ⋮ → Symbole (Ctrl+Shift+O) pokazuje funkcje, klasy i nagłówki bieżącego pliku z filtrem; dotknięcie przenosi do miejsca w kodzie.
- **Własne tryby składni:** import plików trybów jEdit (XML) w Wygląd → Własne tryby składni. Tryb jest sprawdzany przed zapisem i działa dla plików pasujących do wzorca nazwy lub pierwszej linii.
- **Emmet w JavaScript i TypeScript:** skróty rozwijają się jak JSX (`div.card` → `<div className="card"></div>`). Bloki kodu dla JavaScript działają też w TypeScript, JSX i TSX. W plikach JS/TS pasek podpowiedzi pokazuje tylko bloki.
- **Edytor:** Ctrl+C/X/V/A z klawiatury fizycznej, formatowanie JSON (F6).
- **Motywy i czcionki:** motyw może podać listę czcionek (użyta zostaje pierwsza dostępna); import motywu jako ZIP z czcionkami; „Zarządzaj czcionkami” i własne tryby składni są na dole Wyglądu.
- **Poprawki:** kolorowanie Handlebars, Jinja, Liquid i Twig znów działa na Androidzie; nazwy plików i folderów z `/` lub `..` są odrzucane; bufor tekstu jest szybszy i zużywa mniej pamięci (limit rozmiaru pliku pozostaje 1 MiB).

Aktualizacja z 2.1.0 zachowuje pliki, karty i ustawienia. Minimalna wersja Androida: 12 (API 31); target SDK: 34.
