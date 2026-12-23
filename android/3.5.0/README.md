# Code IDE 3.5.0

Baza: Release v3.4.0. Zakres: `progress/current.json`.

- **EXT-PATH** – rozszerzenia w `extensions/` (repo, skrypty, adresy w aplikacji); `PluginRepos.move` przenosi zapisane adresy. `plugins/` to podpisana kopia dla 3.3.0 i 3.4.0 na jedno wydanie. Nazwa (CN) certyfikatu dowolna.
- **EXT-SIGN** – `.github/workflows/extensions.yml` podpisuje sekretami `CODE_IDE_KEY` i `CODE_IDE_CERT`; `sign.py` czyta je ze zmiennych środowiskowych.
- **EXT-SIZE** – pole `size` w `files.json`, rozmiar w podglądzie rozszerzenia.
- **EXT-COUNT** – odmiana przy liczbach w `texts.json` (`Texts.plurals`).
- **EXT-LIST, EXT-CARD** – na listach tylko nazwa i opis, reszta w podglądzie; obce repozytorium z „Code IDE” w nazwie widać pod adresem.
