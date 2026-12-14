# Richieste di inclusione — testi pronti da incollare

Prerequisiti prima dell'invio:
1. Pubblicare la repo https://github.com/Informatibotweb/Nexiquar-Launcher
   (sorgente + LICENSE MIT + fastlane metadata) e creare il tag `v1.2.0`
   con release GitHub contenente `Nexiquar-Launcher-Android.apk`.
2. F-Droid ufficiale: account GitLab per aprire la RFP su
   https://gitlab.com/fdroid/rfp/-/issues e poi la MR su fdroiddata con
   `metadata/app.nexiquar.launcher.yml` (in questa repo, cartella metadata/).
3. IzzyOnDroid: account Codeberg, richiesta su
   https://codeberg.org/IzzyOnDroid/repo/issues (template "App inclusion"),
   oppure MR aggiungendo i metadata secondo la loro guida. IzzyOnDroid
   prende gli APK dalle release GitHub.

---

## F-Droid RFP (GitLab, in inglese)

Title: `Nexiquar Launcher (app.nexiquar.launcher)`

```
* App name: Nexiquar Launcher
* Package ID: app.nexiquar.launcher
* Source code: https://github.com/Informatibotweb/Nexiquar-Launcher
* License: MIT
* Website: https://bangboo.netlify.app
* Category: Games

Nexiquar Launcher is a tiny native Android app (no WebView, no Gradle, no
ads/tracking, no external dependencies) that installs and updates the
original fan-made game "Bangboo: Caccia ai Denny" from GitHub releases.
It lets the user pick between two game editions (full graphics vs
optimized for weaker phones), downloads a single APK with resume and
SHA-256 verification, and opens the Android installer.

Build: manual toolchain (aapt2 + javac + d8 + zipalign + apksigner) via
./build-launcher-apk.sh, JDK 17 + Android SDK 35. Fastlane metadata
(it-IT, en-US) included in the repo. Proposed fdroiddata metadata is in
metadata/app.nexiquar.launcher.yml in the source repo.

Anti-feature disclosure: the launcher downloads the game APK from GitHub,
so NonFreeNet may apply. The game itself is an original fan-made project
(not affiliated with HoYoverse) and its source is published in the same
GitHub releases. Happy to adjust whatever reviewers require.
```

## IzzyOnDroid (Codeberg, in inglese)

Title: `[App inclusion] Nexiquar Launcher (app.nexiquar.launcher)`

```
* App name: Nexiquar Launcher
* Package ID: app.nexiquar.launcher
* Source code: https://github.com/Informatibotweb/Nexiquar-Launcher
* Releases: https://github.com/Informatibotweb/Nexiquar-Launcher/releases
  (APK asset: Nexiquar-Launcher-Android.apk, tag v1.2.0, versionCode 3)
* License: MIT
* Website: https://bangboo.netlify.app
* Category: Games / Game Tools

Tiny native launcher (no ads, no tracking, no dependencies) that installs
and updates the fan-made game Bangboo: Caccia ai Denny from GitHub
releases, with edition choice (full/optimized), download resume and
SHA-256 verification. Fastlane metadata (it-IT, en-US) in the repo.

Note: it downloads the game APK from GitHub (possible NonFreeNet
anti-feature, disclosed). The game is an original fan-made project, not
affiliated with HoYoverse.
```
