# Code IDE 5.2

Baza: Release v5.1.0. Zakres: `progress/previous.json`.

Wydanie 5.2 (`v5.2.0`, commit `375c1adc`): `Code.IDE.apk` 570 830 B (5.1: 574 926 B), SHA-256 `814a27f40dcf4c1f1f84991b0a7bf2c5893648dcb33e27e345512092ce5afb72`.

- **Składnia** – `sign.py compile_xml` pomija wartości domyślne i właściwości, których aplikacja nie czyta, i układa słowa kluczowe A–Z; `alike` wybiera kolejność plików według faktycznej kompresji. Format `CIDM`/`CIDP` bez zmian, więc paczki czyta też 5.1.
- **Czcionki** – `GoogleFonts.SUBSET` i `sign.py --slim-fonts` bez greki i cyrylicy; Nerd Fonts Pack ma przycięte pliki zamiast pobierania pełnych z ikonami.
- **Ikony** – `assets/icons.psv`: linie o grubości 16 na siatce 240 zamiast konturów na siatce 960; `Icons.SCALE` = 0,92, pole ikony bez zmian.
