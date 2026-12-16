# Migration plan → 2.0.0 (review of `com.aor.droidedit`)

Zadania: `BACKLOG.psv` (M0–M8, W1). Stan etapów aktualizuj tam, nie tutaj.

Podstawa: dekompilacja wydania 1.0.0 (APK 1 626 497 B). Liczby to pomiary z tego APK. Wartości oznaczone „szac.” to szacunki.

## 1. Stan obecny

### Rozmiar APK (skompresowany, ~1,59 MB)
| Część | W APK | Uwagi |
|---|---|---|
| `assets/syntax` (234 tryby XML) | 527 KB | 3,0 MB XML parsowane SAX-em przy otwieraniu pliku |
| `classes.dex` + `classes2.dex` | **494 KB (nieskompresowane!)** | `doNotCompress: dex` — po deflate 189 + 20 KB |
| `classes3.dex` (Kotlin) | 135 KB | R8 tylko dla własnego kodu |
| czcionki (3 mono + woff2 pomocy) | ~200 KB | pełne zestawy znaków |
| `resources.arsc` | 91 KB | nieskompresowany (wymóg targetSdk ≥ 30) |
| `res/` | 44 KB | 46 bitmap webp xxhdpi |
| emmet.js, pomoc, motywy | ~170 KB | |

### Kod `com.aor.droidedit` (smali, ~60 tys. wierszy, 125 klas)
| Pakiet | Wiersze | Uwagi |
|---|---|---|
| `DroidEditActivity` + 60 klas anonimowych | 22 600 | jedna klasa: 172 metody, 11 tys. wierszy |
| `highlighting/*` | 14 500 | port jEdit: TokenMarker, XModeHandler, ParserRule |
| `util` | 8 300 | **Base64 = 6 900 wierszy** (własna kopia; jest `android.util.Base64`) |
| `preferences` | 7 700 | `PreferenceActivity` (przestarzała), 5 zagnieżdżonych `PreferenceScreen` |
| `theme` | 6 100 | Theme, EditTheme, ThemeIO |
| `custom` | 5 200 | ObservableEditText, PullToRefreshListView, HelpPageViewer |
| `document` | 4 300 | Document (zapis, kodowanie, podświetlanie) |
| `filedialog`, `fs/*` | 7 400 | Dialog plików, systemy plików, AsyncTask |
| `android/support/v4` | 38 900 (36 % classes.dex) | używane tylko `DrawerLayout` i `FileProvider`, a domknięcie zależności obejmuje wszystkie 160 klas |

## 2. Przegląd kodu — znaleziska

**Architektura**
- `DroidEditActivity` to klasa-bóg. W jednym miejscu są edytor, karty, otwieranie i zapis, szukanie, menu, klawiatura, podświetlanie i licznik linii. Każda zmiana wymaga łatki smali w pliku liczącym 11 tys. wierszy. Stąd biorą się najczęstsze regresje i koszt utrzymania.
- Build polega na łataniu opublikowanego APK: apktool, potem łatki smali i stuby Javy. Nowy kod Kotlin wywołuje smali przez stuby, więc kompilator nie sprawdza zgodności sygnatur. Wykrywa to dopiero `verify_links.py`.
- Ustawienia są rozproszone: `getSharedPreferences`/`getDefaultSharedPreferences` w 19 plikach, klucze jako napisy.

**Wydajność**
- Podświetlanie i numery linii działają na `java.util.Timer` (`SyntaxHighLight`, `UpdateLineCount` jako `TimerTask`). Cykliczne odpytywanie zamiast reakcji na zmianę tekstu oznacza ciągłe budzenie wątku i dodatkowe zużycie baterii.
- Numery linii to osobny `EditText`, do którego licznik dopisuje (`append`) tekst. Przy dużych plikach jest to kosztowne. Powinny być rysowane w `onDraw` gutteru.
- Tryby składni są parsowane z XML (SAX) przy każdym pierwszym użyciu. Wyrażenia regularne są kompilowane przy wczytaniu trybu.
- Wysokość ekranu jest liczona przez `Display.getHeight()` (przestarzałe, błędne przy podzielonym ekranie i wcięciach).

