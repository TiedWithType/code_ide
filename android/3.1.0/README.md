# Code IDE 3.1.0 “Typecase”

Baza: Release v3.0.0. Zakres: `progress/current.json`. Build testowy: SHA-256 `f4eb7fe9a1263533294afca8b276ea6146096012b1d0e866c722f33a10364c09` (`check_apk.sh` OK; na urządzeniu niesprawdzony, `DEVICE_TESTS.psv` 1–10).

- **HELP-VER** – numer i nazwa kodowa w pomocy zawsze z `VERSION` i `CODENAME` (`help_version` w `apply.py`); 3.0.0 pokazywało na stronie głównej “Quill”. `check_apk.sh` porównuje oba w gotowym APK.
- **MD-VIEW** – jeden pełny ekran (`PreviewActivity`) dla podglądu `.md` i opisu zmian; opis zmian ma na dole „OK” (zainstalowana wersja) albo „Aktualizuj” (nowa). Wyjście bez aktualizacji zastępuje dawne „Odrzuć”. Okno `ReleaseNotes.kt` usunięte.
- Konwerter Markdown napisany od nowa blokowo: cytaty i listy dowolnie zagnieżdżone, numer startowy, `_kursywa_`, `++wstawienie++`, `==wyróżnienie==`, indeksy, odnośniki `[id]`, przypisy, listy definicji, skróty, ramki `> [!NOTE]` i `:::`, `:emoji:`, kod w kolorach motywu edytora. Bez zmian zostają `(c)`, `--`, cudzysłowy i `:-)`; obrazy z sieci to linki (podgląd nie łączy się z siecią).
- **PREVIEW2** – podgląd JSON (też JSONC/JSON5) jako zwijane drzewo w kolorach edytora, błąd składni z wierszem i kolumną; CSV/TSV jako tabela z przyklejonym nagłówkiem, separator wykrywany. Limity: 20 000 wartości JSON, 1000 wierszy CSV (reszta: „Pokazano x z y”).
- **INDENT1** – wcięcie z ustawień obowiązuje wszędzie: „Ilość spacji” przyjmuje 1–9 (od 2.0.0 wartość 1 była podnoszona do 2), a wklejany tekst, bloki kodu i surowe snippety HTML dostają wcięcia z ustawień (`textops/Indents.kt`, `reindent` w Emmecie). Formatowanie JSON też używa ustawienia zamiast stałych 2 spacji. Wklejanie nie zmienia wcięć w text, Markdown, Makefile, patch, reST, AsciiDoc i CSV; w YAML nie wstawia tabulatorów.
