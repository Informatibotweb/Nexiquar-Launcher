# Nexiquar Launcher — Android

[Italiano](#italiano) · [English](#english)

## Italiano

App nativa leggera (~170 KB, niente WebView, niente Gradle, niente pubblicità
o tracciamenti) che installa e aggiorna il gioco fan-made
**Bangboo: Caccia ai Denny** (`app.bangboo.dennyhunt`) dalle release GitHub
`Informatibotweb/Bangboo-Denny-Hunt`. Versione **1.2.0** (versionCode 3),
package `app.nexiquar.launcher`, minSdk 24, targetSdk 35.

Sito del gioco: https://bangboo.netlify.app

### Cosa fa
- Mostra versione installata e ultima disponibile.
- Due edizioni del gioco, stesso package e salvataggi condivisi:
  **TOPPISSIMO** (grafica massima, per flagship) e **Ottimizzata**
  (fluida e leggera, per telefoni come Redmi Note 10 Pro), con card
  «Consigliata per il tuo telefono» in base a modello/RAM.
- Scarica l'edizione scelta come **file unico** (fallback in parti solo per
  vecchie release), con ripresa del download, verifica dimensione e
  SHA-256 dal digest GitHub, poi apre l'installer di Android.
- Pulsante **Gioca**, controllo aggiornamenti a ogni apertura, cambio edizione.

Permessi: `INTERNET` (controllo/download release GitHub) e
`REQUEST_INSTALL_PACKAGES` (installare l'APK del gioco scaricato).

### Build
Requisiti: JDK 17 e Android SDK con build-tools 35.0.0 e platform android-35.
```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./build-launcher-apk.sh          # output in ./out/
./test/run-tests.sh              # test JVM del core
```
Toolchain manuale: aapt2 + javac + d8 + zipalign + apksigner, nessuna
dipendenza esterna. La firma usa `KEYSTORE` se impostata, altrimenti una
`debug.keystore` locale generata al volo (non committarla).

### Licenza
MIT, vedi [LICENSE](LICENSE). Il gioco scaricato è un progetto fan-made
originale, non affiliato a HoYoverse.

## English

Lightweight native app (~170 KB, no WebView, no Gradle, no ads or tracking)
that installs and updates the fan-made game **Bangboo: Caccia ai Denny**
(`app.bangboo.dennyhunt`) from the GitHub releases of
`Informatibotweb/Bangboo-Denny-Hunt`. Version **1.2.0** (versionCode 3),
package `app.nexiquar.launcher`, minSdk 24, targetSdk 35.

Game website: https://bangboo.netlify.app

### What it does
- Shows installed and latest available game version.
- Two game editions, same package and shared saves: **TOPPISSIMO**
  (maximum graphics, for flagships) and **Ottimizzata** (smooth and light,
  for phones like the Redmi Note 10 Pro), with a "Recommended for your
  phone" card based on model/RAM.
- Downloads the chosen edition as a **single file** (split-parts fallback
  only for old releases), with download resume, size and SHA-256
  verification from the GitHub digest, then opens the Android installer.
- **Play** button, update check on every launch, edition switching.

Permissions: `INTERNET` (GitHub release check/download) and
`REQUEST_INSTALL_PACKAGES` (install the downloaded game APK).

### Build
Requirements: JDK 17 and Android SDK with build-tools 35.0.0 and platform
android-35.
```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./build-launcher-apk.sh          # output in ./out/
./test/run-tests.sh              # JVM core tests
```
Manual toolchain: aapt2 + javac + d8 + zipalign + apksigner, no external
dependencies. Signing uses `KEYSTORE` if set, otherwise a locally generated
`debug.keystore` (never commit it).

### License
MIT, see [LICENSE](LICENSE). The downloaded game is an original fan-made
project, not affiliated with HoYoverse.
