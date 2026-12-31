# Code IDE 5.3

Baza: Release v5.2.0. Zakres: `progress/current.json`.

- **Styl** – ustawienia `semi`, `quotes`, `commas`, `parens`, `spacing` rozszerzenia Bun → flagi `bun fmt` (`BunTool.STYLE`); pomijane, gdy projekt ma własną konfigurację i włączone „Ustawienia projektu”.
- **Możliwy null** – `nulls` dodaje `strictNullChecks` do sprawdzania plików JS, `indexed` dodaje `noUncheckedIndexedAccess` (JS i TS); także w sprawdzaniu projektu. `BunTool.untyped` odsiewa w JS skutki `let a = null`.
- **Poprawki** – `guard()` w `android/tools/src/bun/engine.ts`; miejsca znajduje po typach, bo silnik ma `checkJs: false`.
- **Poprawki reguł** – `fix` i `suggestions` z `bun lint -f json` trafiają do `Problem.fixes` i przesuwają się z tekstem; „Napraw automatycznie” to `BunTool.FIX` (`lint --fix-dry-run`), tylko poprawki niezmieniające działania. W skrypcie bez `import`/`export` ESLint nie zamienia globalnego `var`.
- **oxlint** – przy `.oxlintrc.json` Bun oddaje `{diagnostics}` z miejscami w bajtach UTF-8 (`BunTool.oxlint`); poprawek w tym wyniku nie ma.
- **Pomoc** – nowości od 5 osobno dla każdej wersji, starsze razem jako 4.0 – 4.8.
