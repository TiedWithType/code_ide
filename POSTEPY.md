# Code IDE — dziennik postępów

## Zasady
- Bez push, commita zdalnego i publikacji GitHub Release.
- Baza: Emmet 2.4.11, commit 9d261b6, versionCode 20260923.
- Zakres: ikona i tytuł potwierdzenia zamknięcia niezapisanego pliku.

## Postępy
- [x] Zlokalizowano closeDocument(I) w DroidEditActivity.smali.
- [x] Potwierdzono użycie systemowej ikony alertu 0x1080027 i standardowego tytułu.
- [x] Odczytano wzorzec ikony informacji: grafika 21dp, pole 32dp, padding 4dp, odstęp 20dp, lewy inset 5dp.
- [x] Zastąpić alert konturową ikoną wykrzyknika i własnym tytułem XML.
- [x] Przebudować APK i sprawdzić podpis oraz zasoby gotowej paczki.
- [x] Przygotować APK, źródła poprawki i dziennik do przekazania; zaproponować dalsze prace.

## Propozycje z 2026-09-21 — stan historyczny; wdrożenie poniżej
1. Ujednolicić pozostałe okna ostrzeżeń i potwierdzeń na wspólnym układzie XML.
2. Dodać opcję „Zapisz i zamknij” do ostrzeżenia niezapisanych zmian.
3. Przetłumaczyć względne daty plików („hours ago”, „minutes ago”) i nazwę „untitled”.
4. Rozszerzyć Emmet o przechodzenie Tab/Shift+Tab między polami i własne snippety.
5. Przetestować Emmet na Androidzie: anulowanie operacji, cofanie, CSS w HTML, duże dokumenty.
6. Sprawdzić i wzmocnić istniejące zapisywanie stanu: odzyskiwanie niezapisanych dokumentów po ubiciu procesu.
7. Zweryfikować zależności i zgodność z nowszym Androidem przed podnoszeniem targetSdk.

- Wdrożono lokalnie: konturowe ! w okręgu, układ identyczny z i. Zachowano tekst i przyciski oraz logikę zamknięcia. Nowy versionCode: 20260924.

- Kontrola XML: rozmiary, odstępy i wyrównanie zgodne z nagłówkiem wyboru systemu plików.
- Przebudowa Apktool 2.12.1 zakończona powodzeniem.

## Wynik
- Podpis APK v2/v3 zweryfikowany dotychczasowym certyfikatem.
- Ponowna dekompilacja gotowego APK: nowy wektor, układ tytułu i versionCode prawidłowe.
- Brak urządzenia/emulatora: wygląd na Androidzie pozostaje do potwierdzenia.
- Nie wykonano push, zmiany tagu ani publikacji wydania.
- APK: Code-IDE-Emmet-2.4.11-UI1.apk
- SHA-256: f1ff8daae35c3438974b8e12581d2041faf2c99e868fe2a62a4c8c91b887ed34

# Aktualizacja 2026-09-22 — wdrożenie propozycji

Zakres zatwierdzony: dialogi i Quicksand, zapis i zamknięcie, lokalizacja, Emmet, odzyskiwanie i przegląd zgodności. Nadal bez push/release.

- [x] Odczytano zgłoszenie fix_quicksand_close_dialog.md. Font res/font/default.ttf to Quicksand; systemowy AlertDialog nadpisuje część krojów.
- [x] Sprawdzono zapis: stan serializowany bezpośrednio do droidedit.tmp; przerwanie zapisu może uszkodzić jedyną kopię.
- [x] Sprawdzono zapis pliku: sukces uploadu zeruje changed także po nowszej edycji — wymaga ochrony przed utratą zmian.
- [x] Wdrożyć wspólny nagłówek ostrzeżeń i Quicksand w dialogach.
- [x] Wdrożyć „Zapisz i zamknij” dopiero po udanym zapisie niezmienionej treści.
- [x] Przenieść untitled i daty względne do zasobów PL/EN.
- [x] Dodać pola Tab/Shift+Tab oraz edytor snippetów Emmet.
- [x] Atomowy zapis sesji, zapasowa kopia i okresowy checkpoint.
- [x] Przegląd Androida i zależności: ZGODNOSC.md. Testy hosta, podpis oraz kontrola gotowej paczki zakończone pomyślnie.

