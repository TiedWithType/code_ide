# Code IDE 5.3

Baza: Release v5.2.0. Zakres: `progress/current.json`.

- **Styl** – ustawienia `semi`, `quotes`, `commas`, `parens`, `spacing` rozszerzenia Bun → flagi `bun fmt` (`BunTool.STYLE`); pomijane, gdy projekt ma własną konfigurację i włączone „Ustawienia projektu”.
- **Możliwy null** – `nulls` dodaje `strictNullChecks` do sprawdzania plików JS, `indexed` dodaje `noUncheckedIndexedAccess` (JS i TS); także w sprawdzaniu projektu. `BunTool.untyped` odsiewa w JS skutki `let a = null`.
- **Poprawki** – `guard()` w `android/tools/src/bun/engine.ts`; miejsca znajduje po typach, bo silnik ma `checkJs: false`.
