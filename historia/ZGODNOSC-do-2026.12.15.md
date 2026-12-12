# Zgodność — archiwum do wydania 2026.12.15 (zamknięte; od 2026.12.13 potwierdzone na telefonie)

# Przegląd zgodności — 2026-09-22

## Potwierdzone w aplikacji

- minSdk 26, targetSdk 34. W tej poprawce nie podniesiono targetSdk.
- Nowe klasy skompilowano jako Java 8, D8 min-api 26, bez bibliotek natywnych.
- Brak plików .so w głównej aplikacji. To nie jest test urządzenia z pamięcią 16 KiB ani test dołączonego narzędzia RootTools.apk.
- WebView uruchamia lokalny pakiet Emmet. Zablokowane są połączenia sieciowe, dostęp do plików i zawartości; brak mostka JavaScriptInterface.
- Nie dodano uprawnień ani eksportowanych komponentów. W istniejącym manifeście są FileProvider, obsługa powiadomień i dostęp do plików z wcześniejszych poprawek.
- Quicksand pochodzi z istniejącego res/font/default.ttf; identyczne bajty w assets/fonts/quicksand.ttf pozwalają jawnie ustawić font dialogu bez zmiany motywu aplikacji.

## Zależności

| Składnik | Potwierdzony stan | Wniosek |
|---|---|---|
| Emmet | 2.4.11, wersja przypięta w package-lock.json | Zachowano wersję i rozszerzono adapter |
| esbuild | 0.25.10, zależność budowania | Nie trafia do APK jako narzędzie wykonywalne |
| JSch | 0.1.48 (stała VERSION w smali) | Wymaga osobnego planu migracji i testów SFTP; nie podmieniano biblioteki bez weryfikacji |
| SpongyCastle/BouncyCastle | Provider deklaruje v1.46 | Stary stos kryptograficzny, wymaga osobnego przeglądu zależności |
| Android support-v4, stare Google API/Ads, Apache Commons | Pakiety obecne w smali, nie wszystkie wersje dają się wiarygodnie ustalić | Samo złożenie APK nie potwierdza aktualności ani bezpieczeństwa tych bibliotek |

To inwentaryzacja, nie pełny audyt podatności. Nie deklarujemy aktualizacji wszystkich zależności.

## Podnoszenie targetSdk

Dokumentacja Androida opisuje wymuszenie edge-to-edge po przejściu na targetSdk 35 na Androidzie 15. Dla tego edytora trzeba wcześniej przetestować insets, klawiaturę, pasek narzędzi, dialogi i nawigację wstecz. Zmiana samej liczby w manifeście nie wystarcza.

Źródła:
- https://developer.android.com/about/versions/15/behavior-changes-15
- https://developer.android.com/develop/ui/views/layout/edge-to-edge
- https://developer.android.com/guide/practices/page-sizes

## Testy urządzenia — niewykonane w tym środowisku (zastąpione testami nowszych wydań)

1. Android 8/13/15/16: otwarcie, zapis, nadpisanie i anulowanie wyboru miejsca zapisu.
2. Zapis i zamknięcie: nowy dokument, istniejący plik, błąd uprawnień, zmiana treści podczas zapisu.
3. Quicksand: tytuł, wiadomość i trzy przyciski, skalowanie fontu oraz wąski ekran.
4. Emmet: Ctrl+Space, Tab/Shift+Tab, tab aplikacji, cofanie i przełączanie dokumentów.
5. Odzyskiwanie: ubić proces po checkpointcie i podczas zapisu; sprawdzić treść i pozycję kursora.
6. Duże dokumenty: checkpoint serializuje model na głównym wątku, więc należy zmierzyć opóźnienie przed planowaniem dalszej optymalizacji.

Ograniczenia: brak emulatora/urządzenia Android; testy hosta, kompilacja i dekompilacja nie zastępują tych prób.

# Przegląd zgodności — 2026-11-17 (linia 2026.11)

## Potwierdzone w paczce

