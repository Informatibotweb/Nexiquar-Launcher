#!/bin/bash
# Build Nexiquar Launcher senza Gradle: aapt2 + javac + d8 + zipalign + apksigner
# Requisiti: JDK 17 (JAVA_HOME) e Android SDK (ANDROID_HOME o ANDROID_SDK_ROOT)
# con build-tools 35.0.0 e platforms/android-35.
# Uso: ./build-launcher-apk.sh [cartella-output]
# Firma: se KEYSTORE e' impostata la usa (KEYSTORE_PASS/KEY_PASS, default android),
# altrimenti genera/usa debug.keystore locale (mai committare chiavi private).
set -e
cd "$(dirname "$0")"
: "${JAVA_HOME:?Imposta JAVA_HOME (JDK 17)}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
BT="$SDK/build-tools/35.0.0"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
OUT_DIR="${1:-$PWD/out}"
OUT_APK="$OUT_DIR/Nexiquar-Launcher-Android.apk"
KEYSTORE="${KEYSTORE:-debug.keystore}"

rm -rf build
mkdir -p build/gen build/classes build/dex "$OUT_DIR"

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml --java build/gen build/res.zip
javac -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d build/classes \
  build/gen/app/nexiquar/launcher/R.java $(find src -name "*.java")
"$BT/d8" --lib "$ANDROID_JAR" --min-api 24 --output build/dex \
  $(find build/classes -name "*.class")
python3 - <<'PY'
import zipfile, shutil
shutil.copy('build/unsigned.apk', 'build/with-dex.apk')
with zipfile.ZipFile('build/with-dex.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('build/dex/classes.dex', 'classes.dex')
PY
"$BT/zipalign" -f -p 4 build/with-dex.apk build/aligned.apk

if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Nexiquar,C=IT" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" \
  --ks-pass "pass:${KEYSTORE_PASS:-android}" --key-pass "pass:${KEY_PASS:-android}" \
  --out "$OUT_APK" build/aligned.apk
"$BT/apksigner" verify --verbose "$OUT_APK" | head -4
"$BT/aapt2" dump badging "$OUT_APK" | head -6
echo "APK pronto: $OUT_APK"
