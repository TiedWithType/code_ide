# Code IDE 2.4.0 „Quill” (baza: Release 2.3.0) – w toku

MINOR serii 2.x. Zmiany po tagu `v2.3.0` leżą tu (stan wydania 2.3.0: tag `v2.3.0`, katalog `android/2.3.0`). Plan: `progress/current.json`.

## Budowanie
```sh
sh android/2.4.0/build.sh BAZA_2.3.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.3.0
sh tools/check_apk.sh OUT.apk android/2.4.0 BAZA_2.3.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.3.0.apk
```
`build.sh BAZA - - OUT.apk` – bez podpisu (CI: build bez sekretów, podpis `apksigner` w osobnym kroku); baza musi mieć SHA-256 `PREV_SHA256` z `apply.py`.

## Zmiany
- **UPD2**: wersja testowa tego samego numeru jest nadpisywana wydaniem – `UpdateInfo.offer` (ten sam `versionCode`, SHA-256 zainstalowanego APK ≠ SHA-256 wydania; skrót liczony w tle tylko przy tej samej wersji, błąd odczytu = brak oferty); `Updater.verify` przepuszcza tę samą wersję tylko dla innego pliku. Test hosta `UpdateInfo`.
- **TAG2**: edycja par tagów HTML/XML – drugi kursor w tagu do pary (`ObservableEditText.setMirrorCaret`, `TagRename.moved`, liczony z opóźnieniem 100 ms, pliki ≤ 400 tys. znaków); zmiany obu tagów mają wspólny numer grupy (`Change.group`, `UndoGroups`), `Document.undo/redo` cofają i ponawiają całą grupę (zwracają listę zmian, `EditorChanges` stosuje je kolejno). Test hosta `TagUndo`; pomoc `editor.html#tags`.
- **TAG2b** (po teście na telefonie): drugi kursor z `textCursorDrawable` (wygląd jak kursor systemowy), miganie w fazie kursora systemowego (reset przy ruchu i zmianie tekstu), przesuwany razem z tekstem w `onTextChanged`, przeliczany od razu (pliki ≤ 100 tys. znaków) i po skopiowaniu zmiany do tagu do pary.
- **TAG2c**: drugi kursor rysowany jak kursor systemowy przy `textCursorDrawable="@null"` – linia hairline (STROKE, grubość 0 = 1 px) w kolorze tekstu, x = getPrimaryHorizontal − 0,5.
- **EMM-PREV**: podgląd skrótu Emmet ze zmienną jako nazwą elementu, gdy treść nie jest skrótem Emmet (np. HTML), nie pokazuje nazwy roboczej `cideqpreview` – ostrzeżenie „brak rozwinięcia” (`EmmetSnippetEditActivity`).
- **EMM-HELP**: ekran edycji bloku nie ma przycisku „Wcięcie”; pomoc wyrażeń opisuje, że treść to skrót Emmet (nie gotowy HTML), jak zapisywać zmienne `<nazwa>` w skrócie i w treści, pola `${1:x}`, `${0}` i `\$`; nowe ostrzeżenie `snip_lint_key_only_var` dla skrótu będącego samą zmienną.
- **FMT2**: eksport z ekranu Emmet zapisuje `"format": "emmet-snippets"` (tylko skróty Emmet), z ekranu bloków `"format": "code-blocks"` (tylko bloki); import `code-blocks` domyślnie czyta wpisy jako bloki; stary `code-ide-emmet-snippets` (oba rodzaje) nadal się importuje. Pakiet startowy zaktualizowany.
- **BTN1**: wspólne style przycisków `AppUi.styleButton` (główny wypełniony akcentem, destrukcyjny na czerwonym tle, pozostałe z ramką) w oknach, edycji skrótu/bloku, pasku importu i edytorze motywu.
- **BTN1d**: paski przycisków bez wyrównania do linii bazowej (`isBaselineAligned = false`) – „Usuń” w edycji skrótu nie jest już niżej; `\$` w opisie wyrażeń poprawnie ucieczony w zasobach.
- **FONTS1**: „Własne czcionki” to osobny ekran (strona `fonts` w `Preferences`) na wzór „Własnych trybów składni”: wiersz dodawania, lista zainstalowanych, dotknięcie = usunięcie z potwierdzeniem; zamiast okna z dwiema pozycjami.
- **TFONT1**: czcionka w edytorze motywu wg hierarchii (`ThemeFonts`): czcionki motywu „(motyw)”, „Własne czcionki” (bez czcionek należących do motywów), „Przywróć domyślną (czcionka edytora)” = znacznik `@editor` na początku listy `fonts` (czcionki motywu zostają); bez dołączania pliku czcionki (tylko JSON/ZIP). Czcionki z paczki ZIP należą do motywu (`themeFonts.<id>`), usunięcie motywu usuwa je i pobrane czcionki Google, jeśli nie używa ich inny motyw ani edytor (DM Mono/Space Mono zostają). Pasek przycisków edytora motywu w stylu Material 3; „Zarządzaj czcionkami” → „Własne czcionki”. Test hosta `ThemeFonts`.
- **AUD4**: audyt 2.4.0 (code-auditor) i poprawki: łańcuch czcionek Google po błędzie, callbacki czcionek bez martwej aktywności/karty, `.part` sprzątany, pomoc bez kanału Daily, `emulator-smoke.yml` tylko ręcznie; `TagRename` ze słabymi odwołaniami (wyciek przez `WeakHashMap`), kopia tekstu w `TagRename` używana ponownie do zmiany tekstu, drugi kursor odświeżany co 500 ms, updater z ręczną obsługą przekierowań (https + dozwolony host przed połączeniem) i pełną ścieżką assetu (`v<SemVer>/Code.IDE.apk`). Martwego kodu nie znaleziono (kandydaci tylko do zawężenia widoczności).
- **SNIP-MERGE**: import na ekranie skrótów Emmet / bloków kodu dotyczy tylko wpisów tego rodzaju (`SnippetData.merge/diff(…, kind)`): „Zastąp wszystko” nie kasuje drugiego rodzaju, a skrót zajęty przez wpis innego rodzaju jest pomijany zamiast nadpisany. Test hosta `SnippetMerge`.
- **LONG2**: linie > 10 000 znaków (zminifikowany kod) kolorowane w widocznym fragmencie ± 3000 znaków (najwyżej 3000 spanów, linie do 2 mln znaków; `LongLines.window`, `Highlighter.focusFrom/To` z układu edytora, ponowne kolorowanie przy przewijaniu w bok); kontekst kolejnych linii bez zmian. Testy hosta w `LongLines`.
- **SYN2b**: ręcznie wybrany tryb składni (także własny) zapisuje się z kartą (`Document.forcedMode`) i przeżywa restart – wcześniej po restarcie wracało zgadywanie; preferencja `syntax.<rozszerzenie>` wskazująca usunięty tryb jest pomijana; budżet czasu regexów własnego trybu tylko dla linii > 200 znaków i 300 ms (krótka linia nie traci kolorów przez pauzę GC).
- **GFONT1**: czcionki Google w motywach – wpis `fonts` `google:<Rodzina>[:<grubość 100–900>[:italic]]` (`GoogleFonts.parse`, plik `files/gfonts/<rodzina>[-<waga>[i]].ttf`, zapytanie `name=…&weight=…[&italic=1]`). Kolejność: czcionki Google z listy → czcionka lokalna → czcionka z ustawień edytora (`FontUtils.themeTypeface`); niepobrana jest pobierana w tle (komunikat, bez ponawiania po błędzie w tym procesie), po pobraniu edytor i karta motywu stosują ją ponownie. Starsze wersje pomijają nieznane wpisy `google:`. Test hosta `GoogleFonts`.

