#!/bin/bash
set -eu
cd "$(dirname "$0")"
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
tools=$sdk/build-tools/36.0.0
platform=$sdk/platforms/android-37.0/android.jar
dest=$(mktemp -d)
javac --release 11 -cp "$platform" -d "$dest" Smoke.java
"$tools/d8" --lib "$platform" --min-api 31 --output "$dest" "$dest"/chat/schildi/p6smoke/*.class
"$tools/aapt2" link -I "$platform" --manifest AndroidManifest.xml -o "$dest/raw.apk"
cd "$dest"
zip -q raw.apk classes.dex
"$tools/zipalign" 4 raw.apk aligned.apk
"$tools/apksigner" sign --ks ~/.android/debug.keystore --ks-pass pass:android --out smoke.apk aligned.apk
echo "$dest/smoke.apk"
