# Code IDE 4.1.1

Baza: Release v4.1.0. Zakres: `progress/current.json`.

- **UPD-FILE** – wydanie ma obok APK plik `update.json` (`apply.py --update-json`, dołącza go CI): pola `tag_name`, `body`, `assets` jak w API GitHub. Gdy API odmówi (60 zapytań na godzinę na adres IP) albo nie odpowie, `UpdateInfo.read` bierze ten plik zwykłym pobieraniem. Kontrole przed instalacją bez zmian. Wydania do 4.1 pliku nie mają.
- **UPD-NOTES** – opis zainstalowanej wersji pobierany raz, potem z ustawień aplikacji (`updateNotes`: tag i opis); brak opisu nie jest zapamiętywany.
