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
- **M0** (część): `tools/size_report.sh`; `tools/engine_dump.sh` – silnik składni aplikacji z APK na JVM (dex2jar),
  test różnicowy tokenów (`check_apk` z poprzednim APK); testy hosta kompilują też kod z androidx.webkit.

## Weryfikacja (build testowy)
- `check_apk`: wszystko OK – certyfikat wydań, verify_links 636 klas / 0, D8, tryby = zminifikowane `syntax/modes`,
  regresja jEdit na trybach z APK (237 / 367), **silnik aplikacji 1.0.0 vs 2.0.0: tokeny identyczne** (33 pliki),
  Emmet 73 + podpowiedzi 15, host 218.
- APK SHA-256: `ec7aa2efd29c54d897bd96bccbacb09ba1be4fb8c8c47705263e8b05901b29e3`, `.idsig`: `1a97a04cd62c4a49baedc0862c1d74c1f780c68259fda63f16794b6974a499b0`.
- **Test na urządzeniu: niewykonany** – punkty 14–18 w `DEVICE_TESTS.psv`.