- minSdk 31, targetSdk 34. Nowe klasy: Java 8, `dx --min-sdk-version=26`, dołączone jako `classes2.dex` (multi-dex natywny od API 21).
- Usunięto RootTools i Crashlytics (kod, zasoby, osadzony `RootTools.apk`); brak ich śladów w `classes*.dex` poza stałą nazwy w `R$string`.
- `PieceTableEditable` korzysta wyłącznie z publicznego API (`Selection.SELECTION_START/END` są publiczne); nie używa refleksji ani ukrytych metod. Ukryte `GraphicsOperations` pominięto; zakładamy, że `Canvas`/`Paint` użyją wtedy ścieżki przez `TextUtils.getChars` (do potwierdzenia na urządzeniu).
- Dokument w `onSaveInstanceState`: tekst > 65 536 znaków trafia do `files/state/spill_*.txt`; pliki starsze niż 7 dni są sprzątane. Przy braku pliku stanu tekst wraca pusty (rzadki przypadek; nie wykonano próby ubicia procesu).

## Zmiana certyfikatu podpisu

Wydanie `editor-20260922` jest podpisane `CN=Android Test Key` (SHA-256 `fc02a40e…de1f`). Linia 2026.11 jest podpisana
dostarczonym kluczem `CN=Android APK Signing` (SHA-256 `1cb5322e…ef57`). Pakiet jest ten sam (`com.code.ide`), więc Android
odrzuci aktualizację nad wydaniem 20260922. Do decyzji: zachować nowy klucz i poinformować o odinstalowaniu, albo podpisać dawnym kluczem.

## Testy urządzenia — niewykonane w tym środowisku (zastąpione testami nowszych wydań)

1. Start aplikacji po zmianach (w tym ikona/tło i brak Crashlytics); Ustawienia bez pozycji Bug reports/Root mode.
2. Otwieranie z zewnątrz: `externalstorage`, Pobrane (`raw:`/numeryczne), `media`, `FileProvider` obcej aplikacji; zapis trafia do oryginału; kopia awaryjna i odsyłanie do URI; brak uprawnień do zapisu.
3. Snippety Emmet: wpis w Ustawieniach, grupy, edycja, „Cofnij”, import/eksport (BOM; formaty v1/v2/Emmet; tryby scalania), obrót ekranu, motyw i font.
4. Duże pliki: 1, 5, 20 i 32 MB; komunikat odmowy przy małej pamięci; edycja w `PieceTableEditable` (kursor, zaznaczenie, IME, podpowiedzi, cofanie/ponawianie, wyszukiwanie, zawijanie); numery linii.
5. Zejście do tła i przywracanie po ubiciu procesu dużego dokumentu (plik stanu).
6. Pomiar opóźnień i pamięci: `updateLineCount`/zawijanie wykonują się w O(n) w tle — nie zoptymalizowano; stałe 32 MiB i 16 B/bajt to szacunki.
7. Aktualizacja nad zainstalowanym wydaniem 20260922 (spodziewane odrzucenie z powodu certyfikatu).

Ograniczenia: brak emulatora/urządzenia; testy hosta, kompilacja i dekompilacja nie zastępują tych prób.

# Przegląd zgodności — 2026-12-10

## Testy urządzenia — niewykonane w tym środowisku (zastąpione testami nowszych wydań)

1. Start aplikacji i otwarcie menu: brak pozycji SL4A; menu „Udostępnij/Uruchom” dla pliku lokalnego, HTML i niezapisanego.
2. Skróty klawiszowe: „Uruchom polecenie zewnętrzne” dla zapisanego pliku lokalnego; brak skrótów SL4A w Ustawieniach.
3. Ustawienia → Polecenia zewnętrzne: tytuł kategorii, dodanie/edycja/usunięcie polecenia, uruchomienie z `${file}`, `${name}`, `${path}`.
4. Motywy: lista (siatka tokenów bez ucinania na 320–411 dp), edytor (19 pól), zapis, usunięcie, motyw z poprzedniej wersji.
5. Okno koloru: wysokość okna, przeciąganie płaszczyzny i suwaków, wpisanie koloru CSS, „Wybierz/Anuluj”, wstawianie koloru do tekstu z menu.
6. Kolorowanie: HTML, CSS, JS/TS, Python, Markdown — rozróżnienie KEYWORD1–4, LITERAL1–4, DIGIT, COMMENT1–4.
7. Emmet: rozwijanie (menu, Ctrl+Space) i podpowiedzi w małym i dużym pliku (> 64 Ki przed kursorem), pola Tab/Shift+Tab, własne snippety; brak podpowiedzi w plikach np. Python.
8. Aktualizacja nad zainstalowanym 2026.12.09 (ten sam certyfikat — powinna przejść).

# Przegląd zgodności — 2026-12-11

## Testy urządzenia — niewykonane w tym środowisku (zastąpione testami nowszych wydań)

