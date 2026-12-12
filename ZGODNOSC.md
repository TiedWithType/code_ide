# Zgodność i testy urządzenia

Archiwum (zamknięte, nie wracać): `historia/ZGODNOSC-do-2026.12.15.md`.

## Następne wydanie — do sprawdzenia na telefonie
1. **Niesprawdzone – Emmet w dużym pliku HTML (> 64 KB przed kursorem)**: wewnątrz długiego `<script>` lub komentarza
   `<!--` zaczętego daleko wyżej Ctrl+Spacja nie rozwija i pasek nie podpowiada; w `<style>` działają skróty CSS;
   po zamknięciu `</script>` – normalnie.
2. **Niesprawdzone – wersja**: pomoc (strona główna i „About”) pokazuje 1.0.0 „Inkwell”; instalacja jako aktualizacja 2026.12.15.
3. **Niesprawdzone – przenieś linie**: Ctrl+↑/↓ i menu Edycja na linii i na zaznaczeniu kilku linii; pierwsza linia
   w górę / ostatnia w dół – bez zmian; Ctrl+Z cofa jednym krokiem.
4. **Niesprawdzone – wielkość liter**: Ctrl+U na zaznaczeniu: WIELKIE → małe → Jak W Tytule; bez zaznaczenia – słowo
   przy kursorze; polskie znaki.
5. **Niesprawdzone – sortuj / usuń powtórzone**: Ctrl+P na zaznaczonych liniach i bez zaznaczenia (cały plik);
   drugie Ctrl+P – malejąco; Ctrl+I usuwa powtórzone linie.
6. **Niesprawdzone – owijanie z błędem**: Ctrl+K, skrót np. `ul>>` – okno zostaje, błąd przy polu; poprawny skrót – owija.
7. **Niesprawdzone – tylko do odczytu**: po włączeniu Ctrl+/, Ctrl+K, Ctrl+Spacja, Ctrl+↑/↓, Ctrl+U/P/I nic nie zmieniają.
   Ustawienia skrótów: 5 nowych pozycji.
8. **Niesprawdzone – Nushell**: plik `*.nu` (lub `#!/usr/bin/env nu`) – kolorowanie komentarzy, `$"… ($x) …"`, `r#'…'#`,
   `$zmiennych`, `--flag`, `10kb`/`5sec`, `def`/`let`, `sort-by` jako jedno słowo; „Zmień składnię” zawiera nushell.
9. **Niesprawdzone – nazwa folderu SAF**: Ustawienia → Pamięć i foldery → dotknij folderu (np. Termux „home”) → własna
   nazwa widoczna tam i w Otwórz/Zapisz; puste pole przywraca „home”; ✕ nadal usuwa folder (z potwierdzeniem).
