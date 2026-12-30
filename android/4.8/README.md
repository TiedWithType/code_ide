# Code IDE 4.8

Baza: Release v4.7.0. Zakres: `progress/current.json`.

- **Silnik kodu** (`tools/CodeEngine.kt`, skrypt `android/tools/src/bun/engine.ts` w rozszerzeniu Bun 2.4.1) – jeden proces Buna, zapytania i odpowiedzi JSON po jednym w linii. Sam startuje tylko dla JS i TS przy włączonych podpowiedziach z typów; kończy się po wyjściu z aplikacji, po 5 minutach bez pracy i przy małej ilości pamięci.
- **Podpowiedzi i parametry** (`editor/EditorAssist.kt`) – zastąpiły sondowanie typów przez `bun check` (`tools/Members.kt` usunięty).
- **Opis, definicja, użycia, zmiana nazwy** (`editor/CodeNav.kt`, `files/FolderResults.kt`).
- **Poprawki** (`editor/EditorProblems.kt`) – „Napraw” na pasku i liście problemów; każda poprawka to jedno cofnięcie.