1. Menu: brak „Uruchom polecenie zewnętrzne”; „Udostępnij” dla zapisanego HTML (wybór udostępnij/podgląd) i innego pliku (od razu udostępnianie); komunikat dla niezapisanego pliku.
2. Ustawienia: brak kategorii „Polecenia zewnętrzne”; skróty klawiszowe bez „Uruchom polecenie zewnętrzne”; pozostałe skróty kategorii (wyślij plik, podgląd) działają.
3. Otwieranie/zapisywanie plików lokalnych i lista ostatnich (zmienione wartości `FileSystem$TYPE`).
4. Instalacja nad 2026.12.10 (ten sam certyfikat); opcjonalnie `adb install --incremental` z plikiem `.idsig`.
5. Punkty z sekcji 2026-12-10, które nadal nie zostały sprawdzone.

# Przegląd zgodności — 2026-12-12

## Testy urządzenia — niewykonane w tym środowisku (zastąpione testami nowszych wydań)

1. Okno koloru (teraz Kotlin): otwarcie z edytora motywu i z edytora tekstu, zwrot koloru, „stary kolor”, wysokość okna, obrót ekranu.
2. Własne motywy: Utwórz; Kopiuj motyw wbudowany… (nazwa z „(kopia)”); edycja z podglądem na żywo i grupami; Przywróć kolory (tylko kopia wbudowanego); Usuń.
3. Eksport (zapis pliku przez SAF) i import (plik z innego urządzenia, plik niepoprawny → komunikat błędu, plik > 64 KB).
4. Motywy utworzone w 2026.12.10/11 ładują się i edytują bez zmian.
5. Emmet: pierwsze rozwinięcie po otwarciu edytora, kolejne szybkie rozwinięcia, rozwinięcie w trakcie pisania (anulowanie), duży plik, zamknięcie aktywności w trakcie rozwijania, obrót ekranu.
6. Ustawienia: „Zarządzaj własnymi motywami” otwiera ekran motywów (bez żadnego dialogu premium).
7. Instalacja nad 2026.12.11 (ten sam certyfikat).
8. Punkty z sekcji 2026-12-10 i 2026-12-11, które nadal nie zostały sprawdzone.

# Przegląd zgodności — 2026-12-13

Nowa zależność: `androidx.webkit` 1.18.0 (+ `androidx.core` 1.1.0), w `classes3.dex` po odchudzeniu R8; `WebViewAssetLoader`
działa na każdym WebView z minSdk 31. SAF: `ACTION_OPEN_DOCUMENT_TREE` + trwałe uprawnienia (API 21+).
ID zasobów przenumerowane – aplikacja nie zapisuje ID zasobów w preferencjach (sprawdzone: tylko `Bundle` stanu), skróty
na ekranie głównym używają `ShortcutIconResource` (nazwa zasobu).

## Testy urządzenia

Punkty 1–11 potwierdzone przez użytkownika na urządzeniu. SAF: folder domowy Termuksa działa; dysku w chmurze
nie było w systemowym selektorze (brak na urządzeniu aplikacji udostępniającej takie foldery), więc ten wariant nie
został sprawdzony. Punkt 12 (zaległe pozycje z 2026-12-10 – 2026-12-12) nie był sprawdzany osobno. Zrzuty ekranów
aplikacji – przy następnym wydaniu.

1. ✅ Instalacja nad 2026.12.12 (ten sam certyfikat); start, otwarcie i zapis pliku lokalnego, lista ostatnich.
2. ✅ Otwórz/Zapisz: lista miejsc (pamięć współdzielona, pamięć aplikacji, foldery SAF, „Dodaj folder…”, ostatnie) z ikonami i etykietami.
3. ✅ SAF (dysk w chmurze niesprawdzony – brak dostawcy na urządzeniu): dodanie folderu (karta SD / dysk w chmurze), otwarcie, edycja, zapis z powrotem, nowy plik i folder, „..”; cofnięcie
   uprawnienia w systemie → komunikat i ponowny wybór; usunięcie folderu w „Pamięć i foldery” (potwierdzenie).
4. ✅ Pamięć aplikacji: zapis i odczyt w `/data/data/com.code.ide`, brak wyjścia ponad katalog, udostępnianie pliku.
5. ✅ „Pamięć i foldery”: stan „Dostęp do wszystkich plików” i przejście do ustawień systemu; powrót odświeża stan.
6. ✅ Bloki kodu: dodanie (Java, Kotlin, smali, „Wszystkie języki”), rozwinięcie Ctrl+Space i z paska, pola i Tab, wcięcia
   (spacje/tabulatory), blok HTML w PHP, import/eksport v3, import pliku v2 z 2026.12.12.
