#!/usr/bin/env bash
# Builds pdf-reader.apk with the Android SDK tools alone (no Gradle). Usage: ANDROID_HOME=... android/build.sh
set -euo pipefail
cd "$(dirname "$0")"
OUT=../build; rm -rf "$OUT"; mkdir -p "$OUT"/res/{values,drawable-nodpi,mipmap-anydpi} "$OUT"/{gen,classes,dex}
TOOLS=$(ls -d "$ANDROID_HOME"/build-tools/* | grep -E '/[0-9.]+$' | sort -V | tail -1)
JAR=$(ls -d "$ANDROID_HOME"/platforms/android-*/android.jar | grep -E 'android-[0-9.]+/' | sort -V | tail -1)
echo "tools: $TOOLS"; echo "platform: $JAR"

cp styles.xml "$OUT/res/values/"; cp icon.xml "$OUT/res/mipmap-anydpi/icon.xml"; cp ../icon-512.png "$OUT/res/drawable-nodpi/icon_front.png"
"$TOOLS/aapt2" compile --dir "$OUT/res" -o "$OUT/res.zip"
"$TOOLS/aapt2" link -o "$OUT/base.apk" -I "$JAR" --manifest AndroidManifest.xml --java "$OUT/gen" \
  --min-sdk-version 29 --target-sdk-version 34 --version-code "${GITHUB_RUN_NUMBER:-1}" --version-name "1.${GITHUB_RUN_NUMBER:-0}" "$OUT/res.zip"
javac -encoding UTF-8 --release 11 -cp "$JAR" -d "$OUT/classes" MainActivity.java $(find "$OUT/gen" -name '*.java')
"$TOOLS/d8" --release --min-api 29 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
(cd "$OUT/dex" && zip -q ../base.apk classes.dex)
"$TOOLS/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

# Android installs an update only over the same signing key. Set the repository secret KEYSTORE_B64 (alias "app",
# password in KEYSTORE_PASS) to keep one key. Without it each build gets a new key: uninstall the old app first.
if [ -n "${KEYSTORE_B64:-}" ]; then
  echo "$KEYSTORE_B64" | base64 -d > "$OUT/key.jks"
else
  export KEYSTORE_PASS=$(head -c 24 /dev/urandom | base64 | tr -d '/+=')
  keytool -genkeypair -keystore "$OUT/key.jks" -alias app -keyalg RSA -keysize 3072 -validity 10000 -storepass:env KEYSTORE_PASS -dname "CN=pdf-reader"
fi
"$TOOLS/apksigner" sign --ks "$OUT/key.jks" --ks-key-alias app --ks-pass env:KEYSTORE_PASS --out "$OUT/pdf-reader.apk" "$OUT/aligned.apk"
rm -f "$OUT/key.jks"
"$TOOLS/apksigner" verify --verbose "$OUT/pdf-reader.apk"
"$TOOLS/aapt2" dump badging "$OUT/pdf-reader.apk" | head -20
