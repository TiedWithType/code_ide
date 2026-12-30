# Code IDE 4.8

Baza: Release v4.7.0. Zakres: `progress/previous.json`.

Wydanie 4.8 (`v4.8.0`, commit `e5d4600f`): `Code.IDE.apk` 562 757 B (4.7: 558 661 B), SHA-256 `2844da33de38e28e9a718bb4ea6e5a31a723fb6e27b144a7dfcdc7ae91ae3eca`.

- **Silnik kodu** (`tools/CodeEngine.kt`, skrypt `android/tools/src/bun/engine.ts` w rozszerzeniu Bun 4.8) – jeden proces Buna, zapytania i odpowiedzi JSON po jednym w linii. Sam startuje tylko dla JS i TS przy włączonych podpowiedziach z typów; kończy się po wyjściu z aplikacji, po 5 minutach bez pracy i przy małej ilości pamięci.
- **Podpowiedzi i parametry** (`editor/EditorAssist.kt`) – zastąpiły sondowanie typów przez `bun check` (`tools/Members.kt` usunięty).
- **Jeden pasek podpowiedzi** – bloki, Emmet, słowa i nazwy z typów na jednym pasku przesuwanym w bok (kolejność: `Words.merge`), parametry nad nim; pasek nie zasłania wiersza z kursorem.
- **Rozszerzenia** – wszystkie w wersji 4.8: poprawione tryby składni, czytelne kolory motywów (co najmniej 4,5:1, pilnuje test hosta), skróty bloków i Emmet bez kolizji ze słowami języka (test hosta).
- **Opis, definicja, użycia, zmiana nazwy** (`editor/CodeNav.kt`, `files/FolderResults.kt`).
- **Poprawki** (`editor/EditorProblems.kt`) – „Napraw” na pasku i liście problemów; każda poprawka to jedno cofnięcie.
