# Prosto — minimalistyczny launcher na Androida

Własny zamiennik płatnych „minimalistycznych” launcherów. Bez reklam, bez subskrypcji, bez bibliotek
(sam framework Androida + Kotlin), ~kilkaset KB.

## Co umie
- **Ekran główny:** duży zegar (dotknij → budzik), data (dotknij → kalendarz), pogoda, czas przed ekranem,
  jeden widżet i do 10 aplikacji jako sam tekst. Kolejność zmienisz, przytrzymując aplikację i przesuwając ją
  w górę lub w dół; przytrzymanie bez ruchu otwiera jej menu.
- **Lista aplikacji** (przesuń w górę): wyszukiwanie bez polskich znaków („lodz” znajdzie „Łódź”),
  automatyczne otwarcie, gdy pasuje tylko jedna, ukrywanie, zmiana nazw, profil służbowy.
- **Rozpraszacze:** przed oznaczoną aplikacją pojawia się przerwa z odliczaniem (domyślnie 5 s), czasem
  spędzonym w niej dziś i przyciskami „Nie, wracam” / „Otwórz na 10 min”. Z włączoną usługą Prosto działa też,
  gdy aplikację otwierasz z powiadomienia albo z innego miejsca.
- **Gesty:** w dół — powiadomienia, w lewo / w prawo — wybrane aplikacje, dwuklik — blokada ekranu,
  przytrzymanie pustego miejsca — widżet, tapeta, ustawienia.
- **Pogoda:** Open-Meteo, bez klucza API i bez uprawnienia do lokalizacji (miasto wpisujesz w ustawieniach).
- **Tapeta:** systemowa pod spodem (z lekkim przyciemnieniem) albo czarne tło.

- **Aktualizacje:** co 12 h (domyślnie tylko przez Wi-Fi) Prosto sprawdza
  [wydania](https://github.com/owad/prosto-launcher/releases). Tryby: „Instaluj samodzielnie” (Android 12+
  instaluje bez pytania, gdy żaden ekran Prosto nie jest widoczny), „Pobierz i zapytaj” (napis na ekranie
  głównym), „Wyłączone”. Ręcznie: Ustawienia → Aktualizacje → Sprawdź teraz.

## Instalacja
1. Pobierz `prosto.apk` z najnowszego [wydania](https://github.com/owad/prosto-launcher/releases/latest)
   i otwórz na telefonie; zezwól na instalację z tego źródła. Wersja testowa (`app-debug.apk` z artefaktów
   Actions albo z sesji Claude) ma inny podpis i nie aktualizuje się sama — jeśli ją masz, odinstaluj ją raz.
2. Otwórz ikonę **Prosto** → „Ekran główny” → wybierz Prosto. W „Aktualizacje” zezwól na instalowanie
   aktualizacji (zgoda „Instalowanie nieznanych aplikacji” dla Prosto) — bez niej Android będzie pytał.
3. Opcjonalnie „Usługa Prosto” → włącz w ustawieniach dostępności. Na Androidzie 13+ przy aplikacji
   spoza sklepu przełącznik bywa wyszarzony: Informacje o aplikacji → ⋮ → „Zezwól na ustawienia z ograniczeniami”.
4. Opcjonalnie „Czas przed ekranem dziś” → zezwól na dostęp do danych o użyciu.

## Budowanie
```
./gradlew testDebugUnitTest assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
```
Wymaga JDK 17+ i Android SDK (platforma 35).

## Wydania i podpis
- Każdy push uruchamia testy i buduje wersję testową (artefakt `prosto-debug-apk`).
- Push na `main` dodatkowo buduje wersję podpisaną kluczem wydań i publikuje wydanie `v<numer przebiegu>`
  z plikami `prosto.apk` i `version.json` (`versionCode`, `versionName`, `apk`, `sha256`, `notes`).
  `versionCode` = numer przebiegu GitHub Actions, więc rośnie z każdym pushem.
- Klucz jest tylko w sekretach repo (Settings → Secrets and variables → Actions):
  `PROSTO_KEYSTORE_B64` (plik PKCS12 w base64, alias `prosto`) i `PROSTO_KEYSTORE_PASSWORD`.
  Bez nich wydanie jest pomijane z ostrzeżeniem. **Nie zmieniaj klucza** — Android nie zainstaluje
  aktualizacji podpisanej innym kluczem (trzeba by odinstalować aplikację i stracić ustawienia).
- Aplikacja pobiera `https://github.com/owad/prosto-launcher/releases/latest/download/version.json`,
  więc repo musi być publiczne. Sprawdza sumę SHA-256 pobranego APK, a podpis sprawdza Android.

## Struktura
- `HomeActivity` — ekran główny, lista, gesty, widżet, pogoda.
- `PauseActivity` — przerwa przed rozpraszaczem. `Mindful` — decyzja, czy ją pokazać.
- `FocusService` — usługa dostępności (blokada, powiadomienia, przerwa spoza launchera). Dostaje tylko
  zdarzenia zmiany okna (nazwa pakietu), `canRetrieveWindowContent="false"`.
- `SettingsActivity` — ustawienia (ikona „Prosto” w systemie).
- `Updater`, `UpdateJobService`, `UpdateReceiver` — sprawdzanie, pobieranie i instalacja aktualizacji
  (JobScheduler co 12 h, PackageInstaller; na Androidzie 12+ `USER_ACTION_NOT_REQUIRED`).
- `Reorder` — logika przeciągania na ekranie głównym (testy w `app/src/test`).
- `Apps`, `Prefs`, `Weather`, `Usage`, `Http`, `Ui` — pomocnicze.