## Weryfikacja implementacji
- 43 przypadki JS Emmet: poprawne skróty, własne snippety HTML/CSS/JSX, pozycje pól, Unicode, limity.
- 14 przypadków modelu pól: Tab/Shift+Tab, przesunięcia po wpisywaniu/usuwaniu i anulowanie nieprawidłowego zakresu.
- 9 przypadków trwałości sesji: brak pliku, poprawne zastąpienie, uszkodzony plik, nieudana serializacja, przerwany obrót kopii, Unicode.
- Nazwa Bez nazwy i daty względne są zasobami XML; polskie plurale one/few/many/other.
- Quicksand zastosowany do nagłówków, komunikatów i przycisków natywnych dialogów; motyw globalny bez zmian.
- Własne snippety: menu Snippety Emmet, walidacja JSON przed zapisem, bez zewnętrznych plików i sieci.
- Pola Emmeta nie synchronizują powtórzeń tego samego placeholdera.

- Pierwsza pełna przebudowa nowych klas i zasobów zakończona powodzeniem.
- targetSdk pozostaje 34. JSch 0.1.48 i provider kryptograficzny v1.46 zidentyfikowane jako osobny zakres migracji.

## Wynik końcowy — 2026-09-22
- [x] Wdrożone: zapis i zamknięcie, ochrona zmian podczas zapisu, polskie nazwy i daty, Quicksand w dialogach, pola i snippety Emmet, checkpoint oraz kopia zapasowa sesji.
- [x] 66 przypadków testowych hosta (43 + 14 + 9) — bez błędów.
- [x] Kontrola katalogu składni, delegatów i lokalnych linków pomocy — bez błędów.
- [x] Pełna przebudowa Apktool, podpis v2/v3, ponowna dekompilacja, kontrola zasobów i wywołań smali.
- [x] Przygotowane APK, pełne źródła i aktualny dziennik do przekazania.
- [x] Bez commit/push na GitHub i bez publikacji nowego wydania.
- [ ] Test instalacji i interakcji na urządzeniu Android — brak urządzenia/emulatora w środowisku. Lista prób w ZGODNOSC.md.
- [ ] Migracja starszego JSch i providera kryptograficznego oraz podniesienie targetSdk — osobny zakres po przeglądzie, niewdrożony w tej paczce.

APK: Code-IDE-Editor-20260922.apk
VersionName: Expressive You - Editor 20260922
VersionCode: 20260925
SHA-256: 3b73cb5537d64ac091adafe5c8c2c3b58627e26dabdf48b295ac6b934b9d185d

## Publikacja — 2026-09-22

- Użytkownik polecił wypchnąć zmiany i APK do TiedWithType/code_ide.
- Przygotowano źródła, dokumentację i podpisany APK 20260925.
- Tag wydania: `editor-20260922`. Stan publikacji potwierdza strona GitHub Releases.

### Publikacja zakończona

- [x] Zmiany wypchnięte na main: 0f4ebf83a4b0f7da2458f53a98e175b47256644f.
- [x] Wydanie editor-20260922 opublikowane jako Latest.
- [x] Code-IDE-Editor-20260922.apk dodany do wydania; 6284629 bajtów.
- [x] SHA-256 na GitHubie zgodny z lokalnym APK: 3b73cb5537d64ac091adafe5c8c2c3b58627e26dabdf48b295ac6b934b9d185d.
- Release: https://github.com/TiedWithType/code_ide/releases/tag/editor-20260922
- Klucze podpisu nie zostały opublikowane. Test urządzenia nadal pozostaje do wykonania.

## Asystent pisania — 2026-09-22 (APK do testów)

