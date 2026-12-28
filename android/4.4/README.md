# Code IDE 4.4

Baza: Release v4.3.0. Zakres: `progress/current.json`.

- **HTML** – `bun --hot plik.html` (serwer deweloperski Buna, port 3000 albo następny wolny); pierwszy adres z wyjścia (`BunRun.findUrl`) otwiera się w przeglądarce raz, potem przyciskiem „Otwórz stronę”.
- **package.json** – przycisk w nagłówku otwiera skrypty; nic nie startuje bez wyboru: w polu jest `install`, gdy brak `node_modules`, inaczej `run dev`, `run start` albo `run serve` (`BunRun.first`).
- Strona i `package.json` z folderów innych aplikacji (SAF) nie uruchamiają się, bo Bun nie widzi plików obok: komunikat zamiast próby.
- Podgląd HTML z folderów innych aplikacji (SAF) dotąd kończył się błędem; otwiera się kopia w przeglądarce.
- Okno „Uruchom” pokazuje tylko wynik polecenia, które jest w polu.
- Integracja z Termuksem (`RUN_COMMAND`) usunięta z zakresu decyzją właściciela (2026-12-28). Pierwsze wydanie `v4.4.0` (2026-12-26, commit `b263578`), które ją miało, zostało wycofane.
