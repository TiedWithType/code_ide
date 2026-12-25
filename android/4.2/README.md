# Code IDE 4.2

Baza: Release v4.1.1. Zakres: `progress/current.json`.

- **UPD-START** – sprawdzanie aktualizacji przy każdym uruchomieniu (`savedInstanceState == null`); `UpdateInfo.read` bierze najpierw `update.json` wydania, API tylko w zapasie.
- **AC-WORDS**, **AC-KEYWORDS** – `editor/Words.kt` (bez Androida): słowa bieżącego pliku od najbliższych kursora, słowa kluczowe z `KeywordMap` reguł w miejscu kursora (`Document.rulesAt`: jedna linia przez silnik kolorowania), potem słowa innych kart. Szukanie w osobnym wątku; słowa innych kart w pamięci do zmiany ich treści.
- **AC-LIST**, **AC-KEYS**, **AC-SET** – `EditorAssist`: rząd słów pod listą bloków i Emmet albo sam; Tab, strzałki, Esc, spacja (ustawienie). Ctrl+Spacja zostaje przy „Rozwiń”, podpowiedzi otwiera Ctrl+Shift+Spacja.
- **KEY-CHORD** – `EditorKeys.onKey`: przy puszczeniu klawisza liczą się modyfikatory z chwili jego naciśnięcia.
- **TOOL-FORMAT**, **TOOL-TRUST** – rodzaj `tools` w manifeście (`extension/ExtensionTool.kt`), skrypty do 8 MB; zgoda na skrypty według skrótów plików, narzędzia podpisane oficjalnym certyfikatem włączone od razu, z ZIP-a i obcych repozytoriów po zgodzie.
- **TOOL-HOST** – `tools/ToolHost.kt` i `assets/tools/host.html`: osobny WebView, Web Worker na narzędzie, bez sieci, plików i mostu JS; limity: wczytanie 15 s, formatowanie 15 s (8 s przy zapisie), sprawdzanie 10 s, 512 Ki znaków; po 3 min bez pracy znika.
- **FMT-CMD** – `editor/FormatAction.kt`: plik albo zaznaczenie, jedno cofnięcie, kursor na miejscu, formatowanie przy zapisie, `.prettierrc`. **LINT-UI** – `editor/EditorProblems.kt`: podkreślenia, znaczniki, pasek i lista.
- **EXT-PRETTIER**, **EXT-ESLINT** – `extensions/tools/`, budowane z `android/tools/`. **TOOL-SET** – Ustawienia → Narzędzia.

Czasy (Pixel 7 w chmurze, Android 14): plik 68 KB – sprawdzanie 79–456 ms, formatowanie 285 ms; 285 KB – 191–638 ms i 911 ms. Android 17 i pamięć niezmierzone.

## Wydanie

Jeszcze nie wydane. APK testowy: commit `4afbc245`, SHA-256 `1614eb68718f5845bf700c8ee61c224f20a082ea90702e0fde976b9448ba55fd`; `check_apk.sh`: wszystko OK.
Sprawdzenie na urządzeniu w chmurze (Pixel 7, Android 14): `DEVICE_TESTS.psv`; punkty `TEL:` potwierdzone na telefonie.
Audyt przed wydaniem (2026-12-25; skrypty narzędzi, zgody, instalacja, aktualizacje, CI): bez błędów do poprawy; `bun audit` bez podatności; build `android/tools` = `extensions/tools` (od ESLint 1.2 taki sam w każdym folderze).
