# BUF2 – pełne kopie tekstu, pamięć i czas otwierania 1/10/50 MB

Legenda: [K] = wynika wprost z kodu (kotlin/smali, file:line); [E] = szacunek z kodu; [?] = do sprawdzenia.
**Brak jakiegokolwiek pomiaru na urządzeniu.** Wszystkie liczby pamięci/czasu to [E].
Założenia: plik ASCII/UTF-8, N znaków = rozmiar w bajtach; kopia = 2·N B (UTF-16, char[]). ART może trzymać
String Latin-1 jako 1 B/znak (compressed strings) [?] – wtedy kopie typu String są o połowę mniejsze.
Smali: /tmp/claude-0/s/715896375477/scratchpad/fp/smali_classes2/com/code/ide/compat/ (dalej `compat/`).

## 0. Kluczowe: progi i co naprawdę da się otworzyć
- [K] `LargeFileGuard.HARD_CAP` = 1 MiB bajtów (LargeFileGuard.kt:16), `check()` odrzuca `length > HARD_CAP` (:70-71).
  **Pliki 10 MB i 50 MB nie otwierają się wcale** (TooBigException + Toast). Kolumny 10/50 MB poniżej są hipotetyczne
  (na wypadek podniesienia limitu w BUF3).
- [K] `FACTOR = 16` (:14): wymagane wolne `16·length` bajtów sterty (:72-76). Dla 1 MiB = 16 MiB = 8 kopii UTF-16.
  Dla 10 MB = 160 MB, 50 MB = 800 MB – na typowym urządzeniu (limit sterty 256-512 MB [?]) 50 MB odpadłoby na tym teście.
- [K] `PieceTableFactory.THRESHOLD` = 262144 znaków (PieceTableFactory.kt:22): poniżej – `SpannableStringBuilder`,
  od 256 Ki – `PieceTableEditable`. Komentarz sam mówi: „do potwierdzenia pomiarem” (BACKLOG AUD1-11).
- [K] `PieceTable.SPILL_THRESHOLD` = 0x10000 = 64 Ki znaków (PieceTable.smali:23, writeObject): tekst >64 Ki idzie do pliku spill, nie do tabs.dat.
- [K] `PieceTable.MAX_PIECES` = 0x800 (smali:21) – po przekroczeniu planowana kompakcja (`scheduleCompactionLocked`, :1201).
- [K] `UNDO_BUDGET` = 4 MiB (Document.kt:330), `undoLevel` domyślnie 100.

## 1. Tabela etapów (kopie w ścieżce otwarcia + edycji)
Pamięć = tylko ta kopia (2·N B): 1 MB = 2 MB, 10 MB = 20 MB, 50 MB = 100 MB (kopia = „k”). [E] dla liczb, [K] dla liczby kopii.

