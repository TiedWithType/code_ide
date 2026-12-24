# Code IDE 3.5.0

Baza: Release v3.4.0. Zakres: `progress/current.json`.

- **EXT-PATH** – rozszerzenia w `extensions/` (repo, skrypty, adresy w aplikacji); repozytoria dodane w 3.3.0 i 3.4.0 zachowują zapisany adres. `plugins/` to podpisana kopia dla 3.3.0 i 3.4.0 na jedno wydanie. Nazwa (CN) certyfikatu dowolna.
- **EXT-SIGN** – `.github/workflows/extensions.yml` podpisuje sekretami `CODE_IDE_KEY` i `CODE_IDE_CERT`; `sign.py` czyta je ze zmiennych środowiskowych.
- **EXT-SIZE** – pole `size` w `files.json`, rozmiar w podglądzie rozszerzenia.
- **EXT-COUNT** – odmiana przy liczbach w `texts.json` (`Texts.plurals`).
- **EXT-LIST, EXT-CARD** – na listach tylko nazwa i opis, reszta w podglądzie; obce repozytorium z „Code IDE” w nazwie widać pod adresem.
- **EXT-FONT** – listy czcionek pokazują wszystkie czcionki rozszerzeń, także używane przez ich motywy (np. Fira Code 500).
- **EXT-MANIFEST2** – manifest rozszerzenia: listy `{ "name", "source" }`, czcionki `@google/…` i `@nerdfonts/…`, własna czcionka motywu `font` (poza listami czcionek); dawny zapis nadal czytany.
- **EXT-FLAGS** – flagi rozszerzenia w jednym miejscu (`PluginStore.Flags`), otwarte ekrany odświeżane po każdej zmianie (`Plugins.watch`).
- **FONT-PICK** – wspólne okno wyboru czcionki, nazwy alfabetycznie (`settings/FontPicker.kt`).
- **NOTICE** – jedno powiadomienie `ui/Notice.kt` w kolorze kart zamiast toastów, własnego toastu i paska „got it”; szerokość treści, wysuwane z dołu.
- **CLOSE** – „Zamknięto plik …” po zamknięciu karty; przycisk zamykania nieaktywny, gdy edytor jest pusty.
- **HELP** – własny `style.css` pomocy (odstępy, skróty jako lista), treść zgodna z aplikacją, nawigacja także w Licenses.
- **COLORS** – `colors.xml`: klawisze neutral2_800 / accent1_700, `text_secondary` accent2_200, warianty klawiszy neutral1_700.
- **KEYS** – dodatkowe klawisze: rogi 8 dp, wysokość 40 dp niezależna od obrotu, odstępy, warianty w karcie (`apply.py extra_keys`); przewijanie nie wciska klawiszy, `1×` podaje liczbę usuniętych linii, `Ctrl+Tab` = następna karta.
- **TABS** – karta podkreślona kolorem wiodącym; na pasku najwyżej cztery karty, dalsze na liście `+n`, wybrana z niej zajmuje ostatnie miejsce (kolejność dokumentów bez zmian). Liczba kart: Ustawienia → Edytor → Widok → „Kompaktowa lista plików” (0 = wszystkie na pasku).
- **FOLDERS** – w „Pamięć i foldery” kilka folderów innych aplikacji w jednym rozwijanym wierszu (`FileSystemChooser.group`).
- **TARGET36** – targetSdk 36, tabela niżej. Pole edytora mierzone jak dotąd (`target_sdk` w `apply.py`).
- **CLEANUP** – `build.yml` buduje tylko wydania (bez jednorazowego klucza), usunięte dwa stare plany z `.claude/supervisor/`.
- **COMPAT** – bez odczytu danych 1.x, indeksu motywu i nazw czcionek z 2.x oraz odwołań sprzed 3.4.0; bez czcionek i składni zaimportowanych w 2.x.

## targetSdk 36: położenie widoków

Od targetSdk 35 Android 15+ rysuje okno pod paskami systemu i pomija ich kolory. Odstępy dodaje `AppUi.fitBars` (paski, wcięcie ekranu, klawiatura); na Androidzie 12–14 nic się nie zmienia. Układ sprawdzony w źródłach Androida 16, na telefonie: `DEVICE_TESTS.psv`.

| Miejsce | Pasek stanu | Pasek nawigacji i klawiatura | Zmiana względem 34 |
|---|---|---|---|
| Edytor | nagłówek ma odstęp od góry, jego tło sięga pod pasek | margines pod edytorem, widać tło motywu | brak przesunięć |
| Ekrany ustawień, pliki, podgląd | pasek tytułu odsuwa system, tło sięga pod pasek | odstęp pod treścią, widać tło ekranu | brak przesunięć |
| Pomoc | odstęp nad stroną | odstęp pod stroną, tło Pomocy | paski w kolorze Pomocy |
| Poziomo, wcięcie ekranu | – | odstęp z boku, tło ekranu albo nagłówka | brak czarnego pasa |
| Powiadomienie | – | nad paskiem, klawiaturą i dodatkowymi klawiszami | brak przesunięć |
| Okna, menu „Więcej”, listy rozwijane | bez zmian | bez zmian | brak |

Release v3.5.0 (commit a7431c4): `Code.IDE.apk` 592 988 B (3.4.0: 597 084 B), SHA-256 `87decd5dfb66e49694a28ff123467fd88246be8069ebfcb365eb529f7392f3ac`; `check_apk.sh` i `verify_release.sh` OK, na telefonie 1–45 ok (buildy testowe).
