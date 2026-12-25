# Code IDE 4.2

Baza: Release v4.1.1. Zakres: `progress/current.json`.

- **UPD-START** – sprawdzanie aktualizacji przy każdym uruchomieniu (`savedInstanceState == null`); `UpdateInfo.read` bierze najpierw `update.json` wydania, API tylko w zapasie.
- **AC-WORDS**, **AC-KEYWORDS** – `editor/Words.kt` (bez Androida): słowa bieżącego pliku od najbliższych kursora, słowa kluczowe z `KeywordMap` reguł w miejscu kursora (`Document.rulesAt`: jedna linia przez silnik kolorowania), potem słowa innych kart. Szukanie w osobnym wątku; słowa innych kart w pamięci do zmiany ich treści.
- **AC-LIST**, **AC-KEYS**, **AC-SET** – `EditorAssist`: rząd słów pod listą bloków i Emmet albo sam; Tab, strzałki, Esc, spacja (ustawienie). Ctrl+Spacja zostaje przy „Rozwiń”, podpowiedzi otwiera Ctrl+Shift+Spacja.
- **KEY-CHORD** – `EditorKeys.onKey`: przy puszczeniu klawisza liczą się modyfikatory z chwili jego naciśnięcia.

## Wydanie

Jeszcze nie wydane. APK testowy: commit `4afcb8ac`, SHA-256 `58047774fd36c8ec95a5c99d756a913a48beadb8c3cc11e7d32b5b9f47ceb34e`; `check_apk.sh`: wszystko OK.
Sprawdzenie na urządzeniu w chmurze (Pixel 7, Android 14): `DEVICE_TESTS.psv`; punkty `TEL:` czekają na telefon.
