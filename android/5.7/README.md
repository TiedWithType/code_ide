# Code IDE 5.7

Baza: Release v5.6.0. Zakres: terminal i „Uruchom” w Termuksie (`progress/current.json`).

- **Połączenie** – wtyczka Termuksa wymagałaby jego klucza podpisu, więc aplikacja wysyła `com.termux.RUN_COMMAND` (uprawnienie Androida i `allow-external-apps` w Termuksie). Plik ustawień Termuksa zmienia sama, gdy użytkownik raz wskaże jego folder.
- **Most** – `extensions/tools/termux/tools/bridge.sh`: bash łączy się z aplikacją na 127.0.0.1 (losowy port, jednorazowy klucz na standardowym wejściu), `script` daje pty. Drugie połączenie przenosi rozmiar okna, folder powłoki i działający program. Koniec połączenia kończy całą sesję.
- **Emulator** – `patches/java/com/termux`: `terminal-emulator` i `TerminalRenderer` z termux-app v0.118.3 (Apache 2.0), skrócone; `javac` przed Kotlinem.
- **Uprawnienia** – manifest rozszerzenia ma pole `terminal`, przyjmowane tylko z podpisem Code IDE, jak programy.
- **Bun** – sprawdzanie, formatowanie i podpowiedzi nadal przez rozszerzenie Bun.
