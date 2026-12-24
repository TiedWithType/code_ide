# Code IDE 3.6.0

Baza: Release v3.5.0. Zakres: `progress/current.json`.

- **EXT-OLD** – bez `plugins/` i bez dawnego zapisu manifestu (mapy, listy plików); manifest rozszerzenia już zainstalowanego jest raz przepisywany (`ExtensionStore.modern`).
- **NOTICE-QUEUE** – `ui/NoticeQueue.kt`: podobne komunikaty łączą się w jeden z licznikiem, różne czekają (najwyżej 4); widoczny ustępuje po 1,5 s, z przyciskiem po 6 s.
- **CATALOG-AUTHOR** – w szczegółach repozytorium „Autor” zamiast „Podpis autora”.
- **THEME-RESTORE** – „Przywróć kolory” na liście obok „Zapisz”.
- **THEME-COUNT** – grupa „Twoje motywy” bez liczby.
- **THEME-FLAGS** – `canEdit` i `canCopy` w pliku motywu (`ThemeJson.Data`, `Theme.canEdit/canCopy`); motyw z rozszerzenia i wbudowany domyślnie tylko do kopiowania. Kolory zmienione wcześniej przechodzą do motywów własnych (`ThemeIO.keepEdits`). Dawne `readonly` w motywie = obie flagi `false`. Pliki motywów zmienione ręcznie są czytane od razu (`ThemeJson.stamp`), a plik z błędem JSON jest pokazany z numerem linii (`ThemeJson.read`).
- **EXT-NAMES** – klasy `Plugin*` i pakiet `plugin` → `Extension*`, `extension`. Bez zmian: nazwy zapisane na telefonie i w repozytoriach
  (`files/plugins`, `plugin:<id>/…`, klucze ustawień, `"plugins"` w `files.json`, klucze napisów).
- **THEME-MOVE** – 9 motywów wbudowanych w Theme Collection 1.3, w aplikacji 5; wybór wraca po instalacji (`Extensions.movedTheme`).
