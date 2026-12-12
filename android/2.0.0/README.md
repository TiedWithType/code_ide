# Code IDE 2.0.0 (w toku; baza: Release 1.0.0)

Migracja `com.aor.droidedit` → `com.code.ide` (Kotlin), mniejszy APK, porządek w `res`, spójne przejścia.
Plan: `MIGRATION.md`; zadania M0–M8, W1 w `BACKLOG.psv`. Wydanie dopiero po wszystkich etapach.

## Budowanie
```sh
sh android/2.0.0/build.sh BAZA_1.0.0.apk KEY.pk8 CERT.pem OUT.apk
sh tools/check_apk.sh OUT.apk android/2.0.0 BAZA_1.0.0.apk   # z testem różnicowym silnika składni
sh tools/size_report.sh OUT.apk BAZA_1.0.0.apk
```
Łatki przyrostowe względem 1.0.0 (`patches/apply.py`); kod Kotlin w całości → `classes3.dex`.
`build.sh` przepisuje archiwum przed zipalign (bez deskryptorów danych apktool – bez ostrzeżeń „header mismatch”).

## Zrobione
- **M1 rozmiar** (APK 1588 → 1268 KB, −320 KB): dex kompresowany (`doNotCompress` bez `dex`, deflate 9);
  tryby składni bez komentarzy i wcięć (każdy plik sprawdzany parserem XML: ten sam model); usunięte resztki
  Play Services (43 attr, 20 id, integer, string) i starego koła kolorów (10 dimen); `util.Base64` (3 klasy,
  6,9 tys. wierszy smali) → `compat/B64.kt` (zgodny format, test hosta); bez `requestLegacyExternalStorage`.
- **W1**: wybór koloru przez `WebViewAssetLoader` (`compat/AssetPages.kt`, wspólne z Pomocą), bez `file:///`,
  bez dostępu do plików i sieci.
- **M2a** (Kotlin): `util` (6 klas), `fs` (31 klas: systemy plików, zadania, adapter, słuchacze) i lekkie klasy
  `document` (Change, Encoding, UndoBudget, SyntaxHighlightSpan) – 43 klasy smali mniej. Zadania fs: `FsTask`
  (jeden wątek w tle jak dawny AsyncTask, wynik na wątku głównym, anulowanie) zamiast przestarzałego AsyncTask.
  Klasy zapisywane w stanie (karty, Ostatnie, ostatni folder) mają te same nazwy, pola i serialVersionUID –
  `tools/serial_compat.sh` sprawdza to na APK 1.0.0 vs nowym (w obie strony). Poprawki: BOM UTF-32 BE/LE,
  komunikat o nieczytelnym folderze EN/PL. `Document` – M2b.
- **M0** (część): `tools/size_report.sh`; `tools/engine_dump.sh` – silnik składni aplikacji z APK na JVM (dex2jar),
  test różnicowy tokenów (`check_apk` z poprzednim APK); testy hosta kompilują też kod z androidx.webkit;
  `tools/serial_compat.sh` (zgodność serializacji, w `check_apk` z poprzednim APK).

## Weryfikacja (build testowy)
- `check_apk`: wszystko OK – certyfikat wydań, verify_links 655 klas / 0, D8, tryby = zminifikowane `syntax/modes`,
  regresja jEdit na trybach z APK (237 / 367), **silnik aplikacji 1.0.0 vs 2.0.0: tokeny identyczne** (33 pliki),
  **serializacja zgodna z 1.0.0** (55 sprawdzeń), Emmet 73 + podpowiedzi 15, host 257. APK 1272 KB.
- APK SHA-256: `46c07109d71783f47c6ea2b000040b69ce34278b8b1a0d593ce519469cd0a20f`, `.idsig`: `fcc8d8e3a6a271c4a7203fd57422de7caf5f3847ae113f9fe4e8fd5437cf089d`.
- Punkty 14–18 potwierdzone (build `ec7aa2ef…29e3`); 19–22 (M2a) potwierdzone na telefonie (build `46c07109…a20f`).
