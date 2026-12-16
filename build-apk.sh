#!/usr/bin/env bash
# Build APK Quranku Sahabat Ibadah tanpa Gradle/Android Studio.
# Butuh JDK 17 + Android SDK build-tools 35 + platform android-35.
# Variabel: JAVA_HOME, ANDROID_HOME (atau ANDROID_SDK_ROOT),
# UNSIGNED=1 untuk APK tanpa tanda tangan (build F-Droid).
set -euo pipefail
APP="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/workspace/tools/android-build/sdk}}"
if [ -z "${JAVA_HOME:-}" ]; then
  JAVA_HOME="$(ls -d "$HOME"/workspace/tools/android-build/jdk-17* 2>/dev/null | head -1 || true)"
fi
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/default-java}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$(ls -d "$SDK"/build-tools/35* 2>/dev/null | sort -V | tail -1)"
JAR="$SDK/platforms/android-35/android.jar"
OUT="$APP/build"
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/res" "$OUT/gen"

"$BT/aapt2" compile --dir "$APP/android/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$JAR" \
  --manifest "$APP/android/AndroidManifest.xml" \
  --java "$OUT/gen" \
  -A "$APP/www" "$OUT/res.zip"

"$JAVA_HOME/bin/javac" -encoding UTF-8 --release 8 -cp "$JAR" \
  -d "$OUT/classes" \
  $(find "$APP/android/src" "$OUT/gen" -name '*.java')

"$BT/d8" --lib "$JAR" --min-api 24 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

APK="$APP/Quranku-Sahabat-Ibadah.apk"
if [ "${UNSIGNED:-0}" = "1" ]; then
  cp "$OUT/aligned.apk" "$APK"
else
  KS="$APP/android/debug.keystore"
  if [ ! -f "$KS" ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storepass android -keypass android \
      -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
      -dname "CN=Android Debug,O=Quranku Sahabat Ibadah,C=ID" >/dev/null 2>&1
  fi
  "$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --out "$APK" "$OUT/aligned.apk"
  "$BT/apksigner" verify --verbose "$APK" | sed -n "1,3p"
fi
"$BT/aapt2" dump badging "$APK" | sed -n "1,5p"
ls -lh "$APK"
