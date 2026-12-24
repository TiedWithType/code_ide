# Code IDE 4

Baza: Release v3.5.0. Zakres: `progress/previous.json`.

- **EXT-OLD** – bez `plugins/` i bez dawnego zapisu manifestu (mapy, listy plików); manifest rozszerzenia już zainstalowanego jest raz przepisywany (`ExtensionStore.modern`).
- **NOTICE-QUEUE** – `ui/NoticeQueue.kt`: podobne komunikaty łączą się w jeden z licznikiem, różne czekają (najwyżej 4); widoczny ustępuje po 1,5 s, z przyciskiem po 6 s.
- **NOTICE-TIME** – pasek pozostałego czasu (`Notice.TimeBar`, `NoticeQueue.fraction`); po zamknięciu ekranu karta trwa na poprzednim przez resztę czasu, bez wysuwania od nowa (`NoticeQueue.resumed`).
- **SYNC-SPIN** – ikona odświeżania w przeglądarce rozszerzeń obraca się podczas pobierania.
- **VER-4** – numer bez zer na końcu; tag i `versionName` w opisie wydania mają trzy liczby (`apply.py --tag`), bo aplikacja do 3.5.0 innych nie przyjmuje.
- **CATALOG-AUTHOR** – w szczegółach repozytorium „Autor” zamiast „Podpis autora”.
- **THEME-RESTORE** – „Przywróć kolory” na liście obok „Zapisz”.
- **THEME-COUNT** – grupa „Twoje motywy” bez liczby.
- **THEME-FLAGS** – `canEdit` i `canCopy` w pliku motywu (`ThemeJson.Data`, `Theme.canEdit/canCopy`); motyw z rozszerzenia i wbudowany domyślnie tylko do kopiowania. Kolory zmienione wcześniej przechodzą do motywów własnych (`ThemeIO.keepEdits`). Dawne `readonly` w motywie = obie flagi `false`. Pliki motywów zmienione ręcznie są czytane od razu (`ThemeJson.stamp`), a plik z błędem JSON jest pokazany z numerem linii (`ThemeJson.read`).
- **EXT-NAMES, EXT-PATHS** – wszystko z nazwą `plugin` (klasy, pakiet, napisy, zasoby, `files/plugins`, `plugin:<id>/…`, klucze ustawień) → `extension`.
  Dane z 3.5.0 przenosi raz `Extensions.migrate` (start `FileShare`, przed resztą aplikacji); odwołania w plikach motywów czyta `Extensions.current`.
  `files.json` ma tę samą listę jako `extensions` i `plugins`: 3.5.0 zna tylko drugą. Drugą można usunąć, gdy 3.5.0 przestanie być wspierana.
- **CONFIG** – `patches/config.json`: adres repozytorium, nazwy plików i folderów. `apply.py --config` zapisuje z niego `util/Config.kt`; budowanie i testy sprawdzają zgodność (także z `extensions/sign.py`).
- **RES-SLIM** – 61 ikon w `icons.bin` (`assets/icons.psv`, `ui/Icons.kt`), pomoc w `help.bin` (`help/AssetPages.kt`, bez `androidx.webkit`), kod bez klasy `R` i bibliotek, jeden układ okna edytora,
  bez nieużywanych układów, stylów i napisów, ikona launchera z dwóch linii, motyw `AppTheme`, manifest bez uprawnień i wpisów dla Androida < 12.
- **SDK** – minSdk 33, targetSdk 37 (`build.sh`), kompilacja z `android-37`; bez gałęzi dla Androida 12. Ze zmian Androida 17 dla targetSdk 37 (nowa kolejka komunikatów bez refleksji,
  niezmienne pola `static final`, jawność certyfikatów TLS, sieć lokalna) żadna nie wymagała zmiany w kodzie.
- **EXT-SORT** – `extension/ExtensionSort.kt`: kolejność na liście zainstalowanych i w przeglądarce (w grupach), wybór pamiętany osobno (`extensionSort`, `catalogSort`).
- **EMMET-BUN** – `emmet.js` buduje Bun 1.5.x (`android/emmet/build.mjs`) zamiast esbuild; testy i narzędzia jako moduły ESM.
- **KEY-ROW** – dodatkowe klawisze we własnym widoku (`ui/KeyRow.kt`) zamiast przestarzałego `KeyboardView`; bez 17 plików zasobów i bez kart wariantów po przytrzymaniu.
- **ASSIST-UI** – podpowiedzi Emmet w kartach jak reszta aplikacji, chowane razem z klawiaturą.
- **EOL-OPT** – bez ustawienia „Końce linii”; plik zachowuje swoje, nowy dostaje LF.
- **SAVE-TIDY** – „Porządkuj przy zapisie” (`textops/SaveTidy.kt`): bez białych znaków na końcach linii, nowa linia na końcu pliku; jeden krok cofania.
- **ICON-NAMES** – ikony bez przedrostka `ic_` (poza `ic_launcher`, od którego zależą przypięte skróty), jeden × (`close`), „Ukryj” w podpowiedziach z ikoną `snooze`.
- **ICON-SET** – wszystkie ikony z jednego zestawu (Material Symbols Outlined 400), 24 dp i ta sama grubość kreski; bez powtórzeń i nieużywanych.
- **API-AUDIT** – uprawnienie `UPDATE_PACKAGES_WITHOUT_USER_ACTION` (bez niego tryb „Automatycznie” i tak pyta), ustawienia przez `Prefs.of` zamiast `android.preference`,
  podgląd motywu i odświeżanie list bez `scaledDensity` (od Androida 14 skala czcionki nie jest liniowa).
- **THEME-MOVE** – 9 motywów wbudowanych w Theme Collection 1.3, w aplikacji 5; wybór wraca po instalacji (`Extensions.movedTheme`).

Release v4.0.0 (commit fb7a5da): `Code.IDE.apk` 529 803 B (3.5.0: 592 988 B), SHA-256 `cee607472cd72a22002e5d298dd4d476deb10c17fa5551f520dc01f6f5b34f06`; `check_apk.sh` i `verify_release.sh` OK, na telefonie 1–42 ok (buildy testowe). Niesprawdzone: UPD-AUTO (dopiero z 4 na następną wersję).