## Build testowy
(brak)

## Build testowy

- `Code.IDE-2.4.0-a9106e79-test.apk` (z bazy v2.3.0 `6be0a9b8…15de`): SHA-256 `a9106e790bd67eb6f1969f3f18876a7135907ce9ddb4bb9c886fdf06d2610040`, 971,2 KB (+8 KB); `check_apk`: wszystko OK (silnik składni identyczny z 2.3.0, serializacja kart zgodna – dodane pola `Change.group`, `Document.forcedMode`). Testy na telefonie: `DEVICE_TESTS.psv` 1–6, niewykonane.
- `Code.IDE-2.4.0-3d3930ad-test.apk` (po teście: TAG2b, TFONT1): SHA-256 `3d3930ad47a7eafe9f6e3d4dc3c254a3e4a727edd4dabb9b87a2d26d6bed3a32`; `check_apk`: wszystko OK. Testy na telefonie: 3–6 ok (poprzedni build), 1, 2, 7–9 niewykonane.
- `Code.IDE-2.4.0-31efaffb-kursor.apk` (TAG2c): SHA-256 `31efaffbea1ea559612ee4a786030899b45f7852ee684311a0cb452cf4ba4410`; `check_apk`: wszystko OK. Testy na telefonie: 3–9 ok, 2 (grubość kursora) i 1 niewykonane.
- `Code.IDE-2.4.0-47fc061c-emmet.apk` (EMM-PREV): SHA-256 `47fc061c980681e3673c8901a7f4b3df67d76ef289f7fd95822a046eccb31a9a`; `check_apk`: wszystko OK. Punkt 1 (aktualizacja do tej samej wersji) przeniesiony do 2.5.0 – da się go sprawdzić dopiero po opublikowaniu.
- `Code.IDE-2.4.0-3090cc7f-ui.apk` (EMM-HELP, FMT2, BTN1): SHA-256 `3090cc7fb14383cf8c3c636c4442996159564baa02c98c9e6808de01ad55ea27`; check_apk OK, testy hosta 1249 OK.
- `Code.IDE-2.4.0-e6ce5d40-ui.apk` (BTN1b: przyciski jak „Utwórz” w oknie plików – promień 8 dp, pogrubione, 48 dp, większe odstępy): SHA-256 `e6ce5d40daf93ec3be5a35c69c9a6d51e4e661d2982957d934e92a0c0016f368`; check_apk OK.
- `Code.IDE-2.4.0-cadcd4d1-ui.apk` (BTN1c: powrót do kształtu 20 dp / 40 dp, bez pogrubienia i pionowych marginesów; zostaje odstęp poziomy 6 dp): SHA-256 `cadcd4d167a9ae84ac3a4c2e2d51524d01cd3ebbd299f3915c980fbc94d360bc`; check_apk OK.
- `Code.IDE-2.4.0-a3edb296-fonts.apk` (BTN1d, FONTS1): SHA-256 `a3edb296bde3be2d39e79b7ea6935e896d7fe2f46f60b1b55c46b91b08e0dd35`; check_apk OK.