7. ✅ Pasek podpowiedzi: wygląd w jasnym/ciemnym motywie, 320–600 dp, z klawiaturą i bez; ikony ukryj/zamknij, TalkBack (opisy).
8. ✅ Domykanie par: Java, Rust (`'a`), smali, Python (komentarz `#`), HTML.
9. ✅ Pomoc: wszystkie strony, czcionki i ikony, linki wewnętrzne i zewnętrzne (przeglądarka), obrót ekranu, wstecz, link z ekranu snippetów (`#blocks`).
10. ✅ Motywy: potwierdzenie usunięcia, import dużego pliku (> 64 KB → komunikat), eksport z obrotem ekranu w trakcie wyboru pliku.
11. ✅ Menu edytora (pozycje zależne od dawnego warunku `app_name`) wygląda jak w 2026.12.12.
12. Punkty z sekcji 2026-12-10 – 2026-12-12, które nadal nie zostały sprawdzone.

# Przegląd zgodności — 2026-12-15

Bez nowych zależności i uprawnień. Lustra pól kopiowane w `TextWatcher.afterTextChanged` (dozwolona zmiana `Editable`),
z blokadą własnych zmian; każda kopia to osobna zmiana w historii cofania edytora.

## Testy urządzenia

Użytkownik potwierdził na urządzeniu pola lustrzane i pozycję „Pomoc” w menu („pola lustrzane działają, menu też ok”).

1. Blok kodu `<${1:div}>${2}</$1>`: po rozwinięciu zaznaczone `div`; wpisanie `section` zmienia też zamknięcie;
   Backspace w polu, wklejenie tekstu; Tab przechodzi do pola 2, potem na koniec.
2. Snippet Emmet (HTML) `div[title=${1:x}]{${1}}` – lustro w atrybucie i treści; `t*2` (snippet dwa razy) – bez luster.
3. Snippet ze zmienną `m:${v}` = `meta[name=${v} content=${v}]` wybrany z paska po wpisaniu `m:` – pisanie w `v`
   zmienia oba atrybuty; podgląd w edytorze snippetu podświetla lustra.
4. Menu ekranu snippetów: „Pomoc” (krótka pozycja) otwiera stronę pomocy snippetów / bloków kodu.
5. Długie linie: pliki 0,25–2 MB w jednej linii otwierają się bez kolorów (potwierdzone), ale ruch kursora w nich
   zawiesza edytor, a JSON 3,7 MB wysypuje aplikację → limit pliku 1 MB (punkt 6).
6. Potwierdzone przez użytkownika („wszystko działa, limit 1 MB ok”): plik > 1 MB (np. `linia-2MB.json`, JSON 3,7 MB) – odrzucony z komunikatem „Plik jest za duży…
   (… limit 1.0 MB)”, bez awarii; plik ≤ 1 MB (`linia-0.5MB.json`, zwykły kod) otwiera się jak dotąd.
7. Potwierdzone przez użytkownika („dobra, działa”): snippet Emmet HTML o treści `<${1:div}>${2}</$1>` (skrót np. `tg`) – `tg` + Rozwiń daje
   `<div></div>` z zaznaczonym `div`; wpisanie `section` zmienia też zamknięcie, Tab przechodzi do środka;
   podgląd w edytorze snippetu; pomoc „Custom snippets” – nowe zdanie.
8. Przypadki brzegowe – potwierdzone („wszystko git”): cofanie po lustrze (Ctrl+Z), wyjście z pola i powrót,
   `tg+tg` bez luster, plik tuż poniżej 1 MB (edycja, zapis).
9. Zakomentuj/odkomentuj – potwierdzone („wszystko działa”): Ctrl+/ i menu Edycja → „Zakomentuj/odkomentuj” w JS (`//`), CSS (`/* */`),
   HTML (`<!-- -->`), w HTML wewnątrz `<script>` (`//`) i `<style>`; PHP w `<?php` (`//`); kilka linii z różnym
   wcięciem i pustą linią; drugie wywołanie przywraca tekst; cofanie jednym krokiem; plik bez komentarzy (np. tekst)
   – komunikat; ustawienia skrótów: nowa pozycja, zmiana skrótu działa.