**Niezawodność i bezpieczeństwo**
- `ObjectInputStream`/`Serializable` w 5 plikach (`FileSystem`, `RecentFileSystem`, `AtomicStore`). Dane zapisane z nazwami klas `com.aor.droidedit.*` przestaną się wczytywać po zmianie pakietu. Format jest kruchy i niebezpieczny przy niezaufanym wejściu.
- `AsyncTask` w 14 plikach: przestarzałe API, wycieki aktywności przy obrocie i brak anulowania.
- `requestLegacyExternalStorage` jest ignorowane od API 30, czyli jest martwą flagą.
- `enableOnBackInvokedCallback="false"` wyłącza animację przewidywanego powrotu.

**Martwy kod i zasoby** (kandydaci; każdy do potwierdzenia przy usuwaniu)
- Pozostałości Google Play Services, Maps, Wallet i Ads: 43 `attr`, `google_play_services_version`, id `hybrid/satellite/terrain/buyButton/sandbox…`, `wallet_buy_button_place_holder`.
- Layouty bez odwołań: 16 z 29 (`main_window*`, `file_dialog`, `file_row`, `browser_list`, `navigation_*`, `activity_chooser`…).
- Napisy: około 294 z 442 bez stałej w kodzie. Część jest pobierana po nazwie, więc wymagają weryfikacji.
- Style: 9 z 46 bez odwołań, poza tym 20 `AppTextAppearance*`, które można zastąpić kilkoma stylami tekstu.
- Pozostałe kandydaty: `dimen` koła kolorów (11), `menu/action_bar`, czcionki `carlos_ae_*`, drawable (11).

**Przejścia między ekranami (przyczyna „skakania”)**
Ekrany są trzech różnych rodzajów, a każdy animuje się inaczej:
1. Aktywności (Emmet, Pamięć, Pomoc, Motywy) korzystają z domyślnej animacji systemu, czyli wsuwania.
2. `Dialog` pełnoekranowy (`DroidEditFileDialog`, `EditTheme`, `ColorPickerDialog`) oraz zagnieżdżone `PreferenceScreen` w Ustawieniach otwierają się jako okno bez animacji aktywności, więc „wyskakują”.
3. `ViewFlipper` z menu (`MenuTransitions`) używa własnych animacji o innych czasach.

Nie ma wspólnego `windowAnimationStyle` ani `overrideActivityTransition`.

## 3. Kotlin, a Rust?

**Rust: nie.**
- Biblioteka `.so` to ok. 300–600 KB na ABI (z crate `regex`), czyli więcej niż cały zysk z migracji.
- Wywołania JNI na każdą linię przy podświetlaniu zjadają przewagę szybkości.
- Dochodzi drugi toolchain, NDK i testy na dwóch ABI.

Wąskie gardła (parsowanie XML, timer, gutter, regexy) usuwa się w Kotlinie: prekompilowane tryby, inkrementalne podświetlanie i cache stanu linii. Do Rusta warto wrócić tylko wtedy, gdy profil na urządzeniu pokaże, że tokenizer jest wąskim gardłem przy plikach ≥ 1 MB.

**Kotlin bez dodatkowych bibliotek.** Bez coroutines (+ok. 100 KB) i bez AppCompat ani Material Components (+kilkaset KB). Wątki obsługują: jeden `Executor`, `Handler` i mała klasa `Task` z anulowaniem.

## 4. Docelowa architektura

- **Build ze źródeł, bez bazowego APK:** `aapt2` (res), `kotlinc`, R8 (pełne shrink/optimize całej aplikacji) i podpis tym samym kluczem. Znikają apktool, smali, stuby i `verify_links.py`. Pakiet aplikacji `com.code.ide` zostaje, więc aktualizacja działa bez reinstalacji.
- **Moduły** (pakiety `com.code.ide.*`): `editor` (widok, gutter, klawiatura, asystent), `document` (bufor PieceTable już istnieje, kodowania, zapis), `syntax` (silnik, tryby), `fs` (lokalny, SAF, pamięć aplikacji, ostatnie), `settings`, `theme`, `ui` (wspólne okna, przejścia, style), `help`.
- **Stan i ustawienia:** jeden obiekt `Settings` z typowanymi kluczami. Pliki aplikacji (ostatnie, foldery, motywy) zapisywane w JSON, z jednorazową migracją ze starego `Serializable`.
- **Zgodność:** `activity-alias` o nazwie `com.aor.droidedit.DroidEditProActivity`, żeby skróty na ekranie głównym działały dalej. Klucze `SharedPreferences` bez zmian. `FileProvider` z tym samym `authority`.

