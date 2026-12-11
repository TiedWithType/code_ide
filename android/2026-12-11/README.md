# Code IDE 2026.12.11

Baza: wydanie `2026.12.10` (`Code.IDE.apk`, SHA-256 `6a8794e6bf15a3bc6462ae81cb2648071b714fdeeafe8545940b98c04801b091`).
Wynik: `Expressive You - 2026.12.11`, versionCode `20261211`, minSdk 31 / targetSdk 34.

Pierwsze wydanie z nowym kodem w Kotlinie (reguła 1) i z podpisem przez `apksigner` (v2 + v3 + v4).

## Zawartość

| Plik | Co robi |
| --- | --- |
| `patches/remove_external_cloud.py` | Usuwa polecenia zewnętrzne: pozycję menu, skrót klawiszowy, kategorię ustawień (`ExternalListPreferences`, `ExternalPreferences`, `Preferences$2`), wykonywanie (`runExternalCommand`, `completeCommand`, `RunLocalTask`), układ, ikony, 30 napisów i wpisy w manifeście. Usuwa wartości `DROPBOX`, `BOX`, `GIT`, `DRIVE`, `ROOT` z `FileSystem$TYPE` i `ListIconItem$TYPE`; teksty `remote_*` są neutralne („Wczytywanie”). |
| `patches/kotlin/.../ShareActions.kt` | „Udostępnij” w Kotlinie: zapisany lokalny HTML → wybór „Udostępnij plik” / „Podgląd w przeglądarce”, inny zapisany plik → od razu udostępnianie. Zastępuje `runShareCommand` i klasy `DroidEditActivity$37/$39`. |
| `patches/stubs/` | Szkielety klas (Java) do kompilacji Kotlina; pola `R` nie są `final`, więc identyfikatory zasobów są czytane z aplikacji w czasie działania. |
| `patches/build_kotlin.sh` | `kotlinc` → R8 (bez zaciemniania, biblioteka Kotlina wycięta do zera) → `classes3.dex`. |
| `patches/update_help_20261211.py` | Pomoc bez strony i wzmianek o poleceniach zewnętrznych; numer buildu. |
| `build_20261211.sh` | Dekompilacja → łatki → wersja → `apktool b` → dołożenie `classes3.dex` → `zipalign -P 16` → `apksigner` v2+v3+v4 → weryfikacja. |

## Narzędzia

Android Build-Tools 35.0.1 (`zipalign`, `apksigner`), `android.jar` API 34, R8 9.6.1 (Google Maven), Kotlin 2.1.21
(R8 9.6 obsługuje metadane Kotlina ≤ 2.1), apktool 2.12.1.

```sh
export BT=.../build-tools/35.0.1 ANDROID_JAR=.../platforms/android-34/android.jar \
       R8_JAR=.../r8-9.6.1.jar KOTLINC=.../kotlinc/bin/kotlinc KOTLIN_STDLIB=.../kotlinc/lib/kotlin-stdlib.jar
android/2026-12-11/build_20261211.sh Code.IDE-2026.12.10.apk android/2026-12-11/patches key.pk8 cert.pem Code-IDE-2026.12.11.apk
```

## Weryfikacja wykonana

- `apksigner verify --min-sdk-version 24 --v4-signature-file …idsig`: v2, v3 i v4 poprawne; certyfikat SHA-256 `1cb5322e…ef57`.
- `zipalign -c -P 16 4`: OK.
- Ponowna dekompilacja: brak `runExternalCommand`, `RunLocalTask`, `External*Preferences`, `action_run_external`, `DROPBOX`.
- D8 9.6.1 przetworzył wszystkie trzy pliki dex bez błędów (kontrola poprawności kodu; nie zastępuje weryfikatora ART).

## Niewykonane

- Test na urządzeniu (lista w `ZGODNOSC.md`, sekcja 2026-12-11).

## Sprostowanie

Wcześniejsza wersja tego opisu podawała, że ekran poleceń zewnętrznych otwierał tylko dialog „premium”. To nieprawda — `app_name` = `DroidEdit`, więc ekran działał. Szczegóły: `android/2026-12-12/README.md`.
