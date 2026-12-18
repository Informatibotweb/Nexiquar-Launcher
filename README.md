# Nexiquar Launcher — Android

App nativa leggera (~160 KB, niente WebView, niente Gradle) che installa e
aggiorna **Nexibot: Caccia alle Orbite** (`app.bangboo.dennyhunt`) dalle release
GitHub `Informatibotweb/Nexibot-Caccia-alle-Orbite`, così il gioco può crescere in
grafica e peso senza problemi di upload. Versione launcher **1.4.3**
(versionCode 10): solo Nexibot, con
auto-aggiornamento del launcher stesso dalle release
`Informatibotweb/Nexiquar-Launcher`.

## Due edizioni del gioco

Stesso package e stessa versione, asset diversi nella stessa release:

| Edizione | Per chi | Asset nella release |
|---|---|---|
| **TOPPISSIMO** | flagship come Samsung S25: grafica massima | `Nexibot-Caccia-alle-Orbite.apk` (file unico, preferito); solo come fallback le parti `Nexibot-Caccia-alle-Orbite.apk.partNN` |
| **Ottimizzata** | telefoni come Redmi Note 10 Pro: fluida e leggera | `Nexibot-Caccia-alle-Orbite-Ottimizzata.apk` (file unico, preferito); solo come fallback le parti `Nexibot-Caccia-alle-Orbite-Ottimizzata.apk.partNN` |

La selezione degli asset è **esatta per edizione** (nome intero ancorato,
mai per prefisso): le due edizioni, il launcher stesso e i pacchetti
desktop non vengono mai confusi. Per ogni edizione vince sempre l'APK
**singolo** (`Nexibot-Caccia-alle-Orbite.apk` / `Nexibot-Caccia-alle-Orbite-Ottimizzata.apk`),
anche se nella stessa release ci sono anche le parti. Le parti `.partNN`
sono solo un **fallback** per eventuali release divise:
devono partire da `part00` ed essere consecutive, altrimenti il launcher
segnala l'edizione incompleta e suggerisce l'altra.

## Come funziona per l'utente
1. Scarica una volta sola `Nexiquar-Launcher-Android.apk` e installalo
   (Android chiederà di consentire l'installazione dal browser/file manager).
2. Apri il launcher: mostra versione installata e ultima disponibile, e le
   due card edizione con dimensione totale del download. La card adatta al
   telefono è marcata **«Consigliata per il tuo telefono»** e preselezionata
   alla prima apertura; la scelta viene ricordata.
3. Tocca **Installa** / **Aggiorna**: scarica l'edizione scelta come APK
   singolo e la verifica (dimensione + SHA-256 dal digest GitHub). Solo se
   il file singolo manca usa il fallback in parti e le ricompatta da solo.
   Se l'edizione scelta non è nella release, lo dice e suggerisce l'altra.
4. Si apre l'installer di Android (la prima volta può chiedere di consentire
   l'installazione da Nexiquar Launcher: il launcher spiega e apre le impostazioni).
5. Pulsante **Gioca** per avviare il gioco; a ogni apertura ricontrolla gli aggiornamenti.
6. **Cambia edizione** (dopo l'installazione): scarica e reinstalla l'altra
   edizione. Salvataggi e progressi restano, perché il pacchetto è lo stesso.
   Se il gioco era già installato e l'edizione è sconosciuta, il launcher lo
   segnala senza bloccare **Gioca**: la scelta vale per aggiornamenti e
   reinstallazioni.

Download con barra di avanzamento, velocità, annullamento, ripresa con Range
dopo interruzioni di rete e tentativi automatici. Prima dell'installazione
verifica che l'APK scaricato (o ricompattato, nel fallback in parti) sia
davvero il gioco e della versione attesa.

## Raccomandazione automatica

Funzione pura `Edition.recommend(ramBytes, manufacturer, model, sdkInt)`
(core testabile su JVM). Legge RAM totale (`ActivityManager.MemoryInfo`),
`Build.MANUFACTURER`/`Build.MODEL` e SDK:

- modello noto di fascia media (Redmi Note, Galaxy A/M/F e codici `SM-A…`,
  Pixel serie "a", Moto G/E, Poco M/X, …) → **Ottimizzata**, anche con 8 GB;
- Android datato (SDK < 29) → **Ottimizzata**;
- RAM sotto soglia (≈ telefoni da 6 GB o meno; la soglia è 7 GiB perché
  `totalMem` riporta ~7,3–7,7 GiB su un telefono venduto come 8 GB) →
  **Ottimizzata**;
- flagship noto (Galaxy S/Z e codici `SM-S…`, Pixel non-"a", Poco F, …) con
  RAM adeguata o ignota → **TOPPISSIMO**;
- in dubbio decide la RAM: ≥ soglia (≈ 8 GB commerciali) → **TOPPISSIMO**,
  sotto → **Ottimizzata**.

L'utente può sempre scegliere l'altra edizione toccando la card.

## Build
```bash
./build-launcher-apk.sh            # output in ~/workspace/your_files/
./build-launcher-apk.sh /tmp/out   # output personalizzato
```
Toolchain manuale come il gioco: aapt2 + javac + d8 + zipalign + apksigner
(JDK 17 e Android SDK in `~/tools`). Firma con la stessa chiave debug del
gioco (`../android-manual/debug.keystore`) per aggiornamenti coerenti.
Package `app.nexiquar.launcher`, minSdk 24, targetSdk 35.

## Test
```bash
./test/run-tests.sh [path-release-json-reale]
```
Test JVM del core (parser JSON, selezione asset **file unico preferito con
fallback parti per entrambe le edizioni**: singolo+parti coesistenti, solo
parti, singolo dell'altra edizione mai confuso, asset misti inclusi launcher
e pacchetti desktop, parti incomplete/duplicate, edizione assente, confronto
versioni, euristica di
raccomandazione, download+ricompattazione con redirect/Range/taglio
simulati, verifica SHA-256). Passando il JSON reale di
`api.github.com/repos/Informatibotweb/Nexibot-Caccia-alle-Orbite/releases/latest`
verifica anche la release vera (e segnala se l'Ottimizzata è presente).

## Struttura
- `src/app/nexiquar/launcher/MainActivity.java` — UI nativa italiana, branding Nexiquar, card edizione
- `src/app/nexiquar/launcher/ApkFileProvider.java` — espone l'APK all'installer
- `src/app/nexiquar/launcher/core/` — logica pura Java testabile su JVM
  (`MiniJson`, `Edition`, `Release`, `Downloader`)
