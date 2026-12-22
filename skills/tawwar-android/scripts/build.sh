#!/usr/bin/env bash
# Build an APK without Gradle, using only the official Android SDK tools.
# Usage: build.sh <project_dir> [out.apk]
# Project layout:
#   AndroidManifest.xml
#   src/**/*.java
#   res/            (optional)
#   assets/         (optional)
#   libs/*.jar      (optional, compiled into the dex)
set -euo pipefail
SDK=/opt/android-sdk
BT=$SDK/build-tools/36.1.0
PLAT=$SDK/platforms/android-37.0/android.jar
KS=${KS:-$HOME/android-key.jks}   # this person's own key; make it once with new_key.sh
[ -f "$KS" ] || { echo "No signing key at $KS. Run new_key.sh, or ask the person for the key file from last time."; exit 1; }

P=$(cd "$1" && pwd)
OUT=${2:-$P/build/app.apk}
B=$P/build
rm -rf "$B/gen" "$B/obj" "$B/dex" "$B/res.zip" "$B"/*.unaligned "$B"/*.aligned
mkdir -p "$B/gen" "$B/obj" "$B/dex"

# 1) resources
LINK_ARGS=(-I "$PLAT" --manifest "$P/AndroidManifest.xml" --java "$B/gen" -o "$B/base.unaligned" --auto-add-overlay)
if [ -d "$P/res" ]; then
  "$BT/aapt2" compile --dir "$P/res" -o "$B/res.zip"
  LINK_ARGS+=("$B/res.zip")
fi
[ -d "$P/assets" ] && LINK_ARGS+=(-A "$P/assets")
"$BT/aapt2" link "${LINK_ARGS[@]}"

# 2) java -> class
CP="$PLAT"
LIBS=()
if [ -d "$P/libs" ]; then for j in "$P"/libs/*.jar; do [ -e "$j" ] && CP="$CP:$j" && LIBS+=("$j"); done; fi
find "$P/src" "$B/gen" -name '*.java' > "$B/sources.txt"
javac -nowarn -encoding UTF-8 --release 17 -cp "$CP" -d "$B/obj" @"$B/sources.txt" 2>&1 | grep -v -E '^(Picked up|warning: \[options\])' || true
[ -n "$(find "$B/obj" -name '*.class' -print -quit)" ] || { echo "javac failed"; exit 1; }

# 3) class -> dex
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 30 --lib "$PLAT" \
  --output "$B/dex" $(find "$B/obj" -name '*.class') "${LIBS[@]}" 2>&1 | grep -v -E '^(Picked up)' || true
[ -f "$B/dex/classes.dex" ] || { echo "d8 failed"; exit 1; }

# 4) package, align, sign
cp "$B/base.unaligned" "$B/app.unaligned"
(cd "$B/dex" && zip -q -j "$B/app.unaligned" classes*.dex)
"$BT/zipalign" -f -p 4 "$B/app.unaligned" "$B/app.aligned"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias app --out "$OUT" "$B/app.aligned" 2>&1 | grep -v -E '^(Picked up)' || true
"$BT/apksigner" verify "$OUT" 2>&1 | grep -v -E '^(Picked up)' || true
echo "BUILT $OUT ($(du -h "$OUT" | cut -f1))"
