# Code IDE 5.3

Baza: Release v5.2.0. Zakres: `progress/previous.json`.

Wydanie 5.3 (`v5.3.0`, commit `e734c145`): `Code.IDE.apk` 554 446 B (5.2: 570 830 B), SHA-256 `dc0f70c205c6e3e776392fbb0ea6877dd958491397c2b4ee06328ccdbbc5d046`.

- **Styl** – ustawienia `semi`, `quotes`, `commas`, `parens`, `spacing` rozszerzenia Bun → flagi `bun fmt` (`STYLE` w `check.ts`); pomijane, gdy projekt ma własną konfigurację i włączone „Ustawienia projektu”.
- **Możliwy null** – `nulls` dodaje `strictNullChecks` do sprawdzania plików JS, `indexed` dodaje `noUncheckedIndexedAccess` (JS i TS); także w sprawdzaniu projektu. `untyped` w `check.ts` odsiewa w JS skutki `let a = null`.
- **Poprawki** – `guard()` w `android/tools/src/bun/engine.ts`; miejsca znajduje po typach, bo silnik ma `checkJs: false`.
- **Poprawki reguł** – `fix` i `suggestions` z `bun lint -f json` trafiają do `Problem.fixes` i przesuwają się z tekstem; „Napraw automatycznie” to `BunTool.FIX` (`lint --fix-dry-run`), tylko poprawki niezmieniające działania. W skrypcie bez `import`/`export` ESLint nie zamienia globalnego `var`.
- **oxlint** – przy `.oxlintrc.json` Bun oddaje `{diagnostics}` z miejscami w bajtach UTF-8 (`oxlint` w `check.ts`); poprawek w tym wyniku nie ma.
- **Pomoc** – nowości od 5 osobno dla każdej wersji, starsze razem jako 4.0 – 4.8.
- **Kod Buna w rozszerzeniu** – sprawdzanie, formatowanie, `tsconfig.json`, problemy projektu, próba programu i polskie opisy to `android/tools/src/bun/check.ts` → `check.js`, osobny proces Buna na zlecenie. W aplikacji zostały uruchamianie, limit czasu i przerwanie (`BunTool.kt`). Rozszerzenie starsze niż 5.3 nie ma `check.js`: aplikacja prosi o aktualizację.
- **`LICENSES`** – bez licencji Emmeta (jest w jego rozszerzeniu), akapity w jednym wierszu; osobny plik bin nic nie daje, bo APK już kompresuje ten plik.
