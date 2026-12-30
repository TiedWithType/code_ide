# Code IDE 5 „Hot Metal”

Baza: Release v4.8.0. Zakres: `progress/previous.json`.

Wydanie 5 (`v5.0.0`, commit `10cf97db`): `Code.IDE.apk` 570 893 B (4.8: 562 757 B), SHA-256 `bf8d7dbfef43b0e9c507bc00699cffedd5ab240f3b875b4948cfb6440eb1d2e1`.

- **Czas powiadomień** (`ui/NoticeQueue.kt`) – udana akcja na pliku 1,5 s, zwykły komunikat 1,5 s + 0,04 s na znak (najwyżej 6 s, z przyciskiem co najmniej 4 s), „Cofnij” w snippetach i blokach 10 s, także gdy czekają inne.
- **Ikona aplikacji** (`apply.py launcher_icon`) – wiersze kodu, których wcięcia rysują strzałkę, w kolorze wiodącym systemu (`system_accent1_200`) na tle aplikacji (`#1B1B1B`); działa też jako ikona z motywem.
- **Przyciski nad edytorem** – „Formatuj” i „Problemy” zamiast „Idź do linii” i „Dodaj do ekranu głównego”; te dwie akcje są teraz w „Więcej” (`EditorToolbar.kt`, `EditorMenu.kt`).
- **Własny edytor** (`editor/CodeView.kt`, `CodeText`, `CodeInput`, `LineColors.kt`, `compat/LineIndex.kt`) – układa i rysuje tylko widoczne linie, kolory liczy w tle, pliki do 32 MB; dawne pole na `EditText` usunięte.
- **Pliki zminifikowane** rozwijają się po otwarciu: JSON w aplikacji, reszta Bunem do 4 MB; plik na dysku bez zmian, „Cofnij” przywraca oryginał.
- **Rozszerzenia** – przeglądarka w kategoriach, tylko niezainstalowane i aktualizacje; rozmiar, repozytorium i „Zaktualizuj” w oknie zainstalowanego.
- **Pomoc** (rozszerzenie Help 5) w wyglądzie aplikacji, bez przeskakiwania.
- **Audyt** – poprawki edytora i zapisu, mniejsza `PieceTableEditable`, ciaśniejsze reguły R8.