## 5. Plan etapami

Każdy etap kończy się buildem z zielonym `check_apk`, punktami w `DEVICE_TESTS.psv` i testem na telefonie. Kolejny etap zaczyna się dopiero po potwierdzeniu poprzedniego.

### Etap 0 — siatka bezpieczeństwa
- `tools/size_report.sh`: rozmiar APK z podziałem na sekcje, porównanie z poprzednim buildem.
- Testy różnicowe silnika podświetlania: tokeny obecnego `TokenMarker` (uruchamiany na JVM ze smali→jar) kontra nowy silnik, dla `assets/syntax/examples` i przypadków z `cases.xml`.
- Testy hosta dla `Document` (kodowania, końce linii, zapis) i `fs` (ścieżki, SAF jako atrapa).
- Lista ekranów i przejść do testu na telefonie, jako punkty bazowe w `DEVICE_TESTS.psv`.

### Etap 1 — szybkie zyski (bez migracji kodu)
| Zadanie | Zysk |
|---|---|
| Kompresja `classes.dex`/`classes2.dex` (`doNotCompress` bez `dex`) | **−285 KB** |
| Minifikacja trybów XML przy buildzie (komentarze, wcięcia) | −105 KB |
| Usunięcie pozostałości Play Services (attr, id, string, integer) | −10–20 KB szac. |
| `util.Base64` → `android.util.Base64` | −10–15 KB szac. |
| `requestLegacyExternalStorage` usunięte | — |

Wynik etapu: ok. 1,2 MB, ten sam kod.

### Etap 2 — liście: `util`, `fs`, `document` → Kotlin
- `util/*` (Alert, FontUtils, StringFormatter, Buttonizer, TooltipListener, ColorPicker), z czego Base64 usunięte.
- `fs`: interfejs `FileSystem` i implementacje (lokalny, ostatnie, SAF i pamięć aplikacji już są w Kotlinie). `AsyncTask` zastąpione `Task`. Format „ostatnich” zmieniony na JSON z migracją.
- `document/Document`: kodowania, BOM, końce linii, zapis atomowy (`AtomicStore` już jest).

### Etap 3 — silnik składni
- Port `highlighting/*` do `com.code.ide.syntax`, z testem różnicowym 1:1 względem starego silnika.
- **Prekompilacja trybów przy buildzie:** XML zamieniany na zwarty format binarny (pula napisów, tablice reguł, słowa kluczowe jako posortowane tablice) z leniwym ładowaniem. Zysk szac.: −150–250 KB w APK, szybsze pierwsze otwarcie pliku, brak SAX w runtime. jEdit XML w `assets/syntax/modes` pozostaje źródłem prawdy.
- Inkrementalne podświetlanie: stan `LineContext` cachowany per linia, przeliczanie od zmienionej linii do miejsca, gdzie stan się zbiega, tylko w widocznym obszarze, wyzwalane zmianą tekstu i przewinięciem (bez `Timer`).

### Etap 4 — ekrany
- **Ustawienia:** własne lekkie ekrany zamiast `PreferenceActivity` i zagnieżdżonych `PreferenceScreen`. Każda sekcja to zwykły ekran z tym samym przejściem, a pozycje są budowane z jednej deklaracji (klucz, typ, domyślna wartość, napisy).
- **Motywy:** `ThemePreferences`, `EditTheme` i `ColorPickerDialog` scalone w jeden ekran edycji motywu.
- **Dialog plików** → pełny ekran (aktywność) zamiast `Dialog`. `PullToRefreshListView` usunięty (odświeżanie z menu albo gestem systemowym).
- **Szuflada:** własny lekki drawer zamiast `support.v4.DrawerLayout`, własny `FileProvider` (ok. 80 wierszy). Usuwa to całe `android/support/v4`: −60–70 KB szac. po R8.
- Pomoc (`HelpPageViewer`) w Kotlinie.

### Etap 5 — `DroidEditActivity`
Rozbicie na kontrolery z testami hosta tam, gdzie logika nie zależy od widoku:
- `EditorController`: tekst, zaznaczenie, undo, tylko do odczytu;
- `Tabs`: lista dokumentów, przełączanie, zamykanie z pytaniem o zapis;
- `FileActions`: otwórz, zapisz, zapisz jako, weryfikacja zmian z dysku;
- `SearchReplace`;
- `MenuBar` i `ExtraKeys`;
- `Gutter`: numery linii w `onDraw`;
- `Shortcuts`: mapa skrót → akcja (dziś `packed-switch` w smali).

