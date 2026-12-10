#!/usr/bin/env bash
# ============================================================================
# Centro de Comandos — Master Launcher (PC Bridge + Cloudflare Tunnel)
# Compatible with macOS & Linux
# ============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

echo "=========================================================="
echo " CENTRO DE COMANDOS (WEAR OS BRIDGE + CLOUDFLARE TUNNEL)"
echo "=========================================================="

cleanup() {
  echo ""
  echo "[Shutdown] Stopping bridge server and tunnel..."
  if [ -n "${SERVER_PID:-}" ] && kill -0 "$SERVER_PID" 2>/dev/null; then
    kill "$SERVER_PID" 2>/dev/null || true
  fi
  if [ -n "${TUNNEL_PID:-}" ] && kill -0 "$TUNNEL_PID" 2>/dev/null; then
    kill "$TUNNEL_PID" 2>/dev/null || true
  fi
}
trap cleanup EXIT INT TERM

echo "[1/2] Starting PC Bridge Server..."
(cd "$REPO_ROOT/pc-bridge" && node server.js) &
SERVER_PID=$!

sleep 2

echo "[2/2] Starting Cloudflare Quick Tunnel..."
bash "$SCRIPT_DIR/start-tunnel.sh" &
TUNNEL_PID=$!

wait "$SERVER_PID" "$TUNNEL_PID"