- [x] Podpowiedzi Emmet po 350 ms bezczynności, do 3 widocznych propozycji z podglądem.
- [x] Własne snippety, kontekst HTML/CSS/JSX, wspólny silnik rozwijania, zachowanie ustawienia wcięć.
- [x] Odrzucanie nieaktualnego wyniku po edycji, ruchu kursora i zmianie dokumentu; brak dostępu do sieci.
- [x] Formularz snippetów: język, skrót, treść, edycja, usuwanie po potwierdzeniu, kontrola duplikatów.
- [x] Import/eksport JSON przez systemowy wybór pliku, limit rozmiaru, potwierdzenie zastąpienia zestawu.
- [x] Przełączniki podpowiedzi i automatycznego domykania w Asystencie pisania.
- [x] Nawiasy i cudzysłowy, otaczanie zaznaczenia, przejście przez istniejące zamknięcie, usuwanie pustej pary.
- [x] Domykanie HTML/XML z pominięciem znaczników pustych, samozamykających, komentarzy i bloków script/style.
- [x] Hook rzeczywistego wpisywania IME/klawiatury fizycznej, bez przepisywania otwieranych plików i wieloznakowych wklejeń.
- [x] Teksty PL/EN w XML, Quicksand panelu podpowiedzi i dialogów, zaktualizowana pomoc.
- [x] 43 przypadki regresji Emmeta + 15 podpowiedzi + 25 par znaków przeszły.
- [ ] Test urządzenia: różne klawiatury IME, położenie panelu nad klawiaturą, cofanie i ponawianie, import/eksport.

Wersja: Expressive You - Assist 20260922, versionCode 20260926.
Ta paczka jest przeznaczona do testów użytkownika; bez nowego push/release.
Podpowiedzi obejmują bieżący skrót, własny zestaw i popularne skróty, nie pełne LSP.
Podgląd w liście jest skrócony do dwóch linii. Rozpoznawanie kontekstu domykania jest leksykalne.

- [x] Dodatkowe 14 testów pól i 9 odzyskiwania przeszło — razem 106 przypadków.
- [x] Podpisany APK przebudowano i ponownie zdekompilowano; sprawdzono hooki, wersję i zgodność assets.
- [x] Podpisy v2/v3 zgodne z dotychczasowym certyfikatem.
- SHA-256: 90c8c0a29fb7e9c16357ba9e6ff2ff64f9210eea568a1eb107141e38026d5dd7

# Aktualizacja 2026-11-17 — linia 2026.11 (versionCode 20261117)

Zakres: zmiany użytkownika na bazie `com.code.ide.apk` 2026.11.14 (SHA-256 `b45b72111b475af7870f57eceb523837d8c0e37427da190f1fa8d36fcb4b8e6f`). Źródła: `android/editor-2026-11/`.

