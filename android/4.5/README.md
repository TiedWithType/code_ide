# Code IDE 4.5

Baza: Release v4.4.0. Zakres: `progress/current.json`.

- **Części aplikacji** (`extension/AppParts.kt`, pole `parts` manifestu): Emmet (`emmet.js`) i Pomoc są plikami rozszerzeń Emmet i Help. Instalują się tylko z podpisanego spisu Code IDE, czytane są tylko z rozszerzenia o stałym id i z wersją `api` znaną aplikacji; nowsza część nie zastąpi działającej. W `files.json` mają osobną listę `parts`, więc 4.4 ich nie pokazuje.
- **Emmet** – most czyta skrypt przy pierwszym użyciu i po zmianie rozszerzeń; ta sama treść = ten sam silnik. Bez rozszerzenia klawisz Emmet i „Zawiń skrótem” pokazują powiadomienie z przyciskiem „Pobierz”, bloki kodu działają dalej.
- **Pomoc** – bez rozszerzenia krótki ekran: co zawiera, „Pobierz”, adres projektu i licencje.
- **Snippet Library 2.1** ma tylko bloki kodu; snippety Emmet są w Emmet Snippets (`requires`: Emmet).
- **Motywy i czcionki** – w APK zostaje Tokyo Night; zapisane wybory przechodzą na te same elementy w Theme Collection, Google Fonts Pack i Nerd Fonts Pack.
- **Bun 2.2** ma swoje skrypty (`launcher.sh`, `preload.js`, `x.js`), dotąd w APK.
- **Okno startowe** (`extension/Welcome.kt`) – raz, także po aktualizacji.
- **Build testowy** czyta spis rozszerzeń z gałęzi, z której powstał (`assets/branch` dopisuje `build.sh`); wydanie czyta `main`.

Build testowy `b48737fd`: 534 078 B (4.4: 620 504 B, −14%), SHA-256 `1ad2e5a1226222e6a9394b27280dd3b053f5c4a692e37b3a58100c38b3272d6f`; `check_apk.sh` bez błędów.
