# Code IDE 5.6 “Hot Metal”

[English](#english) · [Polski](#polski)

## English

- **`bun compile`** and `bun build --compile` work: they turn a script into a program. Start it with `bun ./name`, because Android does not run programs from shared storage directly.
- **One shell** – terminal commands run in the Android shell again. `brush`, added in 5.5, is gone, and the Bun extension downloads 1.95 MB less. The bash syntax that the Android shell lacks no longer works.
- **`sh` and `bash`** typed in the terminal show a short message instead of waiting in the background. Scripts in `package.json` can still use them.
- **Update the Bun and Help extensions** in Settings → Extensions.

## Polski

- **`bun compile`** i `bun build --compile` działają: robią ze skryptu program. Uruchomisz go przez `bun ./nazwa`, bo Android nie uruchamia programów wprost z pamięci współdzielonej.
- **Jedna powłoka** – polecenia terminala znów wykonuje powłoka Androida. Dodany w 5.5 `brush` znika, a rozszerzenie Bun pobiera o 1,95 MB mniej. Składnia basha, której powłoka Androida nie zna, już nie działa.
- **`sh` i `bash`** wpisane w terminalu pokazują krótką informację zamiast czekać w tle. Skrypty z `package.json` nadal mogą ich używać.
- **Zaktualizuj rozszerzenia Bun i Pomoc** w Ustawienia → Rozszerzenia.
