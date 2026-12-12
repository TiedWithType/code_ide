# Code IDE 2026.12.15

Baza: wydanie `2026.12.14` (`Code.IDE.apk` z Release, SHA-256 `f910c3173480a235f1cc4c966f9038d191a5422d4b159d80aaad16c0104c94e0`).
Wynik: `Expressive You - 2026.12.15`, versionCode `20261215`, minSdk 31 / targetSdk 34.

Zakomentuj/odkomentuj (Ctrl+/), zmiana nazwy pary tagów, owijanie skrótem Emmet (Ctrl+Shift+A), poprawki trybów składni; pola lustrzane w blokach kodu i snippetach Emmet; poprawiona pozycja „Pomoc” w menu ekranu snippetów; długie linie bez kolorowania.

## Zmiany widoczne dla użytkownika

- **Zakomentuj/odkomentuj** (`LineComments`; menu Edycja, Ctrl+/ – skrót `shortcut_comment` w ustawieniach skrótów):
  znaki z trybu składni (`lineComment`, `commentStart`/`commentEnd`; właściwości głównego zestawu reguł nadpisują
  właściwości trybu), w HTML/PHP wnętrze `<script>`/`<style>`/`<?php` – komentarz JS/CSS/PHP. Linie z wspólnym
  wcięciem, puste linie bez zmian; komentarz blokowy obejmuje całe zaznaczone linie.
- **Zmiana nazwy pary tagów** (`TagPairs`, `TagRename`): edycja nazwy tagu w zakończonym tagu (`>`) zmienia nazwę
  tagu do pary (zagnieżdżenie, komentarze; `/>` i puste elementy HTML bez pary). Sesja na `FieldRanges`; pomijana
  przy cofaniu/ponawianiu (`compatAutomaticEdit`) i przy aktywnych polach Emmet; wyłącza się razem z „parami”.
- **Owiń skrótem Emmet** (`EmmetBridge.wrap`, `adapter.js` – `wrap`; menu Edycja, Ctrl+Shift+A – `shortcut_wrap`):
  okno ze skrótem (pamięta ostatni); kilka linii = całe linie, wspólne wcięcie usuwane, `ul>li*` – element na linię.
- **Tryby składni** (`syntax/modes`): regexy z nową linią/tabulatorami w treści nigdy nie pasowały – etykiety
  assembly-agc (też zakres `+-/` łapiący przecinek), liczby i etykiety vhdl, `include` i `$-w` w ruby, ostatnia
  kolumna csv; roff `.5i`; slax `/* */` na początku linii = COMMENT2; progress bez fałszywego `lineComment`.
- **Pola lustrzane**: powtórzony numer pola (`<${1:div}>${2}</$1>`) – każda kopia dostaje tekst pierwszego wystąpienia
  i zmienia się podczas pisania w nim; Tab odwiedza tylko pierwsze wystąpienie. Działa w blokach kodu i we własnych
  snippetach Emmet; powtórzona zmienna dynamiczna wstawiona z paska (`${1:v}` dwa razy) też jest lustrem.
  Podgląd w edytorze snippetu podświetla lustra.
- **Snippet HTML jako zwykły HTML** (`adapter.js: rawMarkup`): treść zaczynająca się od `<` jest wstawiana jako tekst
  z polami (`$1` → `${1}`, lustra), wcześniej Emmet brał ją za nazwę znacznika (`<tg></tg>`); `\$` = dosłowny `$`.
- **Menu ekranu snippetów**: pozycja „Pomoc” (wcześniej napis `snip_help` zawierał dawną podpowiedź „Pola: ${1:tekst},
  końcowy kursor: ${0}. HTML…”, obciętą w menu). Otwiera pomoc snippetów albo bloków kodu, zależnie od widoku.
- **Długie linie**: linia > 10 000 znaków nie jest kolorowana. Zminifikowany JSON (3,7 MB w jednej linii) zawieszał
  aplikację: każdy token to span, a dodanie spanu przelicza układ całego akapitu (setki tysięcy przeliczeń linii
  z milionami znaków). Bufor PieceTable i odczyt pliku nie były przyczyną.
- **Limit pliku 1 MB** (było 32 MB, `LargeFileGuard.HARD_CAP`): większe pliki odrzucane z komunikatem `large_file_too_big`.
  Na urządzeniu ruch kursora w linii 0,25–2 MB zawieszał edytor, JSON 3,7 MB wysypywał aplikację.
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
- `LongLines.kt` + łatka `Document.syntaxHighlight`: `TokenMarker.markTokens` → `LongLines.markTokens` (pomija linię,
  kontekst składni bez zmian); stuby `TokenMarker`, `TokenHandler`, `Segment`.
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
  (ten sam co 2026.12.14); `zipalign -P 16`; versionCode `20261215`; `verify_links.py` 600 klas, 0 problemów; D8 na 3 dex;
  brak U+200B; tryby = `syntax/modes`; regresja składni 58/349; Emmet 67 + podpowiedzi 15 (pakiet z APK);
  testy hosta 154 (w tym symulacja pisania w polu z lustrem).
- W APK: `snip_help` = „Help” / „Pomoc”; sekcja pól lustrzanych w `languages.html`.
- APK SHA-256: `28d668a8903279272db42cfd40720552368d6d2b42b76c71eb10ef62d4fd903c`, `.idsig`: `ae0aa1af31dbde18ae5cb88086600ea5413a83fa22f792f845bc11ded87bf4d0`.

## Niewykonane

- Test na urządzeniu: punkty 1–4 potwierdzone przez użytkownika; punkt 5 (długa linia) – niewykonany.
