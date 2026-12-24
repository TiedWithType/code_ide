# Code IDE 3.5.0

Baza: Release v3.4.0. Zakres: `progress/current.json`.

- **EXT-PATH** – rozszerzenia w `extensions/` (repo, skrypty, adresy w aplikacji); `PluginRepos.move` przenosi zapisane adresy. `plugins/` to podpisana kopia dla 3.3.0 i 3.4.0 na jedno wydanie. Nazwa (CN) certyfikatu dowolna.
- **EXT-SIGN** – `.github/workflows/extensions.yml` podpisuje sekretami `CODE_IDE_KEY` i `CODE_IDE_CERT`; `sign.py` czyta je ze zmiennych środowiskowych.
- **EXT-SIZE** – pole `size` w `files.json`, rozmiar w podglądzie rozszerzenia.
- **EXT-COUNT** – odmiana przy liczbach w `texts.json` (`Texts.plurals`).
- **EXT-LIST, EXT-CARD** – na listach tylko nazwa i opis, reszta w podglądzie; obce repozytorium z „Code IDE” w nazwie widać pod adresem.
- **EXT-FONT** – listy czcionek pokazują wszystkie czcionki rozszerzeń, także używane przez ich motywy (np. Fira Code 500).

Build testowy `3.5.0_revision-9c552839`: 601 180 B, SHA-256 `3cf079f4e64733c3d8a3763fcd8c24171719e4d0ebd8baaa982b0082b69cbf63`; `check_apk.sh` OK, testy na telefonie niewykonane.
