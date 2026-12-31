# Code IDE 5.1

Baza: Release v5.0.0. Zakres: `progress/current.json`.

Build testowy z `ac03a95b`: 570 889 B (5: 570 893 B), SHA-256 `99d031d5c5bf5b5c6253b6e453d59f842016bc4fa6978c74531792c22f94e589`.

- **Klawiatura na Androidzie 13 i 14** – ekran edytora ma `adjustResize`, więc dół tekstu i rząd dodatkowych klawiszy nie chowają się pod klawiaturą.
- **Rozszerzenia** – jedno wejście `ExtensionsEngine`; w manifeście motywu flaga `allowEdit` zamiast `canEdit`/`canCopy`; usunięte `canRemove`, `canDisable`, pobieranie plik po pliku i przenoszenie danych sprzed 5; paczki przez zopfli.
- **Otwarte karty** – własny format binarny (`document/TabsFile.kt`) zamiast serializacji Javy. Plik z wersji 5 jest pomijany: po aktualizacji karty otwierają się od nowa.
- **Warstwy** – `util → ui → text, syntax → files, document → theme, fonts, snippets, extension, tools, help, preview, update → browser, settings, editor`; niższa nie zna wyższej (test hosta `Layers`), wyższe dopina `CodeProvider` przy starcie procesu. Pakiety `fs`, `storage`, `compat`, `textops`, `emmet` weszły do pozostałych.
- **Silniki** – `EditorEngine`, `SyntaxEngine`, `ThemeEngine`, `FontsEngine`, `SnippetsEngine`, `EmmetEngine`, `ToolsEngine`, `FilesEngine`, `ExtensionsEngine`, `CodeEngine`.
- **Podział i powtórzenia** – `Dialogs`, `Buttons`, `Fields` z `AppUi`; `MarkdownInline` z `Markdown`; `AssistBar` z `EditorAssist`; praca na plikach przez `FilesEngine.run`, bez interfejsów zwrotnych; `util/Background.kt` (`worker`, `replaceText`).
- **Zwijanie kodu i przyklejony nagłówek** – bloki z samych wcięć (`text/Blocks.kt`, wcięcia w `LineIndex`), więc w każdym języku i bez pracy w tle; `editor/CodeFolds.kt` rysuje strzałki, „⋯ N” i nagłówek w jednym wierszu, zwinięte linie mają 0 wierszy w `LineRows`.
- **ABI** – bez `x86`.
