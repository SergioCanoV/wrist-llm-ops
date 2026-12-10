#!/usr/bin/env bash
# ============================================================================
# Centro de Comandos — Cloudflare Quick Tunnel Launcher (macOS & Linux)
# $0 cost, zero Cloudflare account required.
# ============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
BRIDGE_DIR="$REPO_ROOT/pc-bridge"
ENV_FILE="$BRIDGE_DIR/.env"
TUNNEL_FILE="$BRIDGE_DIR/.tunnel_url"
BIN_DIR="$BRIDGE_DIR/bin"

echo "=========================================================="
echo " CENTRO DE COMANDOS - CLOUDFLARE TUNNEL (macOS / Linux)"
echo "=========================================================="

# 1. Ensure .env & WATCH_AUTH_TOKEN exist
if [ ! -f "$ENV_FILE" ]; then
  echo "[1/4] Initializing configuration and auth token..."
  (cd "$BRIDGE_DIR" && node -e "require('./server.js'); setTimeout(() => process.exit(0), 500);" >/dev/null 2>&1 || true)
fi

AUTH_TOKEN=""
PORT="8765"
if [ -f "$ENV_FILE" ]; then
  AUTH_TOKEN="$(grep -E '^[[:space:]]*WATCH_AUTH_TOKEN[[:space:]]*=' "$ENV_FILE" | tail -n 1 | cut -d'=' -f2- | tr -d ' "\r\n' || true)"
  ENV_PORT="$(grep -E '^[[:space:]]*PORT[[:space:]]*=' "$ENV_FILE" | tail -n 1 | cut -d'=' -f2- | tr -d ' "\r\n' || true)"
  if [[ "$ENV_PORT" =~ ^[0-9]+$ ]]; then
    PORT="$ENV_PORT"
  fi
fi

if [ -z "$AUTH_TOKEN" ]; then
  AUTH_TOKEN="$(node -e "console.log(require('crypto').randomBytes(16).toString('hex'))")"
  echo "WATCH_AUTH_TOKEN=$AUTH_TOKEN" >> "$ENV_FILE"
fi

echo "[1/4] Security Token (X-Watch-Token): ${AUTH_TOKEN:0:8}... (32 chars)"

# 2. Locate or auto-download cloudflared
echo "[2/4] Locating cloudflared binary..."
CLOUDFLARED_BIN=""
if command -v cloudflared >/dev/null 2>&1; then
  CLOUDFLARED_BIN="$(command -v cloudflared)"
  echo "      Found in PATH: $CLOUDFLARED_BIN"
elif [ -x "$BIN_DIR/cloudflared" ]; then
  CLOUDFLARED_BIN="$BIN_DIR/cloudflared"
  echo "      Found local binary: $CLOUDFLARED_BIN"
else
  echo "      cloudflared not found. Downloading official release into pc-bridge/bin/..."
  mkdir -p "$BIN_DIR"
  OS_NAME="$(uname -s | tr '[:upper:]' '[:lower:]')"
  ARCH_NAME="$(uname -m)"

  case "$ARCH_NAME" in
    x86_64|amd64) CF_ARCH="amd64" ;;
    aarch64|arm64) CF_ARCH="arm64" ;;
    *)
      echo "[Error] Unsupported CPU architecture: $ARCH_NAME. Please install cloudflared manually."
      exit 1
      ;;
  esac

  if [ "$OS_NAME" = "darwin" ]; then
    DL_URL="https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-darwin-${CF_ARCH}.tgz"
    curl -fsSL "$DL_URL" -o "$BIN_DIR/cloudflared.tgz"
    tar -xzf "$BIN_DIR/cloudflared.tgz" -C "$BIN_DIR"
    rm -f "$BIN_DIR/cloudflared.tgz"
  elif [ "$OS_NAME" = "linux" ]; then
    DL_URL="https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-${CF_ARCH}"
    curl -fsSL "$DL_URL" -o "$BIN_DIR/cloudflared"
  else
    echo "[Error] Unsupported OS: $OS_NAME"
    exit 1
  fi

  chmod +x "$BIN_DIR/cloudflared"
  CLOUDFLARED_BIN="$BIN_DIR/cloudflared"
  echo "      Downloaded successfully: $CLOUDFLARED_BIN"
fi

# 3. Check local bridge server
echo "[3/4] Checking local PC Bridge on http://127.0.0.1:$PORT..."
if curl -fsS -H "X-Watch-Token: $AUTH_TOKEN" "http://127.0.0.1:$PORT/api/status" >/dev/null 2>&1; then
  echo "      Local server :$PORT is online."
else
  echo "      [!] Local server is not responding on :$PORT yet (make sure node pc-bridge/server.js is running)."
fi

# 4. Launch tunnel and capture trycloudflare URL
echo "[4/4] Starting Cloudflare Quick Tunnel -> http://localhost:$PORT ..."
LOG_TMP="$(mktemp)"
cleanup() {
  rm -f "$LOG_TMP" "$TUNNEL_FILE"
  if [ -n "${CF_PID:-}" ] && kill -0 "$CF_PID" 2>/dev/null; then
    kill "$CF_PID" 2>/dev/null || true
  fi
}
trap cleanup EXIT INT TERM

"$CLOUDFLARED_BIN" tunnel --url "http://localhost:$PORT" >"$LOG_TMP" 2>&1 &
CF_PID=$!

TUNNEL_URL=""
for _ in $(seq 1 60); do
  if ! kill -0 "$CF_PID" 2>/dev/null; then
    break
  fi
  MATCH="$(grep -Eo 'https://[a-zA-Z0-9-]+\.trycloudflare\.com' "$LOG_TMP" | head -n 1 || true)"
  if [ -n "$MATCH" ]; then
    TUNNEL_URL="$MATCH"
    break
  fi
  sleep 0.5
done

if [ -z "$TUNNEL_URL" ]; then
  echo "[Error] Timed out waiting for https://*.trycloudflare.com URL."
  cat "$LOG_TMP" || true
  exit 1
fi

printf "%s" "$TUNNEL_URL" > "$TUNNEL_FILE"

curl -fsS -X POST "http://127.0.0.1:$PORT/api/tunnel" \
  -H "X-Watch-Token: $AUTH_TOKEN" \
  -H "Content-Type: application/json" \
  -d "{\"url\":\"$TUNNEL_URL\"}" >/dev/null 2>&1 || true

echo ""
echo "=========================================================="
echo " [OK] PUBLIC SECURE TUNNEL ACTIVE"
echo "=========================================================="
echo " Public HTTPS URL (Wear OS Remote):"
echo "    $TUNNEL_URL"
echo ""
echo " Remote Web Simulator:"
echo "    $TUNNEL_URL/?token=$AUTH_TOKEN"
echo "=========================================================="
echo ""

node "$BRIDGE_DIR/sync-watch.js" --url "$TUNNEL_URL" || true

echo ""
echo "Press Ctrl + C to close the Cloudflare Tunnel."
wait "$CF_PID"