| Etap | Kopii | Pamięć 1 / 10 / 50 MB (na kopię) | Uwagi |
|---|---|---|---|
| 1. `LargeFileGuard.readSequence` → `ChunkedCharSequence` (LargeFileGuard.kt:36-65) | 1 trwała | 2 / 20 / 100 MB | [K] czytanie `reader.read(buf[8192])`, pętla po znaku `out.append(c)` (:48-58), chunk 0x2000 znaków (`ChunkedCharSequence$Builder` CHUNK_SIZE). CR/CRLF→LF w locie, bez dodatkowej kopii. Przy błędzie UTF-8 (`strict`) **cały odczyt powtarza się** w Cp125x (Document.kt:131-137) – czas x2, pamięć bez zmian (stara sekwencja do GC). |
| 2. `PieceTable.of(chunked)` → `set(CharSequence)` | 0 | 0 | [K] `ChunkedCharSequence.copyOf` ma `instance-of` i zwraca ten sam obiekt (ChunkedCharSequence.smali:130 – wczesny return). `original` = współdzielony Chunked. Dla `String` (`Document.setText`, Document.kt:160) `copyOf` robi kopię znak po znaku (+1). |
| 3. `Document.getText()` (Document.kt:158) → `PieceTable.toString()` | +1 String (cache) + 1 przejściowa | 2 / 20 / 100 MB (+ przejściowy StringBuilder(total) = kolejne 2 / 20 / 100) | [K] `toString` buduje `StringBuilder(total)` ze wszystkich kawałków i `.toString()` (PieceTable.smali:2558+); wynik zostaje w `cache` aż do kolejnej mutacji. Szczyt chwilowy = 2 kopie. Wywoływane przy: `EditorController.update` (EditorController.kt:143), `EditorChanges.apply` w catch (:34), FileActions.kt:279 i :287 (**dwa pełne `getText()` + porównanie `!=` na pełnych Stringach przy każdej synchronizacji**), `EditorLook.kt:100` (`d.getText().length` – pełna kopia tylko po długość; jest `textLength()`). |
| 4. `TextView.setText(String)` → `Editable.Factory` → `PieceTableEditable(source)` | +1 trwała (≥256 Ki zn.) | 2 / 20 / 100 MB | [K] `PieceTableEditable(CharSequence)` → `PieceTable.set(String)` → `ChunkedCharSequence.copyOf(String)` – pętla `charAt`+`append(char)` (PieceTable.smali:2203+, ChunkedCharSequence.smali:130-178). <256 Ki: `SpannableStringBuilder` +1 (z luką GapBuffer ≈ +0-25%). String z kroku 3 po tej operacji jest już tylko cache’em dokumentu. |
| 5. Layout (`DynamicLayout`/`StaticLayout`) | 0 pełnych; kopie fragmentów (`getChars`) | wg `numberLines` (int[] ~ 4-8 B/linię + blok na linię) | [E] nie kopiuje całości, ale przy zawijaniu (`textWrap`) mierzy cały tekst; główny koszt czasowy, nie pamięciowy [?]. |
| 6. `LineIndex.of(...)` – **3 niezależne budowy**: (a) `ObservableEditText.updateFastLineCount` (ObservableEditText.kt:114-121) w każdym `onMeasure` (:105-110); (b) `Document.syntaxHighlight` (Document.kt:303-307) przy zmianie `indexedText`/długości; (c) `EditorHighlight.visible` przy `textWrap` (EditorHighlight.kt:64) | 0 kopii tekstu; int[] ~ 4 B × liczba linii (+ kopie przy podwajaniu tablicy, LineIndex.build) | ≈ 0,1 / 1 / 5 MB na indeks (ok. 40 zn./linię) [E] | [K] `build` iteruje `charAt(i)` po całym tekście (LineIndex.smali:53-120); na `PieceTableEditable` każdy `charAt` jest `synchronized` (PieceTable.smali:1661). Czas [E]: 20-50 ns/znak → ≈ 20-50 ms / 0,2-0,5 s / 1-2,5 s na budowę. (a) idzie po całym tekście **na każdym pomiarze, czyli przy każdej edycji** [K: wywołanie w onMeasure; E: częstość]. |
| 7. Highlighter (`Highlighter.run`, `SyntaxHighlightSpan`) | 0 | spany: ~ 40-80 B/span [E]; ok. 50-150 tys. spanów dla 1 MB kodu → 5-10 MB | [K] spany na `editor.text` w zakresie widocznych linii ± `highlightSize` (EditorHighlight.visible → d.syntaxHighlight); nie na całym pliku. Realny koszt zależy od `highlightSize` [?]. |
| 8. Zapis stanu: `StateIo.write` → `writeObject(tabs.dat)` | +1-2 przejściowe | 2-4 / 20-40 / 100-200 MB szczytu | [K] `PieceTable.writeObject` (PieceTable.smali:1305+): `toString()` (cache lub +1 po edycji, +builder), przy >64 Ki zn. `getBytes("UTF-8")` (+N B jako byte[]) i zapis do `state/spill_<nanoTime>_<hash>.txt`. tabs.dat zawiera tylko ścieżkę + długość. Szczyt ≈ builder + String + byte[] = ~2,5 kopii. |
| 9. `StateIo.write` → `valid(file)` → `readOne` poprzedniego tabs.dat (StateIo.kt:85-89) | +? przejściowe | do 2-3 kopii [?] | [K] przed rotacją backupu ponownie deserializuje stary plik, jeśli `committed` nie zgadza się ze stampem; `PieceTable.readObject` ma `readSpill` (smali:955, :1036) → String ze spilla. [?] czy odczyt jest leniwy; jeśli nie – każdy zapis stanu może odczytać pełny spill. Sprawdzić `readObject`. |
| 10. Zapis pliku (`Document.save` → `DocumentStreamWriter.write`, Document.kt:150-160) | 0 [?] | – | Atomowy zapis temp+fsync+rename (DocumentIo.kt:96+); `DocumentStreamWriter` nieczytany w tym zadaniu [?] (51 linii; sprawdzić, czy idzie po chunkach, czy przez `toString()`). |
| 11. Undo (`Change`: `oldText`/`newText` Stringi) | do 4 MiB | ≤ 4 MiB (limit) | [K] UNDO_BUDGET; operacje „zamień wszystko” na dużym pliku zmieszczą się w budżecie albo zostaną przycięte. |

