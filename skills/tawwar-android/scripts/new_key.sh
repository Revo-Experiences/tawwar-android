#!/usr/bin/env bash
# Makes this person's own signing key (once). Android only updates an app when the key is the same.
set -euo pipefail
OUT=${1:-$HOME/android-key.jks}
[ -e "$OUT" ] && { echo "Key already exists: $OUT"; exit 0; }
keytool -genkeypair -keystore "$OUT" -storepass android -keypass android -alias app -keyalg RSA -keysize 2048 \
  -validity 10000 -dname "CN=My Android apps" 2>&1 | grep -v '^Picked up' || true
ls -l "$OUT"
