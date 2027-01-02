# Code IDE 5.7

Baza: Release v5.6.0. Zakres: audyt jakościowy po 5.6 (aplikacja i rozszerzenie Bun), minifikacja skryptów Buna, własna kompresja paczek rozszerzeń (`progress/current.json`).

- **Kompresja paczek** – `extensions/pack.c` (pakuje `sign.py`) i `ContextPack.kt` (rozpakowuje aplikacja) to ten sam model na liczbach całkowitych: konteksty 1–4 i 6 bajtów, słowo z poprzednim, dwa bajty ze słowem oraz najdłuższe powtórzenie, trzy miksery, dwie korekty i kodowanie arytmetyczne. Bloki do 2 MB, po dwa naraz, ok. 30 MB pamięci na blok. Nagłówek `CIDC` z rozmiarami i CRC-32.
- **Kiedy** – tylko dla rozszerzeń z `minApp` od 5.7; reszta i obce repozytoria zostają przy zlib, który aplikacja nadal czyta. `sign.py` po spakowaniu rozpakowuje i porównuje dane. Zasoby czytane przy starcie i `classes.dex` bez zmian (zlib).
- **Skrypty Buna** – `android/tools/typescript.mjs`: z `ts.js` znikają śledzenie, pomiary i teksty asercji, a nazwy właściwości są skrócone (`short`, `quiet`, `dense`); ok. 6400 odpowiedzi starego i nowego silnika porównane, różnią się tylko miejsca w wewnętrznych bibliotekach.

| Paczka | 5.6 | 5.7 |
|---|---:|---:|
| Bun | 848 622 B | 558 212 B |
| Base Syntax | 135 321 B | 100 408 B |
| Nerd Fonts Pack | 154 276 B | 135 561 B |
| Extra Syntax | 88 960 B | 69 835 B |
| Emmet | 31 896 B | 27 327 B |
| Help | 25 337 B | 20 684 B |
| File Icons | 13 335 B | 11 307 B |

- **Audyt** – poprawki opisane w `RELEASE_NOTES.md`; poza tym: `BunTool` synchronizowany, przeciąganie kart bez palca na ekranie, etykiety TalkBack w porównaniu, usunięta nieużywana właściwość. Martwych funkcji brak (R8 `-printusage`), `kotlinc -Wextra`: 4 ostrzeżenia, wszystkie fałszywe (zmienne lokalne w `init` i `lazy`).

APK testowe z `fa5d6ea4`: 587 273 B (5.6: 583 118 B, +4 155 B – głównie dekoder), SHA-256 `eb74e91c273ea68cab1c5b1903b2b0922365080b07560bcd7431f58db5a2f35c`, `check_apk.sh` wszystko OK.
