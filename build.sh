#!/bin/bash
set -e
cd "$(dirname "$0")"
SDK=${ANDROID_SDK:-$HOME/Android/Sdk}
BT=$SDK/build-tools/34.0.0
AJ=$SDK/platforms/android-29/android.jar
rm -rf build && mkdir -p build/classes build/dex
javac -encoding UTF-8 -source 8 -target 8 -cp $AJ -d build/classes $(find src -name "*.java")
$BT/d8 --lib $AJ --min-api 26 --output build/dex build/classes/com/angelife/launcher/*.class
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/unsigned.apk -I $AJ --manifest AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 29 build/res.zip
cd build/dex && zip -q ../unsigned.apk classes.dex && cd ../..
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -alias angel -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android -dname "CN=Angel" >/dev/null 2>&1
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --out angel-launcher.apk build/aligned.apk
ls -lh angel-launcher.apk