### Podsumowanie pamięci (stan ustalony po otwarciu, ≥256 Ki zn.)
Trwałe kopie [K]: (1) `Document.text.original` (Chunked), (2) `PieceTableEditable` w polu (osobny Chunked), (3) String `cache` dokumentu po `getText()` (puszczany dopiero po mutacji).
→ 3 kopie = 6·N B: **6 / 60 / 300 MB** [E] (przy Latin-1 w Stringu mniej o ~N B).
Szczyt przy otwieraniu (krok 3-4: getText builder+String, potem setText kopiuje) ≈ 1 + 2 + 1 = 4 kopie = **8 / 80 / 400 MB** [E].
Szczyt przy zapisie stanu po edycji: 3 trwałe + builder + String + byte[] ≈ 5,5 kopii = **~11 / 110 / 550 MB** [E].
Dla 1 MiB: szczyt ≈ 11 MB < 16 MiB wymaganych przez FACTOR – margines jest, ale tylko dla 1 MiB.
Dla 10/50 MB: nawet gdyby limit 1 MiB zdjąć, `FACTOR=16` (=8 kopii) jest za mały dla szczytu przy zapisie (~5,5 kopii + indeksy + spany + reszta aplikacji) na słabszych urządzeniach [E].

## 2. Złożoność operacji
- Wstawianie/usuwanie w `PieceTable` [K, smali]: tekst dopisywany do `added` (`StringBuilder.append`, amortyzowane O(1)); tablice kawałków `src/start/len` wstawiane przez `Grow.insert` (O(P) arraycopy, P ≤ 2048 → O(1) względem N); `findPiece` z cache (`cacheIdx/cacheOff`) – w praktyce O(1)-O(log P) [E]; po przekroczeniu `MAX_PIECES` kompakcja (O(N) w tle [?]). Wszystkie metody `synchronized`.
- `PieceTable.toString()`: O(N) i unieważniany przy każdej mutacji (nowy `cache` = pełna kopia) – **każde `getText()` po edycji kosztuje O(N) pamięci i czasu**.
- `Document.textChanged` (Document.kt:223-248): `applyEdit` + `LineIndex.updated` (przyrostowo, O(linie) przez arraycopy) – poprawne. **Ale** ten przyrostowy indeks omija `ObservableEditText.updateFastLineCount`, który i tak robi pełne `LineIndex.of(text)` na każdy `onMeasure` – przyrost jest zmarnowany (osobny indeks).
- `LineIndex.build`: O(N) z `charAt` przez interfejs `CharSequence` + `synchronized` (patrz wyżej).
- Czas otwarcia [E, bez pomiaru] dla 1 MiB ≈ czytanie+dekodowanie 20-60 ms + pętla `append(char)` 10-30 ms + `getText` 5-15 ms + `setText` kopiowanie 10-30 ms + `LineIndex` x2-3 40-150 ms + layout/highlight (dominujące, nieznane) – razem rząd 0,2-0,5 s przed layoutem. Dla 10 MB ≈ 10x, 50 MB ≈ 50x (liniowo) plus GC [E].

