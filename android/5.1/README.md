# Code IDE 5.1

Baza: Release v5.0.0. Zakres: `progress/current.json`.

Build testowy z `dc552608`: 566 793 B (5: 570 893 B), SHA-256 `bb2932e104286c8b4af342c19ee65a016c7e8fe67d25bd01ae3b814f07ef6434`.

- **Klawiatura na Androidzie 13 i 14** – ekran edytora ma `adjustResize`, więc dół tekstu i rząd dodatkowych klawiszy nie chowają się pod klawiaturą.
- **Rozszerzenia** – jedno wejście `ExtensionsEngine`; w manifeście motywu flaga `allowEdit` zamiast `canEdit`/`canCopy`; usunięte `canRemove`, `canDisable`, pobieranie plik po pliku i przenoszenie danych sprzed 5; paczki przez zopfli.
- **Otwarte karty** – własny format binarny (`document/TabsFile.kt`) zamiast serializacji Javy. Plik z wersji 5 jest pomijany: po aktualizacji karty otwierają się od nowa.
- **Warstwy** – `util → ui → text, syntax → files, document → theme, fonts, snippets, extension, tools, help, preview, update → browser, settings, editor`; niższa nie zna wyższej (test hosta `Layers`), wyższe dopina `CodeProvider` przy starcie procesu. Pakiety `fs`, `storage`, `compat`, `textops`, `emmet` weszły do pozostałych.
- **Silniki** – `EditorEngine`, `SyntaxEngine`, `ThemeEngine`, `FontsEngine`, `SnippetsEngine`, `EmmetEngine`, `ToolsEngine`, `FilesEngine`, `ExtensionsEngine`, `CodeEngine`.
- **Podział i powtórzenia** – `Dialogs`, `Buttons`, `Fields` z `AppUi`; `MarkdownInline` z `Markdown`; `AssistBar` z `EditorAssist`; praca na plikach przez `FilesEngine.run`, bez interfejsów zwrotnych; `util/Background.kt` (`worker`, `replaceText`).
- **ABI** – bez `x86`.
