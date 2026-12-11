# Code IDE 2026.12.12

Baza: wydanie `2026.12.11` (`Code.IDE.apk`, SHA-256 `9aefc41b6667b9b383c8994d4f8194fc9dbd8978d301e42829d2cb2b8e658b4a`).
Wynik: `Expressive You - 2026.12.12`, versionCode `20261212`, minSdk 31 / targetSdk 34.

Okno koloru, most Emmet i ekran motywów przepisane z ręcznego smali na Kotlin (`classes3.dex`).

## Zawartość

| Plik | Co robi |
| --- | --- |
| `patches/kotlin/.../util/ColorPickerDialog.kt` | Okno koloru (WebView z `assets/colorpicker/index.html`, niezmieniony HTML). To samo API co wersja smali: `setColor`, `setOnColorListener`, `setShowOldColor`, `setBackdrop`, `setLabel`. |
| `patches/kotlin/.../compat/EmmetBridge.kt` | Most Emmet: jeden „ciepły” WebView na aktywność (tworzony przy pierwszym `canExpand`, niszczony z aktywnością lub po błędzie/limicie czasu), kolejka zapytań, okno tekstu 64 Ki, limit 10 s, anulowanie przy edycji. |
| `patches/kotlin/.../theme/ThemeIO.kt` | Zapis/odczyt motywów w preferencjach (klucze tokenów + klucze grup dla zgodności), kopia motywu wbudowanego, JSON `code-ide-theme` v1. |
| `patches/kotlin/.../theme/EditTheme.kt` | Edytor motywu: podgląd kodu na żywo, grupy (Podstawa, Słowa kluczowe, Literały i liczby, Komentarze, Inne), wiersz = próbka + nazwa tokenu + hex; Eksportuj, Przywróć kolory wbudowane (tylko kopie motywów wbudowanych). |
| `patches/kotlin/.../preferences/ThemePreferences.kt` | Ekran „Własne motywy”: Utwórz, Kopiuj motyw wbudowany…, Importuj motyw… (SAF, ≤ 64 KB), lista własnych motywów; eksport przez SAF. |
| `patches/apply_20261212.py` | Usuwa 22 pliki smali zastąpione Kotlinem, martwą ścieżkę „premium” (`premiumFeature`, `DroidEditActivity$34`, `Preferences$3`, warunek `app_name == "DroidEdit"` przy motywach) i nieużywane napisy `premium_*`; dodaje napisy EN/PL; dopisuje licencję MIT Emmet do `LICENSES`. |
| `patches/update_help_20261212.py` | Pomoc: motywy (kopiowanie, import/eksport, przywracanie, podgląd, grupy), Emmet (ciepły silnik), numer buildu. |
| `patches/stubs/`, `patches/build_kotlin.sh` | Jak w 2026.12.11; reguły R8 trzymają publiczne API klas wołanych ze smali. |
| `build_20261212.sh` | Dekompilacja → łatki → wersja → `apktool b` → `classes3.dex` → `zipalign -P 16` → `apksigner` v2+v3+v4 → weryfikacja. |

Format eksportu:

```json
{"format":"code-ide-theme","version":1,"name":"Mój motyw","background":"#1a1b26",
 "colors":{"NULL":"#c0caf5","KEYWORD1":"#bb9af7","DIGIT":"#0a84ff", "...": "..."}}
```

Wymagane są `background` i `colors.NULL`; brakujący token bierze klucz grupy (np. `keyword`), a gdy go nie ma — kolor `NULL`.

## Budowanie

```sh
android/2026-12-12/build_20261212.sh Code.IDE-2026.12.11.apk android/2026-12-12/patches key.pk8 cert.pem Code-IDE-2026.12.12.apk
```

Narzędzia i zmienne środowiska — jak w `android/2026-12-11/README.md`.

## Weryfikacja wykonana

- `apksigner verify --min-sdk-version 24 --v4-signature-file …idsig`: v2, v3 i v4 poprawne; certyfikat SHA-256 `1cb5322e…ef57`.
- `zipalign -c -P 16 4`: OK. Ponowna dekompilacja: versionCode `20261212`.
- Wszystkie wywołania ze smali do klas Kotlina (`ColorPickerDialog`, `EmmetBridge`, `ShareActions`, interfejs `ColorSelectedListener`) mają odpowiadające metody w `classes3.dex`.
- D8 9.6.1 przetworzył wszystkie trzy pliki dex bez błędów (nie zastępuje weryfikatora ART).
- Testy hosta: 43 przypadki regresji Emmet, 3 przypadki okna tekstu — OK.
- APK SHA-256: `3776de184a8a52295fe34b2039fa2dd6d2e24eb1dd1950e01d8fef1a918c4892`.

## Sprostowanie do 2026.12.11

Opis 2026.12.11 podawał, że ekran poleceń zewnętrznych „otwierał tylko dialog premium”. To nieprawda: zasób `app_name`
ma wartość `DroidEdit`, więc warunek był spełniony i ekran (oraz własne motywy) działał. 2026.12.12 usuwa sam warunek
i nieosiągalny dialog jako martwy kod.

## Niewykonane

- Test na urządzeniu (lista w `ZGODNOSC.md`, sekcja 2026-12-12).
