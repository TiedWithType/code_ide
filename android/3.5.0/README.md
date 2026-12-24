# Code IDE 3.5.0

Baza: Release v3.4.0. Zakres: `progress/current.json`.

- **EXT-PATH** – rozszerzenia w `extensions/` (repo, skrypty, adresy w aplikacji); `PluginRepos.move` przenosi zapisane adresy. `plugins/` to podpisana kopia dla 3.3.0 i 3.4.0 na jedno wydanie. Nazwa (CN) certyfikatu dowolna.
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
- **COMPAT** – bez odczytu danych 1.x, indeksu motywu i nazw czcionek z 2.x oraz odwołań sprzed 3.4.0; bez czcionek i składni zaimportowanych w 2.x.

Build testowy `3.5.0_revision-759ef45c`: 592 932 B, SHA-256 `0c964c38fa6bc27618d73ac3a79c7ad12fd174adfd8f1605afcb0afe0349c2e9`; `check_apk.sh` OK, na telefonie: 1–14 ok (poprzednie buildy), 15–27 niesprawdzone.
