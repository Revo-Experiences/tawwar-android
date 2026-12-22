#!/usr/bin/env bash
# Installs the official Android SDK pieces the build needs (needs dl.google.com allowed).
set -euo pipefail
SDK=/opt/android-sdk
if [ -x "$SDK/build-tools/36.1.0/aapt2" ] && [ -f "$SDK/platforms/android-37.0/android.jar" ]; then echo "SDK ready"; exit 0; fi
mkdir -p "$SDK/cmdline-tools"
cd /tmp
curl -sf -m 300 -o clt.zip https://dl.google.com/android/repository/commandlinetools-linux-9862592_latest.zip
rm -rf /tmp/clt && unzip -q -o clt.zip -d /tmp/clt
rm -rf "$SDK/cmdline-tools/latest" && mv /tmp/clt/cmdline-tools "$SDK/cmdline-tools/latest"
yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" --licenses >/dev/null 2>&1 || true
"$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" "platforms;android-37.0" "build-tools;36.1.0" >/dev/null
echo "SDK ready"
