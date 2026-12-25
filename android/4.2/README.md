# Code IDE 4.2

Baza: Release v4.1.1. Zakres: `progress/current.json`.

- **UPD-START** – sprawdzanie aktualizacji przy każdym uruchomieniu (`savedInstanceState == null`); `UpdateInfo.read` bierze najpierw `update.json` wydania, API tylko w zapasie.
- **AC-WORDS**, **AC-KEYWORDS** – `editor/Words.kt` (bez Androida): słowa bieżącego pliku od najbliższych kursora, słowa kluczowe z `KeywordMap` reguł w miejscu kursora (`Document.rulesAt`: jedna linia przez silnik kolorowania), potem słowa innych kart. Szukanie w osobnym wątku; słowa innych kart w pamięci do zmiany ich treści.
- **AC-LIST**, **AC-KEYS**, **AC-SET** – `EditorAssist`: rząd słów pod listą bloków i Emmet albo sam; Tab, strzałki, Esc, spacja (ustawienie). Ctrl+Spacja zostaje przy „Rozwiń”, podpowiedzi otwiera Ctrl+Shift+Spacja.

## Wydanie

Jeszcze nie wydane.
