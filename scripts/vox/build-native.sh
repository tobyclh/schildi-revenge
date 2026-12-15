#!/bin/bash
# Rebuild the optional Android executable from the X17U voice experiment.
set -eu
cd "$(dirname "$0")/../.."
root=$PWD
run=${VOX_R2:-/mnt/data/dot-tts/check-17/x17/r2}
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
cp -a "$run/src" "$run/hostbuild" "$temp/"
cd "$temp"
patch -d src -p1 < "$root/scripts/vox/stream.patch"
bash hostbuild libvox_p6.so
install -Dm755 libvox_p6.so "$root/androidApp/src/main/jniLibs/arm64-v8a/libvox_p6.so"
