#!/usr/bin/env bash
# ============================================================================
# Centro de Comandos — Wireless ADB Watch Installer & Configurator (macOS/Linux)
# ============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
APK_PATH="$REPO_ROOT/wear-app/app/build/outputs/apk/debug/app-debug.apk"

echo "=========================================================="
echo " WEAR OS WI-FI ADB INSTALLER & SYNC ASSISTANT"
echo "=========================================================="

# Locate adb
ADB_BIN=""
if command -v adb >/dev/null 2>&1; then
  ADB_BIN="$(command -v adb)"
elif [ -n "${ANDROID_HOME:-}" ] && [ -x "$ANDROID_HOME/platform-tools/adb" ]; then
  ADB_BIN="$ANDROID_HOME/platform-tools/adb"
elif [ -x "$HOME/Library/Android/sdk/platform-tools/adb" ]; then
  ADB_BIN="$HOME/Library/Android/sdk/platform-tools/adb"
elif [ -x "$HOME/Android/Sdk/platform-tools/adb" ]; then
  ADB_BIN="$HOME/Android/Sdk/platform-tools/adb"
else
  echo "[Error] 'adb' not found. Install Android Platform-Tools (e.g. 'brew install android-platform-tools' or Android Studio)."
  exit 1
fi

echo "[OK] Using ADB: $ADB_BIN"
echo ""
echo "On your Wear OS watch:"
echo "  1. Settings -> System -> About -> Tap 'Build number' 7 times."
echo "  2. Settings -> Developer options -> Enable 'ADB debugging' & 'Wireless debugging'."
echo ""

read -r -p "Is this the first time pairing this watch with this computer? (y/N): " NEEDS_PAIR
if [[ "$NEEDS_PAIR" =~ ^[yYsS]$ ]]; then
  echo "Tap 'Pair new device' on your watch and enter the values shown:"
  read -r -p "Watch IP address (e.g. 192.168.1.50): " WATCH_IP
  read -r -p "Pairing Port (5 digits): " PAIR_PORT
  read -r -p "6-digit Pairing Code: " PAIR_CODE
  "$ADB_BIN" pair "${WATCH_IP}:${PAIR_PORT}" "$PAIR_CODE"
else
  read -r -p "Watch IP address (e.g. 192.168.1.50): " WATCH_IP
fi

read -r -p "Wireless Debugging main connection Port (5 digits): " CONN_PORT
SERIAL="${WATCH_IP}:${CONN_PORT}"
"$ADB_BIN" connect "$SERIAL"

if [ ! -f "$APK_PATH" ]; then
  echo "[Build] APK not found yet. Building debug APK via Gradle Wrapper..."
  (cd "$REPO_ROOT/wear-app" && chmod +x ./gradlew && ./gradlew assembleDebug)
fi

echo "[Install] Installing APK onto $SERIAL..."
"$ADB_BIN" -s "$SERIAL" install -r "$APK_PATH"

echo "[Sync] Pushing LAN IP, Auth Token & Cloudflare URL (if active)..."
node "$REPO_ROOT/pc-bridge/sync-watch.js" --serial "$SERIAL"

echo "[Launch] Starting Command Center on watch..."
"$ADB_BIN" -s "$SERIAL" shell am start -n "com.antigravity.wear.debug/com.antigravity.wear.MainActivity"

echo "=========================================================="
echo " [OK] WEAR OS APP INSTALLED, SYNCED & LAUNCHED!"
echo "=========================================================="