## 3. Wąskie gardła (kolejność wpływu)
1. `ObservableEditText.kt:114-121` (`updateFastLineCount` wołane z `onMeasure` :105-110) – pełny skan `LineIndex.of(text)` z `synchronized charAt` przy każdym pomiarze/edycji. [K wywołanie; E koszt]
2. `Document.kt:158` + `EditorController.kt:143`, `FileActions.kt:279/287` – pełny `getText()` (O(N) + cache String) tam, gdzie wystarczy `textLength()`/porównanie wersji; `FileActions.kt:287` robi drugi pełny String i porównanie. `EditorLook.kt:100` – tylko długość.
3. Trzy równoległe budowy `LineIndex` dla tego samego tekstu (ObservableEditText.kt:114, Document.kt:305, EditorHighlight.kt:64). Przy `textWrap` (c) dodatkowo pętla po wszystkich liniach z `e.getLineNumber(offset)` (EditorHighlight.kt:66-71) – O(linie) wywołań layoutu na każdą widoczną zmianę.
4. Duplikacja tekstu: Document.text (Chunked) + PieceTableEditable (Chunked) + `cache` String = 3 pełne kopie (kroki 1/3/4). `PieceTable.set(String)` kopiuje znak po znaku zamiast przejąć chunki.
5. `PieceTable.writeObject` (smali:1305+) – `toString()` + `getBytes` + plik spill przy każdym zapisie stanu; nazwa pliku z `nanoTime` → nowy plik N bajtów przy każdym zapisie, sprzątanie dopiero po 7 dniach (PieceTableFactory.kt:46-47) [K]. Czy poprzedni spill tego samego dokumentu jest kasowany – [?] (nie widać w writeObject). Ryzyko: dysk rośnie o N B na zapis.
6. `StateIo.valid` (StateIo.kt:85-89) – ponowna deserializacja starego tabs.dat przed zapisem (patrz krok 9) [?].
7. `LargeFileGuard.readSequence` (:48-58) – pętla `append(char)` po znaku zamiast blokowego kopiowania (`append(buf, off, len)`); przy wykryciu nie-UTF-8 pełne drugie czytanie (Document.kt:131-137).
8. `FACTOR=16` / `HARD_CAP=1 MiB` – limit sztywny, niezależny od liczby faktycznych kopii; nie uwzględnia 3 trwałych + przejściowych.
9. `PieceTableFactory.THRESHOLD=256 Ki` – bez pomiaru (komentarz w kodzie); `SpannableStringBuilder` poniżej progu też kopiuje całość przy `setText`.

## 4. Rekomendacje dla BUF3 (kolejność wpływu)
1. Pierwszy krok: **pomiar na urządzeniu** (czas `load`, `setText`, `onMeasure`, `LineIndex.of`; `Debug.getNativeHeapAllocatedSize`/`Runtime` przed i po; logi `materializations` już istnieją w `PieceTable`). Bez tego liczby wyżej to tylko szacunki.
2. Usunąć pełny `LineIndex.of` z `onMeasure`: utrzymywać `numberLines/numberCols` przyrostowo (z `Document.lineIndex.updated`/TextWatcher) albo cache’ować po (`text`, `mutationVersion`); jedna współdzielona instancja `LineIndex` dla ObservableEditText, Document i EditorHighlight.
3. Zastąpić `getText()` tam, gdzie nie trzeba Stringa: `textLength()` (EditorLook.kt:100), porównanie przez wersję/`mutationVersion` zamiast `getText() != saved` (FileActions.kt:279/287); `EditorController.update` – przekazać `CharSequence` (Chunked/PieceTable snapshot) zamiast Stringa; wtedy kroki 3-4 znikają (−1 trwała, −1 przejściowa kopia).
4. Współdzielić chunki między `Document.text` a `PieceTableEditable` (kopia-przy-zapisie / `ImmutableSnapshot`, który już jest w `PieceTable$ImmutableSnapshot`) – z 3 do 1-2 trwałych kopii.
5. `readSequence`: blokowe `append(buf, 0, n)` + przeniesienie konwersji CR/CRLF na kopiowanie fragmentów; brak powtórnego pełnego czytania (próba strict UTF-8 na pierwszych blokach, ew. wykrywanie przed pełnym czytaniem).
6. Zapis stanu: strumieniowo z chunków (bez `toString`/`getBytes`), ponowne użycie spilla gdy `mutationVersion` bez zmian, kasowanie poprzedniego spilla dokumentu; zweryfikować `valid()`/`readObject` pod kątem pełnej deserializacji.
7. Dopiero po 1-6: zrewidować `HARD_CAP`/`FACTOR` (np. FACTOR wyprowadzony z liczby faktycznych kopii) i `THRESHOLD=256 Ki`; 10/50 MB realnie wymagają trybu „tylko do odczytu/bez podświetlania i bez numeracji linii” (progi na podświetlanie i zawijanie), nie tylko podniesienia limitu.
8. Test hostowy: `PieceTable`/`LineIndex` na syntetycznym 1/10/50 MB (czas `of`, `toString`, `updated`) – da pierwsze twarde liczby bez telefonu (host JVM ≠ ART, ale pokaże złożoność). Punkt w `DEVICE_TESTS.psv` dla każdej zmiany widocznej dla użytkownika.

## 5. Niezweryfikowane
- `DocumentStreamWriter.write` (czy strumieniuje), `PieceTable.readObject/readSpill` (leniwość), kasowanie starych spilli, `Highlighter.run` (zakres i liczba spanów), kompakcja `scheduleCompactionLocked` (koszt), rzeczywista częstość `onMeasure`, kompresja Stringów w ART, limit sterty urządzeń, `ChunkedCharSequence.Builder.build()` (czy kopiuje listę chunków).
