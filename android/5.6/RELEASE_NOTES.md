# Code IDE 5.6 “Hot Metal”

[English](#english) · [Polski](#polski)

## English

- **Files from the terminal** – tap `src/app.ts:12:5` in the output and the file opens at that place. `open app.ts` or `open app.ts:12` opens a file in a tab.
- **Hints for commands** – after an unknown command the terminal shows what to use, for example `bun install` for `npm install`.
- **Saved command history** – ↑ remembers commands after the app closes, separately for each project. A command that starts with a space is not saved.
- **Compare with disk** (**More**) – shows how the tab differs from its file and restores single changes. The question about a file changed by another app has **Compare** too.
- **Move tabs** – press and hold a tab, then drag it to a new place. The order stays after a restart.
- **File icons by type** – the new extension **File Icons** adds colored icons for languages, `node_modules`, `.gitignore`, `package.json` and more, also on the tabs. They grow with the font size of the phone. Without it the app shows its own file and folder icons. Files the editor cannot open are now hidden from the list; the row at the bottom shows them.
- **`bun compile`** and `bun build --compile` work: they turn a script into a program. Start it with `bun ./name`, because Android does not run programs from shared storage directly.
- **One shell** – terminal commands run in the Android shell again. `brush`, added in 5.5, is gone, and the Bun extension downloads 1.95 MB less. The bash syntax that the Android shell lacks no longer works.
- **`sh` and `bash`** typed in the terminal show a short message instead of waiting in the background. Scripts in `package.json` can still use them.
- **Update the Bun and Help extensions** in Settings → Extensions.

## Polski

- **Pliki z terminala** – dotknij `src/app.ts:12:5` w wyniku, a plik otworzy się w tym miejscu. `open app.ts` albo `open app.ts:12` otwiera plik w karcie.
- **Podpowiedzi do poleceń** – po nieznanym poleceniu terminal pokazuje, czego użyć, np. `bun install` zamiast `npm install`.
- **Zapisana historia poleceń** – ↑ pamięta polecenia po zamknięciu aplikacji, osobno dla każdego projektu. Polecenie zaczęte od spacji się nie zapisuje.
- **Porównaj z dyskiem** (**Więcej**) – pokazuje, czym karta różni się od pliku, i przywraca pojedyncze zmiany. Pytanie o plik zmieniony przez inny program też ma **Porównaj**.
- **Przesuwanie kart** – przytrzymaj kartę i przeciągnij ją w nowe miejsce. Kolejność zostaje po ponownym uruchomieniu.
- **Ikony według typu** – nowe rozszerzenie **File Icons** dodaje kolorowe ikony języków, `node_modules`, `.gitignore`, `package.json` i innych, także na kartach. Rosną razem z czcionką telefonu. Bez niego aplikacja pokazuje swoje ikony pliku i folderu. Pliki, których edytor nie otworzy, są teraz ukryte na liście; pokazuje je wiersz na dole.
- **`bun compile`** i `bun build --compile` działają: robią ze skryptu program. Uruchomisz go przez `bun ./nazwa`, bo Android nie uruchamia programów wprost z pamięci współdzielonej.
- **Jedna powłoka** – polecenia terminala znów wykonuje powłoka Androida. Dodany w 5.5 `brush` znika, a rozszerzenie Bun pobiera o 1,95 MB mniej. Składnia basha, której powłoka Androida nie zna, już nie działa.
- **`sh` i `bash`** wpisane w terminalu pokazują krótką informację zamiast czekać w tle. Skrypty z `package.json` nadal mogą ich używać.
- **Zaktualizuj rozszerzenia Bun i Pomoc** w Ustawienia → Rozszerzenia.
