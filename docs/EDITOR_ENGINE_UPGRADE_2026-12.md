# Editor Engine Upgrade — 2026.12

## Zakres

Plan obejmuje sześć zmian silnika edytora:

1. Incremental Syntax Highlighting — ponowne kolorowanie wyłącznie zmienionego zakresu i niezbędnego kontekstu.
2. Undo/Redo 2.0 — historia operacji/delty z limitem pamięci i poprawnym grupowaniem edycji.
3. Code Folding — zwijanie bloków na podstawie struktury składniowej, bez modyfikowania tekstu dokumentu.
4. Smart Brackets — domykanie i parowanie nawiasów, cudzysłowów oraz tagów z uwzględnieniem selekcji i kontekstu języka.
5. Safe Save & Recovery — zapis atomowy, odzyskiwanie dokumentu i wykrywanie konfliktów zmian zewnętrznych.
6. Performance Tests — benchmarki i testy regresji dla dużych dokumentów, indeksowania linii, edycji i kolorowania.

## Status tej gałęzi

- [x] Poprawiono typ tokenu deklaracji CSS: nazwa właściwości i dwukropek są `KEYWORD2`, a prawa strona deklaracji jest delegowana do `PROP_VALUE`.
- [x] Uporządkowano tokenizację atrybutów HTML; atrybuty `class`, `data-*`, `aria-*` i typowe atrybuty są rozpoznawane niezależnie od wartości w cudzysłowie.
- [x] Atrybut `style` nadal deleguje zawartość do reguł CSS, a atrybuty `on*` do JavaScript.
- [x] Dodano przypadki regresyjne HTML/CSS w `syntax/tests/cases.xml`.
- [ ] Punkty 1–6 nie są jeszcze zaimplementowane w silniku aplikacji.
- [ ] Nie wykonano kompilacji APK ani testów na urządzeniu.

## Ograniczenie materiału wejściowego

Dostarczony `new_app.zip` jest drzewem po dekompilacji APK: zawiera Smali, zasoby XML i assety. Nie zawiera źródeł Java/Kotlin, plików Gradle, pliku DEX/APK ani kompletnego projektu możliwego do odtworzenia komendą build. Zmiany silnika 1–6 ingerują w cykl życia dokumentu, model edycji, parser i zapis plików. Dopisywanie ich w ciemno do Smali bez odtwarzalnego procesu assemblacji i testów grozi uszkodzeniem aplikacji.

Aby kontynuować implementację 1–6 bez zgadywania, potrzebny jest pełny projekt źródłowy Java/Kotlin wraz z konfiguracją Gradle i zależnościami albo kompletna, odtwarzalna baza do przebudowy APK (w tym bazowy APK i narzędzia wersjonowane w projekcie).

## Weryfikacja składni

Dla dostarczonego drzewa wszystkie 232 pliki trybów XMode przechodzą walidację DTD. Dodatkowo wykonano ukierunkowane próby wyrażeń regularnych dla deklaracji CSS i atrybutów HTML. Pełny test tokenizacji XMode z `EngineRegression` pozostaje do uruchomienia w środowisku repozytorium z wymaganymi zależnościami.