10. Para tagów – potwierdzone: w `<div>x</div>` zmiana `div` na `section` w tagu otwierającym zmienia zamykający
   (i odwrotnie); zagnieżdżone `div`; pisanie nowego tagu `<p` wewnątrz `<p>…</p>` nie zmienia `</p>`; `<br>`,
   `<img/>` bez zmian; cofanie (Ctrl+Z) bez dziwnych skoków; wyłączenie „par” w asystencie pisania wyłącza też to;
   snippet `tg` z lustrem nadal działa (bez podwójnej zmiany).
11. Owiń skrótem – potwierdzone; Enter owija raz, nowy skrót Ctrl+K – potwierdzone
   (wcześniej Ctrl+Shift+A – Shift na klawiaturze telefonu robił wcięcie). Zakres: zaznaczone 3 linie → Ctrl+K (albo menu) → `ul>li*` → lista; `div.box`
   wokół bloku; zaznaczenie w środku linii + `strong`; bez zaznaczenia – komunikat; okno pamięta ostatni skrót;
   klawisz Enter w oknie zatwierdza.
12. Składnia – potwierdzone: plik `.rb` z `include Foo` i `$-w`; `.vhd` z `16#FF#`; `.csv` ze średnikami.

# Przegląd zgodności — 2026-12-14

Bez nowych zależności i uprawnień. Styl okien nakładany po `AlertDialog.show()` przez publiczne API
(`getButton`, `findViewById(android.R.id.message)`); systemowy tytuł szukany po identyfikatorze `android:id/alertTitle`
(brak = tytuł bez zmian). Kolor treści `android.R.color.system_neutral2_200` (API 31, zgodne z minSdk 31).

## Testy urządzenia

Użytkownik potwierdził na urządzeniu wygląd nowych okien („okna wyglądają dobrze”). Szczegółowe punkty poniżej
nie były zgłaszane osobno.

1. Zamykanie pliku ze zmianami: tytuł z ikoną nad nim, nazwa pliku w treści, „Nie zapisuj” po lewej w kolorze błędu,
   „Anuluj” i „Zapisz” po prawej w jednym wierszu; każdy przycisk robi to co wcześniej (odrzuć / nic / zapisz i zamknij).
2. Wyjście z niezapisanymi plikami, nadpisanie istniejącego pliku, plik zmieniony przez inną aplikację (Wczytaj ponownie / Ignoruj).
3. Okna bez ikony (wybór kodowania, zmiana składni, skojarzenie składni, błąd zapisu, łączenie): tytuł większy od treści, przyciski bez wersalików.
4. Usuwanie motywu i folderu SAF: „Usuń” w kolorze błędu.
5. Wybór systemu plików: ikona nad tytułem.
6. Wąski ekran / duża czcionka systemowa: przyciski przechodzą do kolumny bez obcinania tekstu.

### Kolorowanie składni — potwierdzone na urządzeniu

Użytkownik potwierdził punkty 7–10 na telefonie; na hoście sprawdzone silnikiem jEdit 5.5 (`syntax/tests`).

7. `.properties`: klucz, `=`, wartość, `\u0105`, `${x}`, kontynuacja `\` w kolejnym wierszu, komentarze `#` i `!`.
8. `.smali` (np. plik z dekompilacji): instrukcje, `.method`/`.end method`, `:cond_0`, `v0`/`p1`, `Ljava/lang/String;`,
   `->`, `<init>`; płynne przewijanie dużego pliku (~10 000 wierszy).
9. Java/Kotlin/C: `1e-3`, `0xFFL`, `1_000` w jednym kolorze; skrypt `.sh`: `$x;` (średnik bez koloru), `$(date)`.
10. XML/HTML: `&amp;`, `&#x105;`; PHP: `// komentarz ?>` – kod HTML po `?>` bez koloru komentarza.

### Emmet i bloki kodu — potwierdzone na urządzeniu

Użytkownik potwierdził punkty 11–12 na telefonie („działa wszystko jak trzeba”), w tym `grid:${cols}x${rows}`
jako snippet Emmet i blok kodu.

11. Snippet `nazwa:sub`: wpisanie `nazwa`, `nazwa:`, `nazwa:s` – na pasku cały czas `nazwa:sub` (na pierwszym miejscu).
12. Snippet `link:${kind}` = `link[as=${kind}]` (HTML): `link:preload` + Ctrl+Spacja i z paska; `link:` z paska – pole
    `kind` do wpisania (Tab); blok kodu `log:${msg}` w dowolnym języku tak samo; podgląd w edytorze snippetu.
