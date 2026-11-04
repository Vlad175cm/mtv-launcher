#!/usr/bin/env bash
# Minimal APK build: aapt2 -> javac -> d8 -> zipalign -> apksigner
set -euo pipefail

export JAVA_HOME=${JAVA_HOME:-$HOME/.local/opt/jdk-21}
PATH="$JAVA_HOME/bin:$PATH"

SDK=${ANDROID_SDK:-$HOME/android-sdk}
BT="$SDK/build-tools/35.0.0"
PLAT="$SDK/platforms/android-28/android.jar"
ROOT=$(cd "$(dirname "$0")" && pwd)
OUT="$ROOT/build"
SRC="$ROOT/app/src/main"

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex"

echo "[1/6] aapt2 compile"
"$BT/aapt2" compile --dir "$SRC/res" -o "$OUT/res.zip"

echo "[2/6] aapt2 link"
"$BT/aapt2" link -o "$OUT/base.apk" \
  -I "$PLAT" \
  --manifest "$SRC/AndroidManifest.xml" \
  "$OUT/res.zip" \
  --min-sdk-version 21 \
  --target-sdk-version 28 \
  --version-code 1 \
  --version-name 1.0

echo "[3/6] javac"
javac -source 8 -target 8 -encoding UTF-8 -nowarn \
  -bootclasspath "$PLAT" -classpath "$PLAT" \
  -d "$OUT/classes" \
  $(find "$SRC/java" -name '*.java')

echo "[4/6] d8"
"$JAVA_HOME/bin/jar" cf "$OUT/classes.jar" -C "$OUT/classes" .
"$BT/d8" --release --min-api 21 --lib "$PLAT" --output "$OUT/dex" "$OUT/classes.jar"

echo "[5/6] package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -j -q unsigned.apk dex/classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "[6/6] sign"
KS="$ROOT/debug.keystore"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias launcher -keyalg RSA -keysize 2048 \
    -validity 10950 -storepass android -keypass android \
    -dname "CN=TV Launcher, O=home, C=RU" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$ROOT/launcher.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$ROOT/launcher.apk" | head -2

ls -l "$ROOT/launcher.apk"
