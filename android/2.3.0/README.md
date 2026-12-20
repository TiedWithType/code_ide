# Code IDE 2.3.0 „Quill” (baza: Release 2.2.0) – w toku

MINOR serii 2.x. Zmiany po tagu `v2.2.0` leżą tu (stan wydania 2.2.0: tag `v2.2.0`, katalog `android/2.2.0`).

## Budowanie
```sh
sh android/2.3.0/build.sh BAZA_2.2.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.2.0
sh tools/check_apk.sh OUT.apk android/2.3.0 BAZA_2.2.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.2.0.apk
```
`apply.py` z 2.2.0 działa także na bazie 2.2.0 (kroki jednorazowe – BUF1, CLEAN1, napisy – są pomijane, gdy baza ich nie potrzebuje).

## Zmiany
- Szkielet 2.3.0: kopia 2.2.0, `VERSION`/`PREV`, numer w pomocy; build na bazie v2.2.0 – `check_apk` wszystko OK.
- **AUD-A** `storage/SafFileSystem.upload`: nadpisanie przez dokument tymczasowy w folderze i zamianę nazw (oryginał → `.bak`, tymczasowy → nazwa, `.bak` usunięty); błąd zapisu nie obcina oryginału; dostawca bez zmiany nazw – zapis „wt” jak wcześniej.
- **AUD-D**: `SafFileSystem.getFiles` pomija wpisy bez id, `FileKinds` – pamięć podręczna ograniczona do 2048, `Recent.addToRecentFiles` synchronizowane.
- **AUD-B**: `StorageAccess.shareUri` – kopia w osobnym podkatalogu `cache/share/<id>/` (wcześniejsze udostępnienie zostaje, podkatalogi > 1 h usuwane); `FileActions.saveState` → `PieceTable.pruneSpills` (pliki wymiany zamkniętych kart > 1 h).
- **AUD-C** `CodeActivity`: `super.onSaveInstanceState`/`onRestoreInstanceState` (stan widoków; pole edytora `isSaveEnabled = false`, bo EditText zawsze zamraża tekst), karty z Bundle przez `filterIsInstance<Document>()`, `StorageAccess.REQ_ALL_FILES`.
- **CLEAN2**: aktualizacje bez pojęcia kanału (`Updater`, `UpdateInfo`, Ustawienia → Aktualizacje pokazuje samą wersję; napis „Brak opublikowanego wydania”).
- **SYN5**: `assets/syntax/tools/audit.py` (domyślny katalog, komentarze przez IMPORT/DELEGATE i regexy – audyt trybów czysty), `sas.xml`/`stata.xml` zgodne z HASH_CHAR(S) (tokeny bez zmian), `PathGuard.contains` z `normalize()`, bez `!!` w `SnippetData`/`CodeBlocks`, `check_apk.sh` bez DTD.
