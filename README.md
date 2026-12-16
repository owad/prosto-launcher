# Prosto — minimalistyczny launcher na Androida

Własny zamiennik płatnych „minimalistycznych” launcherów. Bez reklam, bez subskrypcji, bez bibliotek
(sam framework Androida + Kotlin), ~kilkaset KB.

## Co umie
- **Ekran główny:** duży zegar (dotknij → budzik), data (dotknij → kalendarz), pogoda, czas przed ekranem,
  jeden widżet i do 10 aplikacji jako sam tekst.
- **Lista aplikacji** (przesuń w górę): wyszukiwanie bez polskich znaków („lodz” znajdzie „Łódź”),
  automatyczne otwarcie, gdy pasuje tylko jedna, ukrywanie, zmiana nazw, profil służbowy.
- **Rozpraszacze:** przed oznaczoną aplikacją pojawia się przerwa z odliczaniem (domyślnie 5 s), czasem
  spędzonym w niej dziś i przyciskami „Nie, wracam” / „Otwórz na 10 min”. Z włączoną usługą Prosto działa też,
  gdy aplikację otwierasz z powiadomienia albo z innego miejsca.
- **Gesty:** w dół — powiadomienia, w lewo / w prawo — wybrane aplikacje, dwuklik — blokada ekranu,
  przytrzymanie pustego miejsca — widżet, tapeta, ustawienia.
- **Pogoda:** Open-Meteo, bez klucza API i bez uprawnienia do lokalizacji (miasto wpisujesz w ustawieniach).
- **Tapeta:** systemowa pod spodem (z lekkim przyciemnieniem) albo czarne tło.

## Instalacja
1. Pobierz `app-debug.apk` (artefakt z GitHub Actions „Build APK” albo z sesji Claude) i otwórz na telefonie;
   zezwól na instalację z tego źródła.
2. Otwórz ikonę **Prosto** → „Ekran główny” → wybierz Prosto.
3. Opcjonalnie „Usługa Prosto” → włącz w ustawieniach dostępności. Na Androidzie 13+ przy aplikacji
   spoza sklepu przełącznik bywa wyszarzony: Informacje o aplikacji → ⋮ → „Zezwól na ustawienia z ograniczeniami”.
4. Opcjonalnie „Czas przed ekranem dziś” → zezwól na dostęp do danych o użyciu.

## Budowanie
```
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
```
Wymaga JDK 17+ i Android SDK (platforma 35). Push na GitHub buduje APK w Actions.

## Struktura
- `HomeActivity` — ekran główny, lista, gesty, widżet, pogoda.
- `PauseActivity` — przerwa przed rozpraszaczem. `Mindful` — decyzja, czy ją pokazać.
- `FocusService` — usługa dostępności (blokada, powiadomienia, przerwa spoza launchera). Dostaje tylko
  zdarzenia zmiany okna (nazwa pakietu), `canRetrieveWindowContent="false"`.
- `SettingsActivity` — ustawienia (ikona „Prosto” w systemie).
- `Apps`, `Prefs`, `Weather`, `Usage`, `Ui` — pomocnicze.
