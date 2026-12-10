# Code IDE 2026.12.10

Baza: wydanie `Expressive You - 2026.12.09` (APK użyty do budowy: SHA-256
`1f2ec7982d1cb4b8b3b1ab40da4798522471267b167122fe05f9bda4bbaba0be`, 1 728 820 B).
Wynik: `Expressive You - 2026.12.10`, versionCode `20261210`, minSdk 31 / targetSdk 34.

Zmiany są nakładane skryptami na dekompilację apktool (bez pełnej dekompilacji w repo, reguły 9–10).
Każdy skrypt jest idempotentny i sprawdza oczekiwaną postać kodu (asercje) zamiast łatać „na ślepo”.

## Zawartość

| Plik | Co robi |
| --- | --- |
| `patches/apply_token_themes.py` + `theme_methods.smali` | Kolory 1:1 dla 18 tokenów jEdit (+ NULL). `Theme.styles` ma 19 slotów (slot = id tokenu). Klucze `theme.N.<token>`; brak klucza → kolor dawnej grupy. Edytor motywu i lista motywów w nowym systemie, zapis/usuwanie kluczy tokenów motywów własnych. |
| `patches/themes.properties` | 18 motywów z kolorami tokenów; `digit` dobrany tak, by odróżniał się od pozostałych tokenów (Tokyo Night: `#0a84ff`). |
| `patches/apply_color_picker.py` + `smali/` + `assets/colorpicker/` | Nowe okno wyboru koloru (WebView, tylko sRGB: płaszczyzna S×V, suwaki H/R/G/B, pole koloru CSS, kontrast WCAG na tle motywu). Usuwa holocolorpicker. |
| `patches/remove_ftp_sl4a.py` | Usuwa pozostałości FTP/FTPS/SFTP (metody `isFtp/isSftp`, gałęzie menu i skrótów, wartości wyliczeń `FileSystem$TYPE`/`ListIconItem$TYPE`, układ hasła, napisy) i integrację SL4A (pakiet `sl4a`, `runInSL4A`, pozycje menu, skróty, ikona, napisy). Skrót „Uruchom polecenie zewnętrzne” działa teraz dla plików lokalnych (wcześniej tylko dla SFTP). |
| `patches/apply_emmet.py` | Usuwa martwy, stary silnik Emmet w Javie (`com/aor/emmet`). Rozwijanie i podpowiedzi wysyłają do WebView okno tekstu (≤ 64 Ki znaków przed kursorem od początku linii, do końca linii) zamiast całego dokumentu; stan sprawdzany na oknie. Podpowiedzi tylko dla języków obsługiwanych przez Emmet. |
| `patches/update_help.py` | Pomoc: strona „External commands” zamiast „Remote files”, kolory tokenów i okno koloru, uwaga o oknie tekstu Emmet, licencje (jEditSyntax, Emmet MIT). |
| `patches/apksign_v2.py` | Minimalny podpis APK Signature Scheme v2 (RSA/SHA-256). Używany, bo w środowisku budowania nie było `apksigner`; wynik weryfikowany niezależnie (`apksigtool verify`). |
| `build_20261210.sh` | Pełna ścieżka: dekompilacja → łatki → wersja → `apktool b` → `zipalign` → podpis. |
| `test/window.test.cjs` | Okno tekstu daje te same wyniki Emmet co cały dokument (także plik bez końców linii). |
| `test/colorpicker.test.cjs` | Okno koloru w Chromium: zwrot koloru bez zmian, przeciąganie bez czyszczenia płótna, kolor CSS, anulowanie. |

## Budowanie

Wymagane: Java, apktool 2.12.1, Python 3 z `cryptography`, `repro-apk` (zipalign), Node.js (testy).
Klucz i certyfikat nie są w repozytorium.

```sh
android/2026-12-10/build_20261210.sh 'Code IDE 2026.12.09.apk' android/2026-12-10/patches key.pk8 cert.pem Code-IDE-2026.12.10.apk
node android/emmet/test.cjs path/to/assets/emmet/emmet.js        # 43 przypadki
node android/improvements/suggestions.test.cjs path/to/emmet.js  # 15 przypadków
node android/2026-12-10/test/window.test.cjs path/to/emmet.js
node android/2026-12-10/test/colorpicker.test.cjs                 # wymaga Playwright
```

## Weryfikacja wykonana

- Podpis v2 zweryfikowany (`apksigtool verify`), certyfikat SHA-256 `1cb5322e…ef57`; uszkodzona kopia odrzucana.
- Ponowna dekompilacja: brak odwołań do `sl4a`, `isFtp/isSftp`, `TYPE;->FTP/SFTP`, `com/aor/emmet`, `larswerkman`.
- Emmet: 43 + 15 przypadków regresji, test okna; okno koloru: test w Chromium.
- Wersja: `apktool.yml` 20261210 / `Expressive You - 2026.12.10`, pomoc „build 20261210”.

## Niewykonane

- Test na urządzeniu z Androidem (patrz `ZGODNOSC.md`). Kod smali pisany ręcznie przeszedł asemblację apktool
  i ponowną dekompilację, ale nie weryfikator ART.
- Blok podpisu v3 (nie jest wymagany przy minSdk 31 bez rotacji klucza).