Akcje edytora (z `LineActions`, `EmmetBridge` itd.) rejestrowane w jednym rejestrze `Action(id, label, shortcut, run)`. Menu, skróty i wiersz akcji czytają z tego samego rejestru.

### Etap 6 — porządek w `res`
- Usunięcie zasobów bez odwołań (lista z etapu 0, potwierdzana kompilacją i `aapt2 --emit-ids`). Przy buildzie ze źródeł robi to automatycznie R8 + `shrinkResources`, a lista kontrolna w repo pilnuje, żeby nic nie wróciło.
- 46 bitmap xxhdpi → wektory (`ic_*` w stylu tych, które już są). Ostre na każdej gęstości, barwione z motywu.
- Style: jeden motyw aplikacji, 4–5 stylów tekstu (tytuł, treść, podpis, przycisk, kod) zamiast 20 `AppTextAppearance*`. Jedno źródło kolorów (tokeny Material 3) dla aplikacji i okien.
- Napisy: wspólne klucze, usunięte duplikaty EN/PL, kontrola kompletności tłumaczeń w `check_apk`.
- Czcionki: podzbiór znaków (latin + latin-ext + symbole edytora): −50–70 KB szac.

### Etap 7 — przejścia i animacje
- Wspólny styl przejść dla aktywności przez `windowAnimationStyle` w motywie. Na API 34 używane jest `overrideActivityTransition`: wsuwanie z zanikaniem, 250 ms, `fast_out_slow_in`. Ten sam czas dla `MenuTransitions`.
- Okna (`AppUi.show`) z jedną animacją wejścia i wyjścia (fade + scale 0,95→1).
- Przewidywany powrót: `enableOnBackInvokedCallback="true"` i `OnBackInvokedCallback` zamiast `onBackPressed` (3 klasy). Działa przy targetSdk 34 i daje płynny gest wstecz.
- Brak białego błysku: `windowBackground` w kolorze motywu na każdym ekranie (jak już w Pomocy).

### Etap 8 — wydanie 2.0.0
- Wszystkie punkty `DEVICE_TESTS.psv` potwierdzone, w tym aktualizacja z 1.x z zachowaniem ustawień, ostatnich plików, folderów SAF, snippetów i motywów.
- Zmiana MAJOR uzasadniona: nowy format danych (z migracją), przebudowa ekranów i usunięte elementy (pull-to-refresh).
- `VERSIONING.md`: nazwa kodowa serii 2.x.

## 6. Cele i bramki jakości

| Miara | 1.0.0 | Cel 2.0.0 |
|---|---|---|
| Rozmiar APK | 1,59 MB | **≤ 0,9 MB** szac. (etap 1: ~1,2 MB) |
| Kod smali / stuby | 60 tys. wierszy / tak | 0 / nie |
| Największa klasa | 11 tys. wierszy | ≤ 800 wierszy |
| Testy hosta | 206 | + silnik składni (różnicowo), Document, fs, Settings, Action registry |
| Ostrzeżenia kompilatora | dopuszczone | `-Werror`, bez przestarzałego API poza udokumentowanymi wyjątkami |

Inne zasady jakości:
- Każdy etap ma osobny build testowy z wersją `2.0.0` (bez wydań pośrednich), zgodnie z `VERSIONING.md`.
- Ryzyko regresji ogranicza test różnicowy względem 1.0.0 dla każdej przenoszonej logiki.
- Nie ma emulatora w chmurze, więc każdy etap kończy test na telefonie, zapisywany jawnie w `DEVICE_TESTS.psv`.

## 7. Kolejność i koszt (orientacyjnie)

| Etap | Koszt | Ryzyko |
|---|---|---|
| 0 siatka | M | niskie |
| 1 szybkie zyski | S | niskie |
| 2 liście | M | niskie |
| 3 składnia | L | średnie (test różnicowy) |
| 4 ekrany | L | średnie |
| 5 DroidEditActivity | XL | wysokie: dzielić na małe kroki |
| 6 res | M | niskie po etapach 4–5 |
| 7 przejścia | S | niskie |

Przejście z łatania APK na build ze źródeł następuje na końcu etapu 5, gdy smali przestaje być potrzebne. Do tego czasu obecny pipeline działa bez zmian.
