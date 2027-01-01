# Code IDE 5.4

Baza: Release v5.3.0. Zakres: poprawki z audytu jakości 5.3 (`progress/current.json`).

- **Zapis** – `StorageAccess.copy` nadpisuje plik w miejscu tylko wtedy, gdy obok nie da się utworzyć pliku `.part`; brak miejsca przerywa zapis i zostawia oryginał. `FileActions.Save` porównuje datę pliku przed zapisem, `verifyChanges` działa też po powrocie do aplikacji.
- **Stan** – uszkodzone `tabs.dat` i snippety są odkładane obok, a `SnippetEditActivity` i `ThemePreferences` zapisują stan formularza.
- **Składnia** – `ParserRuleSet.resolveImports` pomija zestaw, który jest właśnie rozwijany (import w kółko przez dowolną liczbę zestawów).
- **Wspólne składniki** – `Ui.color`, `Dialogs.working`, `Dialogs.dropdown`, `Https.sha256`, `Chars.get` zastąpiły kopie; kliknięcie w `Screen.row` dostaje swój wiersz.
- **Kod** – bez nieużywanych funkcji i parametrów, zbędnych adnotacji `@JvmStatic`/`@JvmField`/`@JvmOverloads` i ostrzeżeń kompilatora (było 76).
- **XML i manifest** – `tidy_xml` w `apply.py`: `start`/`end`, bez `singleLine` i `fadingEdge`, `exported="false"` i `smallestScreenSize` w ekranach ustawień. `colorPrimaryDark` zostaje: na Androidzie 13 i 14 barwi pasek stanu.

Wydanie 5.4 (`v5.4.0`, commit `f39be0b`): `Code.IDE.apk` 562 638 B (5.3: 554 446 B), SHA-256 `fd8f7b586588b0aa2223939ac7dd397a9fd31ad31906f701800e837420e2bf03`.
