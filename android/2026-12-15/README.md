# Code IDE 2026.12.15

Baza: wydanie `2026.12.14` (`Code.IDE.apk` z Release, SHA-256 `f910c3173480a235f1cc4c966f9038d191a5422d4b159d80aaad16c0104c94e0`).
Wynik: `Expressive You - 2026.12.15`, versionCode `20261215`, minSdk 31 / targetSdk 34.

Pola lustrzane w blokach kodu i snippetach Emmet; poprawiona pozycja „Pomoc” w menu ekranu snippetów.

## Zmiany widoczne dla użytkownika

- **Pola lustrzane**: powtórzony numer pola (`<${1:div}>${2}</$1>`) – każda kopia dostaje tekst pierwszego wystąpienia
  i zmienia się podczas pisania w nim; Tab odwiedza tylko pierwsze wystąpienie. Działa w blokach kodu i we własnych
  snippetach Emmet; powtórzona zmienna dynamiczna wstawiona z paska (`${1:v}` dwa razy) też jest lustrem.
  Podgląd w edytorze snippetu podświetla lustra.
- **Menu ekranu snippetów**: pozycja „Pomoc” (wcześniej napis `snip_help` zawierał dawną podpowiedź „Pola: ${1:tekst},
  końcowy kursor: ${0}. HTML…”, obciętą w menu). Otwiera pomoc snippetów albo bloków kodu, zależnie od widoku.
- Pomoc (`languages.html`): opis pól lustrzanych w sekcji bloków kodu i zmiennych dynamicznych.

## Kod

- `FieldRanges.kt`: lustra pól (`mirror`, `mirrorEdits`, `replaced`); edycja w lustrze lub na granicy innego zakresu
  kończy tryb pól jak dotąd.
- `EmmetFields.kt`: po edycji bieżącego pola (`afterTextChanged`) kopiuje jego tekst do luster; własne zmiany pomija
  (`syncing`). `start(…, mirrors)` – lustra z bloków kodu i z wyniku Emmet (`fields[].mirrors`).
- `CodeBlocks.render`: powtórzone pole = lustro z tekstem pierwszego wystąpienia; `Rendered`/`Expansion.mirrors`.
- `EmmetBridge.insert`, `EditorAssist.applyBlock`, `EmmetSnippetEditActivity` (podgląd): przekazanie luster.
- `android/emmet/adapter.js`: Emmet numeruje każde wystąpienie pola osobno, więc pola własnych snippetów z powtórzonym
  numerem są przed rozwinięciem oznaczane znacznikiem w tekście domyślnym (`U+E000 sid.n U+E001`, usuwany w
  `output.field`), a po rozwinięciu grupowane w lustra. Lustra tylko gdy snippet rozwinął się raz (`t*2` – bez luster).
- `apply_20261215.py`: napis `snip_help` → „Help”/„Pomoc”, pomoc (pola lustrzane, numer wydania), tryby składni
  z `syntax/modes`, pakiet `patches/assets/emmet/emmet.js`.

## Budowanie

```sh
sh tools/setup_toolchain.sh "$SCRATCH/tc" && . "$SCRATCH/tc/env.sh"
sh android/2026-12-15/build_20261215.sh Code.IDE-2026.12.14.apk android/2026-12-15/patches KEY.pk8 CERT.pem Code-IDE-2026.12.15.apk
sh tools/check_apk.sh Code-IDE-2026.12.15.apk android/2026-12-15
```

Klucz i certyfikat podaje się ścieżką – nie są częścią repozytorium.

## Weryfikacja wykonana

- `tools/check_apk.sh`: podpis v3, certyfikat `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`
  (ten sam co 2026.12.14); `zipalign -P 16`; versionCode `20261215`; `verify_links.py` 599 klas, 0 problemów; D8 na 3 dex;
  brak U+200B; tryby = `syntax/modes`; regresja składni 52/338; Emmet 58 + podpowiedzi 15 (pakiet z APK);
  testy hosta 107 (w tym symulacja pisania w polu z lustrem).
- W APK: `snip_help` = „Help” / „Pomoc”; sekcja pól lustrzanych w `languages.html`.
- APK SHA-256: `347daf1f00fae21e0572f66427af57e5be440dfcc22d0fef6d21af74ef64d144`, `.idsig`: `a246b3dfdd38f08570f09bc5fce8e8b019bafab1db60967ee6334681ab37fd43`.

## Niewykonane

- Test na urządzeniu (`ZGODNOSC.md`, 2026-12-15, punkty 1–4) – potwierdzony przez użytkownika.
