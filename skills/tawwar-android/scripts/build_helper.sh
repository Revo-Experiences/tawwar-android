#!/bin/bash
# Build the shell-side helper (dex jar run with app_process).
# Usage: build_helper.sh <helper-dir> [out.jar]
set -e
SDK=${ANDROID_HOME:-/opt/android-sdk}
SRC=$(cd "$1" && pwd); OUT=${2:-$SRC/build/helper.jar}
AJ=$(ls -d $SDK/platforms/android-*/android.jar | sort -V | tail -1)
BT=$(ls -d $SDK/build-tools/* | sort -V | tail -1)
W=$(mktemp -d)
javac -source 11 -target 11 -nowarn -cp "$AJ" -d "$W/obj" $(find "$SRC/src" -name '*.java') 2>&1 | grep -v '^warning\|^Note' || true
mkdir -p "$W/dex"
"$BT/d8" --min-api 30 --lib "$AJ" --output "$W/dex" $(find "$W/obj" -name '*.class')
mkdir -p "$(dirname "$OUT")"; (cd "$W/dex" && rm -f "$OUT" && zip -q "$OUT" classes.dex)
rm -rf "$W"; ls -l "$OUT"