- [x] Crash przy starcie: baza 20261114 zawiera już poprawkę tła ikony (gradient radialny → liniowy) oraz `try/catch` wokół `Crashlytics.start()`. Przyczyny nie potwierdzono logiem z urządzenia; Crashlytics usunięto całkowicie.
- [x] Usunięto Crashlytics i RootTools (kod, zasoby, `RootTools.apk`, wpisy Bug reports/Root mode w Ustawieniach); typ systemu plików ROOT mapuje się na lokalny.
- [x] `Document` korzysta z `PieceTable`; `PieceTableEditable` (port AOSP `SpannableStringBuilder`) podpięty pod `ObservableEditText` od 262144 znaków.
- [x] Limit 1 MB zastąpiony `LargeFileGuard` (twardy limit 32 MiB + zapas pamięci); zbyt duży plik → wyjątek, plik nie jest otwierany.
- [x] Duże dokumenty w `onSaveInstanceState` zapisują się do pliku (`files/state/`), by nie przekroczyć limitu Binder.
- [x] Snippety Emmet: `EmmetSnippetsActivity` + `EmmetSnippetEditActivity`, grupy, import/eksport JSON naprawione (obsługa wyniku w Ustawieniach, BOM, spójne limity), pomoc `emmet.html#custom`. Ostrzeżenie o polach `${…}` poza `{}`/`[]` w HTML.
- [x] Błąd URI: zapis do oryginału zamiast do pliku tymczasowego (`UriBridge`).
- [x] Podpis dołączonym kluczem; certyfikat SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57` (zgodny z `com.code.ide.apk` 2026.11.14).

## Weryfikacja

- [x] Testy hosta: SnippetData, PieceTable, LargeFileGuard oraz test różnicowy portu z oryginalnym AOSP (150×700 + 6×6000 operacji) — bez błędów.
- [x] Odtwarzalność: świeża dekompilacja bazy + `apply_editor_20261117.py` + `build_editor.sh` → `classes.dex`, `classes2.dex`, `resources.arsc`, manifest identyczne z buildem referencyjnym.
- [x] Spójność wersji: apktool.yml (20261117 / `Expressive You - 2026.11.17`), `assets/help/index.html` (20261117), ta dokumentacja.
- [x] Kontrola sygnatur wywołań smali → klasy Java (0 braków).
- Artefakt: `Code-IDE-2026.11.17.apk`, SHA-256 `c8b7f99cdc0931f8106e5dd3f2c07716cd1253a574aeb3e357276bbe7ef298f7`.

## Odstępstwa i ryzyka (reguły.md)

- Nowy kod napisano w **Javie**, nie w Kotlinie (pkt 1). Uzasadnienie: `PieceTableEditable` jest portem kodu Java z AOSP weryfikowanym testem różnicowym; reszta to nowe helpery spójne z istniejącymi w `android/improvements/src/`. Migracja do Kotlina — osobny etap z testami regresji (pkt 2). Kandydaci: `SnippetData`, `LargeFileGuard`, `UriBridge`, aktywności snippetów.
- `classes2.dex` dołączany przy pakowaniu zamiast baksmali do drzewa (inna droga niż linia Assist; pkt 10 spełnione przez `apply_editor_20261117.py` + `build_editor.sh`).
- Dwa pliki pochodne od AOSP są na licencji Apache-2.0: `android/editor-2026-11/NOTICE.md`.
- **Dwie linie, niescalone**: `android/overlay/` = wydanie `editor-20260922` (minSdk 26); linia 2026.11 = minSdk 31, nowsza baza, bez pośrednich źródeł w repo.
- **Certyfikat różni się od opublikowanego wydania `editor-20260922`**: tamto APK jest podpisane `CN=Android Test Key` (SHA-256 `fc02a40e04cbd0c9e31f97e1917e42ba87684528d923d367f133bc47a227de1f`), nowe `CN=Android APK Signing` (`1cb5322e…`). Ten sam pakiet `com.code.ide`, więc aktualizacja nad wydaniem 20260922 **nie zainstaluje się** (wymaga odinstalowania). Wymaga decyzji przed publikacją.

## Niewykonane

- [ ] Test na urządzeniu Android (brak urządzenia/emulatora) — lista w ZGODNOSC.md.
- [ ] Pomiary czasu/pamięci dla dużych plików; stałe 32 MiB i 16 B/bajt to szacunki.
- [x] Commit i push do `main`: `d656d149e3ba7cb3e02dd41bb3d8bdb5e9928c43` (33 pliki). [ ] Tag `editor-20261117` i GitHub Release pozostają do utworzenia; APK zostanie dodany przez użytkownika.

# Aktualizacja 2026-12-10 — Expressive You 2026.12.10 (versionCode 20261210)

Baza: wydanie 2026.12.09. Źródła i skrypty: `android/2026-12-10/`.

- [x] Kolory 1:1 dla wszystkich tokenów jEdit; 18 motywów z kolorami tokenów; nowe kolory `digit`.
- [x] Lista motywów (siatka nazw tokenów, 4 w rzędzie) i edytor motywu z nazwami tokenów; zapis/usuwanie kluczy tokenów.
- [x] Nowe okno wyboru koloru (WebView, sRGB, kontrast WCAG); usunięty holocolorpicker; naprawione czyszczenie płótna (czarny podgląd) i miganie przy przeciąganiu.
- [x] Usunięte pozostałości FTP/FTPS/SFTP i integracja SL4A (kod, menu, skróty, zasoby).
- [x] Emmet: usunięty martwy silnik Java; okno tekstu zamiast całego dokumentu; podpowiedzi tylko dla obsługiwanych składni.
- [x] Skrót „Uruchom polecenie zewnętrzne” działa dla plików lokalnych; opisy poleceń zewnętrznych bez „serwera”.
- [x] Pomoc: polecenia zewnętrzne, kolory tokenów, okno koloru, Emmet, licencje.

## Weryfikacja

- [x] Podpis v2 kluczem `CN=Android APK Signing` (`1cb5322e…ef57`), `apksigtool verify` — OK; uszkodzona kopia odrzucona.
- [x] Ponowna dekompilacja bez odwołań do usuniętych klas i zasobów.
- [x] Testy hosta: Emmet 43, podpowiedzi 15, okno tekstu, okno koloru (Chromium).
- [x] Spójność wersji: `apktool.yml`, pomoc, README, wydanie `2026.12.10`.
- Artefakt: `Code.IDE.apk` w wydaniu `2026.12.10`, SHA-256 `6a8794e6bf15a3bc6462ae81cb2648071b714fdeeafe8545940b98c04801b091`.

## Odstępstwa (reguły.md)

- Zmiany w smali pisane ręcznie, bez Kotlina (pkt 1): w środowisku brak D8/R8, więc nie dało się skompilować nowego kodu do dex. Logika okna Emmet i okna koloru jest w JS/HTML, testowana na hoście.
- Podpis wykonany własnym skryptem v2 (brak `apksigner`), sprawdzony niezależnym weryfikatorem.

## Niewykonane

- [ ] Test na urządzeniu (lista w `ZGODNOSC.md`, sekcja 2026-12-10).
- [ ] Weryfikator ART dla ręcznie pisanego smali (uruchomienie na urządzeniu/emulatorze).

# Aktualizacja 2026-12-11 — Expressive You 2026.12.11 (versionCode 20261211)

Baza: opublikowane `Code.IDE.apk` 2026.12.10 (SHA-256 zgodne z artefaktem wydania). Źródła: `android/2026-12-11/`.

- [x] Usunięte polecenia zewnętrzne (menu, skrót, ustawienia, wykonywanie, zasoby, manifest).
- [x] Usunięte pozostałości chmury: `DROPBOX`, `BOX`, `GIT`, `DRIVE`, `ROOT`; neutralne teksty `remote_*`.
- [x] „Udostępnij” przepisane w Kotlinie (`ShareActions.kt` → `classes3.dex`).
- Sprostowanie (2026.12.12): dialog „premium” przy poleceniach zewnętrznych nie występował — ekran działał.
- [x] Środowisko: Build-Tools 35.0.1, android.jar 34, R8 9.6.1, Kotlin 2.1.21.
- [x] Podpis `apksigner` v2 + v3 + v4 (`.idsig`), `zipalign -P 16`.
- [x] Pomoc: bez strony poleceń zewnętrznych; build 20261211.

## Weryfikacja

- [x] `apksigner verify` v2/v3/v4, certyfikat `1cb5322e…ef57`.
- [x] Ponowna dekompilacja bez usuniętych klas i zasobów; D8 przetwarza wszystkie dex bez błędów.
- Artefakt: `Code.IDE.apk` SHA-256 `9aefc41b6667b9b383c8994d4f8194fc9dbd8978d301e42829d2cb2b8e658b4a` + `Code.IDE.apk.idsig`.

## Niewykonane

- [ ] Test na urządzeniu (`ZGODNOSC.md`, 2026-12-11).
- [ ] Tag i Release `2026.12.11` (sesja nie ma uprawnień — wykonuje właściciel).

# Aktualizacja 2026-12-12 — Expressive You 2026.12.12 (versionCode 20261212)

Baza: opublikowane `Code.IDE.apk` 2026.12.11 (SHA-256 `9aefc41b…8b4a`). Źródła: `android/2026-12-12/`.

- [x] Okno koloru w Kotlinie (`ColorPickerDialog.kt`), HTML bez zmian.
- [x] Emmet: `EmmetBridge.kt`, jeden ciepły WebView na aktywność, kolejka, limit 10 s.
- [x] Usunięta martwa ścieżka „premium” (`premiumFeature`, `DroidEditActivity$34`, `Preferences$3`, napisy `premium_*`); MIT Emmet w `LICENSES`.
- [x] Motywy: kopia motywu wbudowanego, import/eksport JSON, przywracanie kolorów, podgląd na żywo, nagłówki grup (`ThemeIO.kt`, `EditTheme.kt`, `ThemePreferences.kt`).
- [x] Pomoc: motywy i Emmet; build 20261212.
- Sprostowanie: w 2026.12.11 napisano, że ustawienia poleceń zewnętrznych otwierały tylko dialog „premium”. Błąd — `app_name` = `DroidEdit`, warunek był spełniony, ekran działał.

## Weryfikacja

- [x] `apksigner verify` v2/v3/v4, certyfikat `1cb5322e…ef57`; `zipalign -c -P 16` OK.
- [x] Wywołania ze smali do klas Kotlina rozwiązane; D8 przetwarza wszystkie dex bez błędów.
- [x] Testy hosta: Emmet 43 przypadki, okno tekstu 3 przypadki.
- Artefakt: `Code-IDE-2026.12.12.apk` SHA-256 `3776de184a8a52295fe34b2039fa2dd6d2e24eb1dd1950e01d8fef1a918c4892` + `.idsig`.

## Niewykonane

- [ ] Test na urządzeniu (`ZGODNOSC.md`, 2026-12-12).
- [ ] Tag i Release `2026.12.12` (wykonuje właściciel).

# Aktualizacja 2026-12-13 — Expressive You 2026.12.13 (versionCode 20261213)

Baza: `Code-IDE-2026.12.12.apk` (SHA-256 `3776de18…4892`). Źródła: `android/2026-12-13/`. Przegląd: `android/2026-12-13/PRZEGLAD_KODU.md`.

- [x] Przegląd kodu smali/Kotlin/Java – 20 znalezisk, poprawione w tym wydaniu (m.in. `IllegalAccessError` w `RetryListing`, CR dla „mac”, liczenie słów w zaznaczeniu od tyłu, link pomocy do nieistniejącej strony).
- [x] Bloki kodu w skrótach Emmet: dowolny język i „*”, pola `${N:…}`, `$0`, wcięcia; format JSON v3 (v1/v2 nadal czytane).
- [x] Pasek podpowiedzi: karta w stylu aplikacji, ikony ukryj/zamknij zamiast napisów, ikony rodzaju, bloki kodu + Emmet.
- [x] Kotlin: cały `com.code.ide.compat` poza rdzeniem bufora; nowy pakiet `com.code.ide.storage`; `HelpPageViewer`.
- [x] Pamięć aplikacji (`/data/data/com.code.ide`) i foldery SAF w oknach Otwórz/Zapisz, ekran „Pamięć i foldery”.
- [x] Pomoc na `androidx.webkit.WebViewAssetLoader` (androidx.webkit 1.18.0, pobierany z sumą SHA-256), licencja Apache-2.0.
- [x] Usunięte `dummy_*` (89 zaślepek, ID zasobów ciągłe), `editTextDummy` → `editTextFocusSink`, 37 martwych klas i 96 metod.
- [x] Napisy snippetów jako zasoby EN/PL; motywy: potwierdzenie usunięcia, ograniczony import, eksport odporny na obrót.

## Weryfikacja

- [x] Podpis kluczem właściciela (klucz tylko lokalnie, poza repo): cert `1cb5322e…ef57`; `zipalign -c -P 16` OK.
- [x] `verify_links.py`: 591 klas, 0 problemów; D8 przetwarza wszystkie dex.
- [x] Testy hosta: `HostTests.kt` 77 sprawdzeń, Emmet 43 przypadki.
- Ustawienia: podekran **Inne** scalony z **Edytor** – dawne opcje „Inne” są teraz w „Edytor”; napisy `pref_cat_other*` usunięte, opis „Edytor” uzupełniony.
- Artefakt: `Code-IDE-2026.12.13.apk` SHA-256 `458e05bb3629acd7f237d50feeb71d538cbbe28643b3665ea32a5701f89181f5` + `.idsig`.

## Niewykonane

- [x] Test na urządzeniu (`ZGODNOSC.md`, 2026-12-13, pkt 1–11) – potwierdzony przez użytkownika; SAF z dyskiem w chmurze niesprawdzony (brak takiego dostawcy na urządzeniu).
- [x] README ze zrzutami nowych stron pomocy; treść Release w `android/2026-12-13/RELEASE_NOTES.md`.
- [x] Tag i Release `2026.12.13` – utworzone przez właściciela: tag na `f003562`, plik `Code.IDE.apk` (SHA-256 `458e05bb…181f5`, sprawdzony po pobraniu: podpis, certyfikat, zipalign, versionCode), opis zgodny z `RELEASE_NOTES.md`.
- [ ] Zrzuty nowych ekranów aplikacji (pasek podpowiedzi, „Pamięć i foldery”, edytor bloku) – użytkownik dostarczy przy następnym wydaniu (w tym środowisku brak emulatora).

# Aktualizacja 2026-12-14 — Expressive You 2026.12.14 (versionCode 20261214)

Baza: opublikowany `Code.IDE.apk` 2026.12.13. Szczegóły: `android/2026-12-14/README.md`.

- Okna dialogowe w stylu Material 3 – wspólny wygląd w `AppUi.show`: tytuł 22 sp, treść 15 sp w kolorze drugorzędnym,
  przyciski bez wersalików w kolorze akcentu, przycisk destrukcyjny w kolorze błędu.
- Tytuł ostrzeżenia: ikona 24 dp nad wyśrodkowanym tytułem.
- Zamykanie pliku: „Zapisać zmiany?”, nazwa pliku w treści, „Nie zapisuj” / „Anuluj” / „Zapisz” w jednym wierszu
  (wcześniej PL „Wymuś zamknięcie pliku”).
- Poprawione teksty okien EN/PL; usunięte znaki U+200B z 5 napisów PL.
- Kolorowanie składni (źródło: `syntax/modes`, kopiowane do APK): przepisane `props.xml` i `smali.xml`, całe literały
  liczbowe w 12 trybach, zmienne powłoki i `$(…)`, encje XML, poprawione komentarze (CIL, Maple, MySQL, roff, YAB,
  JAMon, FHTML, PHP przed `?>`), `%s` w napisach Pythona, katalog posortowany. Regresja: 52 przypadki / 338 asercji.
- Emmet i bloki kodu: skróty z `:` nie gubią podpowiedzi; zmienne dynamiczne w skrótach (`link:${kind}` → `link[as=${kind}]`,
  `log:${msg}`), podpowiedź wstawia zmienne jako pola. Testy: hosta 90, Emmet 54.

## Weryfikacja

- Podpis v3, certyfikat `1cb5322e…ef57`, `zipalign -P 16`, versionCode 20261214, `verify_links.py` 598 klas / 0 problemów,
  D8 na 3 plikach dex, testy hosta 90 OK, Emmet 54 + 15.
- Artefakt: `Code-IDE-2026.12.14.apk` SHA-256 `f910c3173480a235f1cc4c966f9038d191a5422d4b159d80aaad16c0104c94e0` + `.idsig`.

## Niewykonane

- [x] Test na urządzeniu (`ZGODNOSC.md`, 2026-12-14) – użytkownik potwierdził wygląd okien; punkty szczegółowe nie były zgłaszane osobno.
- [x] Emmet na urządzeniu (`ZGODNOSC.md`, 2026-12-14, punkty 11–12) – potwierdzone przez użytkownika.
- [x] Kolorowanie składni na urządzeniu (`ZGODNOSC.md`, 2026-12-14, punkty 7–10) – potwierdzone przez użytkownika.
- [x] Tag i Release `2026.12.14` – utworzone przez właściciela: tag na `7acfcb8` (main, jeden commit squash), plik `Code.IDE.apk` (SHA-256 `f910c317…94e0`, sprawdzony po pobraniu: podpis, certyfikat, zipalign, versionCode 20261214), opis zgodny z `RELEASE_NOTES.md`.

# Aktualizacja 2026-12-15 — Expressive You 2026.12.15 (versionCode 20261215)

Baza: opublikowany `Code.IDE.apk` 2026.12.14. Szczegóły: `android/2026-12-15/README.md`.

- Pola lustrzane: powtórzony numer pola w bloku kodu i własnym snippecie Emmet edytowany razem (Kotlin: `FieldRanges`,
  `EmmetFields`, `CodeBlocks.render`; Emmet: znaczniki pól w `adapter.js`).
- Menu ekranu snippetów: „Pomoc” zamiast obciętego opisu pól (`snip_help`).
- Pomoc: pola lustrzane.
- Długie linie (> 10 000 znaków) bez kolorowania – zminifikowany JSON 3,7 MB w jednej linii zawieszał aplikację (`LongLines`).

## Weryfikacja

- `tools/check_apk.sh`: podpis, certyfikat `1cb5322e…ef57`, `zipalign -P 16`, versionCode 20261215, 617 klas / 0 problemów,
  D8, składnia 58/349, Emmet 67 + 15, testy hosta 154.
- Artefakt: `Code-IDE-2026.12.15.apk` SHA-256 `aade371cf2bc17980a01110bb60375a72bfb8649bed15a754a095b505ac5a41d` + `.idsig`.

## Niewykonane

- [x] Test na urządzeniu (`ZGODNOSC.md`, 2026-12-15, punkty 1–4) – potwierdzony przez użytkownika.
- [x] Punkt 5 – pliki 0,25–2 MB w jednej linii otwierają się bez kolorów, ale ruch kursora w długiej linii zawiesza
  edytor, a JSON 3,7 MB wysypuje aplikację. Próba: formatowanie JSON przy wczytaniu – na urządzeniu zawiesiło
  aplikację już przy 0,25 MB, **wycofane** na prośbę użytkownika (build `9e0ccb04…f57d` nieaktualny).
- Decyzja użytkownika: pliki > 1 MB odrzucane (`LargeFileGuard.HARD_CAP` 32 MB → 1 MB; testy hosta 154). Zbudowany: SHA-256 `f9126193…d164`.
- [x] Punkt 6 – odmowa pliku > 1 MB i regresja potwierdzone na urządzeniu („wszystko działa, limit 1 MB ok”).
- Użytkownik: `<${1:div}>${2}</$1>` jako snippet Emmet się nie rozwijał (Emmet traktował HTML jako nazwę znacznika)
  → `adapter.js: rawMarkup` – snippet HTML zaczynający się od `<` wstawiany jako tekst z polami (Emmet 61, podpowiedzi 15).
  Zbudowany: SHA-256 `a8621280…3ade`.
- [x] Punkt 7 – snippet HTML jako zwykły HTML (z lustrem tagu) potwierdzony na urządzeniu. Skrót z samej zmiennej
  (`${tag}`) przejmuje wbudowane skróty Emmet – użytkownik: bez blokady, zostaje jak jest.
- [x] Punkt 8 – przypadki brzegowe (cofanie, wyjście z pola, `tg+tg`, plik < 1 MB) potwierdzone.
- Użytkownik: „za mało zmian na wydanie” → dodane: zakomentuj/odkomentuj (Ctrl+/), zmiana nazwy pary tagów,
  owiń skrótem Emmet (Ctrl+Shift+A), przegląd trybów składni (7 trybów). Testy: hosta 154, Emmet 67,
  podpowiedzi 15, składnia 58/349. Zbudowany: SHA-256 `2cfcb9e5…898e`.
- [x] Punkty 9, 10, 12 (komentarze, para tagów, składnia) potwierdzone na urządzeniu („wszystko działa”).
- [x] Punkt 11 (owiń skrótem) potwierdzony; użytkownik zgłosił dodatkowe wcięcie – poprawka: Enter z klawiatury
  fizycznej wywoływał owinięcie dwa razy (onEditorAction przy KEY_DOWN i KEY_UP). Zbudowany: SHA-256 `28d668a8…903c`.
- [x] Po poprawce Enter owija raz – potwierdzone. Użytkownik: Shift na klawiaturze sam robi wcięcie i pokazuje
  przycisk głośności → skrót owijania zmieniony na Ctrl+K (`1,0,0,39`, nowy klucz `shortcut_wrap_abbr`, by stara
  zapisana wartość nie obowiązywała). Zbudowany: SHA-256 `c9fbdabb…ec57`.
- [x] Ctrl+K potwierdzony na urządzeniu („wszystko działa, Ctrl+K ok”).
- Pomoc: skrót owijania Ctrl+K (było Ctrl+Shift+A), w „Files” dopisany limit 1 MB i brak kolorowania linii > 10 000 znaków.
  Build końcowy: SHA-256 `aade371c…a41d` (check_apk: wszystko OK).
- [x] Tag i Release `2026.12.15` opublikowane przez właściciela; `tools/verify_release.sh 2026.12.15` – wszystko OK
  (tag = main `1a9f30b`, asset SHA-256 `aade371c…a41d`, certyfikat `1cb5322e…ef57`, zipalign, opis = RELEASE_NOTES.md).
