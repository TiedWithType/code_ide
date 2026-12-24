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

Build testowy `3.5.0_revision-d178cbed`: 601 180 B, SHA-256 `e4f9b992e52d20d8502743afe9f78853ed92e455a4e291d9261decbee51247ee`; `check_apk.sh` OK, testy na telefonie 1–8 ok.
