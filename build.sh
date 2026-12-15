#!/usr/bin/env bash
# Builds Mustamsakati (مستمسكاتي) without Gradle. Needs: aapt, dalvik-exchange (dx), zipalign, apksigner, android-23 android.jar, JDK 17+.
# Ubuntu/Debian: sudo apt install aapt dalvik-exchange zipalign apksigner android-sdk-platform-23
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
KS=${KEYSTORE:-keys/mst.keystore}
rm -rf build && mkdir -p build/gen build/classes build/dex build/test

echo "[1/6] Engine tests (JVM)"
javac --release 8 -Xlint:-options -encoding UTF-8 -d build/test src/org/mustamsakati/app/core/*.java test/*.java
java -Dstdout.encoding=UTF-8 -cp build/test CoreTest
java -Dstdout.encoding=UTF-8 -cp build/test DocScanTest

echo "[2/6] Resources"
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -A assets -I "$SDK" -F build/res.apk

echo "[3/6] Compile"
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$SDK" -d build/classes $(find src build/gen -name '*.java')

echo "[4/6] Dex"
dalvik-exchange --dex --min-sdk-version=23 --output=build/dex/classes.dex build/classes

echo "[5/6] Package + align"
cp build/res.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
zipalign -f -p 4 build/unsigned.apk build/aligned.apk

echo "[6/6] Sign"
if [ -f "$KS" ]; then
  apksigner sign --ks "$KS" --ks-pass file:keys/mst.pass --ks-key-alias mst --out Mustamsakati.apk build/aligned.apk
  apksigner verify --print-certs Mustamsakati.apk | head -3
  sha256sum Mustamsakati.apk
else
  echo "No keystore at $KS: unsigned APK left at build/aligned.apk"
fi
