# CLAUDE.md

- Prosto: minimalistyczny launcher na Androida, napisany od zera jako zamiennik płatnego „Pro Launcher. Productive You.”
  (płatnej wersji Olaunchera). Nie kopiuj kodu Olaunchera (GPL) ani jego nazwy, wyglądu czy grafik.
- Komunikacja, UI i dokumentacja po polsku.
- Bez zależności: sam framework Androida (`android.app.Activity`, widoki, `AlertDialog`) + biblioteka standardowa Kotlina.
  Nie dodawaj AndroidX/Compose bez prośby właściciela.
- minSdk 26, targetSdk/compileSdk 35. Build: `./gradlew assembleDebug` (JDK 17+, Android SDK). W sesjach Claude buduj na
  środowisku „Android launcher (Android SDK)” (dostęp do dl.google.com); GitHub Actions buduje APK przy każdym pushu.
- Usługa dostępności (`FocusService`) dostaje tylko zdarzenia zmiany okna, `canRetrieveWindowContent="false"` — nie rozszerzaj
  jej uprawnień bez prośby.
- Aktualizacje: wydania z CI (push na `main` → `v<GITHUB_RUN_NUMBER>`, `prosto.apk` + `version.json`). Klucz wydań wyłącznie
  w sekretach Actions (`PROSTO_KEYSTORE_B64`, `PROSTO_KEYSTORE_PASSWORD`, alias `prosto`) — nigdy nie commituj klucza ani nie
  zmieniaj go (zepsuje aktualizacje u właściciela). Repo musi być publiczne, bo telefon pobiera wydania bez logowania.
- Push na `main` = nowe wydanie, które telefon właściciela może zainstalować sam. Na `main` trafia tylko kod, który przeszedł
  `./gradlew testDebugUnitTest assembleDebug lintDebug`; większe zmiany najpierw na gałęzi.
