# Repo F-Droid Nexiquar

Repository F-Droid firmato in `repo/` (index-v1/v2 + APK launcher 1.2.0).
URL atteso dopo GitHub Pages sulla repo Informatibotweb/Nexiquar-Launcher:
https://informatibotweb.github.io/Nexiquar-Launcher/fdroid/repo
Fingerprint chiave repo (SHA256):
34B02D9B56EC2590B28ECA427147DC374D467AD5CE172BAB37C075186B031AA2

Aggiunta in F-Droid: Impostazioni -> Repository -> + -> incolla URL
(il fingerprint viene verificato dall'app).

Rigenerare dopo una nuova versione launcher:
1. copia il nuovo APK in repo/
2. aggiorna metadata/app.nexiquar.launcher.yml e changelog
3. `fdroid update` in questa cartella (config.yml e chiave NON sono nella
   repo pubblica: stanno nel backup privato del proprietario)
