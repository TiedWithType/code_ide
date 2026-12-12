# Plan prac — Code IDE

Stan: ostatnie wydanie datowane `2026.12.15` (versionCode `20261215`). Następne wydanie = **1.0.0 „Inkwell”**.
Historia wydań do 2026.12.15: `historia/`; postępy bieżącego wydania: `POSTEPY.md`; testy telefonu: `ZGODNOSC.md`.

## Wersjonowanie (SemVer) — obowiązuje od następnego wydania

### Format
- Wersja `MAJOR.MINOR.PATCH`; tag i tytuł Release: `v1.0.0` / `Code IDE 1.0.0 „Inkwell”`.
- Nazwa kodowa = seria MAJOR: **1.x „Inkwell”** (poprzednia seria datowana: „Expressive You”). Nowa nazwa tylko
  przy nowym MAJOR. `versionName` = sam numer (`1.0.0`), nazwa kodowa tylko w tytule i opisie Release.
- `versionCode` = `100000000 + MAJOR·1000000 + MINOR·1000 + PATCH` (1.0.0 → `101000000`, 1.2.3 → `101002003`).
  Zawsze większy od `20261215`, więc instaluje się jako aktualizacja. Limity: MINOR i PATCH ≤ 999.
- Katalog wydania: `android/<wersja>/` (np. `android/1.0.0/`), skrypty `build.sh`, `patches/apply.py` – bez daty w nazwie.

### Który numer podbić
| Zmiana | Numer |
|---|---|
| Poprawka błędu, poprawka trybu składni, tekstu, tłumaczenia, pomocy przy okazji poprawki | PATCH |
| Nowa funkcja widoczna dla użytkownika (akcja, skrót, ustawienie, nowy tryb składni, zmiana zachowania) | MINOR |
| Zmiana niekompatybilna: inny klucz podpisu (wymaga reinstalacji), podniesienie minSdk, format danych użytkownika (snippety, motywy, ustawienia) bez migracji, usunięcie funkcji | MAJOR |
| Tylko repozytorium: dokumentacja, testy, skrypty, refaktor bez zmiany działania | **bez wersji** |

Przy kilku zmianach liczy się najwyższa (funkcja + poprawki = MINOR). Po MINOR zeruje się PATCH, po MAJOR – MINOR i PATCH.

### Kiedy NIE podbijać
- Wersja zmienia się **raz na wydanie** – przy rozpoczęciu prac nad nim, nie przy każdym buildzie.
- Buildy testowe na telefon mają docelową wersję wydania (ten sam `versionCode`; instalują się na siebie).
  Rozróżnia je tylko SHA-256 w `POSTEPY.md`.
- Poprawki znalezione podczas testów jeszcze niewydanej wersji wchodzą do niej – bez nowego numeru.
- Nie wydajemy osobnej wersji dla samej pomocy, dokumentacji ani pojedynczej kosmetycznej poprawki – czekają na
  następne wydanie. PATCH osobno tylko dla błędu, który przeszkadza w pracy (awaria, utrata danych, zła funkcja).
- Wydanie = wszystkie punkty `ZGODNOSC.md` potwierdzone na telefonie + zgoda użytkownika.

### Minimalny zakres i odstęp
| Wydanie | Minimalny zakres | Minimalny odstęp od poprzedniego wydania |
|---|---|---|
| MINOR (i MAJOR) | 3 nowe funkcje widoczne dla użytkownika **albo** 2 funkcje + 5 poprawek | 14 dni |
| PATCH | 3 poprawki błędów | 7 dni |
| PATCH pilny | 1 poprawka: awaria, utrata danych, brak instalacji/aktualizacji, błąd zapisu pliku | bez odstępu |

- Do zakresu nie liczą się: dokumentacja, pomoc, testy, skrypty, refaktor bez zmiany działania.
- Gdy zakres lub odstęp nie są spełnione, zmiany czekają w gałęzi roboczej (buildy testowe na telefon wolno robić
  w dowolnym momencie – mają numer planowanego wydania).
- Pierwsze wydanie 1.0.0 nie ma odstępu (start serii); jego zakres: co najmniej jak MINOR.

### Wdrożenie (przy rozpoczęciu wydania 1.0.0)
- [x] `android/1.0.0/` z `build.sh` i `patches/apply.py` (podmiana `versionName`/`versionCode` wg wzoru wyżej).
- [x] `tools/check_apk.sh`, `tools/verify_release.sh`: wersja SemVer i tag `v…`; kontrola `versionCode` z wzoru.
- [x] `CLAUDE.md`, `README.md`: nowe nazwy katalogów i tagów. Próbny build 1.0.0: `check_apk` – wszystko OK.

## Otwarte

1. [x] Wykrywanie `<script>`/komentarza Emmet zaczętego przed oknem 64 Ki (1.0.0, do sprawdzenia na telefonie).
2. [ ] Zadania plików (`ListFilesTask`, `DownloadFileTask`/`UploadFileTask`) – uproszczenie wokół SAF, tylko gdy daje korzyść.
3. [x] ~~Migracja JSch~~ — nieaktualne: JSch usunięty razem z SFTP w 2026.12.10 (brak w APK).
4. [x] Zrzuty ekranów – `Screenshots/1.0.0/` (14), w `README.md`.

## Decyzje

- targetSdk zostaje 34 (2026-12-15): dystrybucja przez GitHub, brak wymogu Play; 35 wymaga edge-to-edge (albo
  wyłączenia go atrybutem motywu) i przeglądu intencji, 36 dodatkowo predictive back (3 klasy z `onBackPressed`).
- Zadania plików (`DownloadFileTask`/`UploadFileTask`/`InitializationTask`, `AsyncTask`, smali) zostają; uproszczenie
  tylko przy konkretnym problemie (wydajność SAF, błędy zapisu) albo przy podnoszeniu targetSdk.

## Zasady (przypomnienie z `reguły.md`)

- Commit, push, tag i Release tylko za wyraźną zgodą i w podanym zakresie.
- Klucze podpisu nigdy w repozytorium; APK tylko jako artefakt Release.
- Niewykonane testy urządzenia zapisywać jawnie.
