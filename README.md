# Centro de Comandos — Smartwatch Approval Bridge for Antigravity

[![License: MIT](https://img.shields.io/badge/License-MIT-00e5ff.svg)](./LICENSE)
[![Node.js](https://img.shields.io/badge/Node.js-18%2B%20(Zero%20Deps)-00e676.svg)](./pc-bridge/package.json)
[![Wear OS](https://img.shields.io/badge/Wear%20OS-3.0%2B%20(API%2030%2B)-1e88e5.svg)](./wear-app)
[![PRs Welcome](https://img.shields.io/badge/PRs-welcome%20(watchOS%20%2F%20Garmin%20%2F%20Zepp)-ffd600.svg)](./CONTRIBUTING.md)

> **Approve, reject, or voice-correct Antigravity (`IDE` / `2.0` / `CLI`) tool executions straight from your wrist — over local Wi-Fi or anywhere in the world via $0 Cloudflare Quick Tunnels.**
>
> 🇪🇸 **[Leer Guía Rápida en Español abajo](#-guía-rápida-en-español)**

---

## Why Centro de Comandos?

When running long agentic coding workflows in **Google Antigravity**, stepping away from your desk usually means choosing between two uncomfortable extremes: leaving terminal execution wide open, or letting your agent stall waiting for a manual confirmation click on your laptop.

**Centro de Comandos** hooks natively into Antigravity's `PreToolUse` lifecycle (`hooks.json`):
- **Harmless read-only inspections** (`ls`, `dir`, `Get-ChildItem`, `rg`, `git status`, `git diff`, etc.) are automatically validated and allowed without bothering you.
- **Mutating or execution commands** (`npm`, `python`, `docker`, `rm`, deployments, pipelines) trigger an instant **WhatsApp-style interactive notification** on your smartwatch — **even when the watch app is closed**:
  - Tap **`✓ Approve`** directly on the notification to let the agent proceed.
  - Tap **`✕ Deny`** to block execution immediately.
  - Tap **`🎤 Voice Reply`** (`RemoteInput`) to dictate *why* you rejected it so the agent adjusts course automatically.
- **Fail-Safe Golden Rule**: If your watch is out of reach for 120 seconds or the bridge server is offline, the hook exits cleanly with `{"decision": "ask"}` so Antigravity falls back to your PC prompt and **never freezes**.

---

## Media & Screenshots

| Interactive Approval Prompt (`RUN_COMMAND`) | Reactive Dragon CyberPet (Idle) | Remote Cloudflare Tunnel & Zero-Trust |
| :---: | :---: | :---: |
| <img src="./docs/media/watch-alert-prompt.jpg" width="230" alt="Wear OS Approval Prompt" /> | <img src="./docs/media/watch-cyberpet-idle.jpg" width="230" alt="Dragon CyberPet Idle" /> | <img src="./docs/media/watch-cloudflare-settings.jpg" width="230" alt="Cloudflare Remote Settings" /> |
| *120s countdown + Tap Approve / Deny / Voice Reply* | *2-stage original dragon companion + live connection dot* | *HTTPS Quick Tunnel + `X-Watch-Token` protection* |

---

## Architecture

```mermaid
sequenceDiagram
    autonumber
    participant AGY as Antigravity (IDE / 2.0 / CLI)
    participant Hook as pc-bridge/hook.js (PreToolUse)
    participant Bridge as pc-bridge/server.js (:8765 + UDP :8766)
    participant Tunnel as Cloudflare Quick Tunnel (Optional HTTPS)
    participant Watch as Wear OS App / Custom Watch Client

    AGY->>Hook: PreToolUse payload via stdin (camelCase JSON)
    alt Read-only inspection (ls, rg, git status...)
        Hook-->>AGY: Instant stdout {"decision": "allow"}
    else Mutating / execution command
        Hook->>Bridge: POST /api/request (X-Watch-Token)
        Bridge-->>Watch: Instant SSE (GET /api/events) + Dual Fallback Poll
        Watch-->>Watch: Haptic buzz + Interactive Notification (✓ / ✕ / 🎤)
        alt User responds within 120s
            Watch->>Tunnel: POST /api/respond (or direct LAN Wi-Fi)
            Tunnel->>Bridge: Forward authenticated decision
            Bridge-->>Hook: {"decision": "allow" | "deny", "reason": "..."}
            Hook-->>AGY: stdout JSON decision (exit 0)
        else 120s timeout or Bridge offline
            Hook-->>AGY: Safe fallback {"decision": "ask"} (exit 0)
        end
    end
```

---

## Security Model ($0 Zero-Trust)

1. **Zero-Trust Token (`X-Watch-Token`)**: On first launch, `server.js` generates a 32-character cryptographic hex token (`crypto.randomBytes(16)`) stored in `pc-bridge/.env` (git-ignored). Every `/api/*` endpoint enforces `403 Forbidden` without a valid token.
2. **Zero Port-Forwarding**: Remote connectivity outside your home Wi-Fi uses **Cloudflare Quick Tunnels** (`cloudflared tunnel --url http://localhost:8765`) — free, ephemeral HTTPS endpoints protected by your `X-Watch-Token`.
3. **Smart Dual-Path & Auto-Discovery**:
   - The Wear OS client tries your active Cloudflare HTTPS URL first, automatically falls back to local Wi-Fi (`http://<LAN_IP>:8765`), and if your router reassigns your PC's DHCP IP, automatically finds the PC via **UDP LAN Broadcast Discovery (`:8766`)** — updating its cached tunnel URL and LAN IP on every response.
4. **Zero Runtime Dependencies**: `pc-bridge/` uses 100% built-in Node.js modules (`http`, `dgram`, `crypto`, `fs`, `path`, `os`).

---

## Hardware & Client Compatibility

| Smartwatch Platform | OS / Requirement | Client Status | How it Connects |
| :--- | :--- | :--- | :--- |
| **Google Pixel Watch** (1, 2, 3) | Wear OS 3.5 – 5.0+ | **Included (`wear-app/`)** | Native Kotlin + Jetpack Compose APK |
| **Samsung Galaxy Watch** (4, 5, 6, 7, Ultra) | Wear OS 3.0 – 5.0+ | **Included (`wear-app/`)** | Native Kotlin + Jetpack Compose APK |
| **OnePlus Watch** (2, 2R, 3) | Wear OS 4.0 / 5.0+ | **Included (`wear-app/`)** | Native Kotlin + Jetpack Compose APK |
| **Xiaomi Watch 2 / 2 Pro, TicWatch Pro 5** | Wear OS 3.5+ | **Included (`wear-app/`)** | Native Kotlin + Jetpack Compose APK |
| **Any Browser / Smartphone** | iOS / Android / Desktop | **Included (`pc-bridge/public/`)** | Built-in Web Simulator (`/?token=...`) |
| **Apple Watch** | watchOS 9+ | *Community PRs Welcome* (`clients/watchos/`) | Connects to `pc-bridge` REST + SSE API |
| **Garmin Watches** | Connect IQ (Monkey C) | *Community PRs Welcome* (`clients/garmin/`) | Connects to `pc-bridge` REST API |
| **Amazfit** | Zepp OS (JS) | *Community PRs Welcome* (`clients/zeppos/`) | Connects to `pc-bridge` REST API |
| **Pebble / Bangle.js** | Espruino / Rebble | *Community PRs Welcome* (`clients/banglejs/`) | Connects to `pc-bridge` REST API |

> **Using an Apple Watch, Garmin, or Amazfit?**
> Non-Wear OS watches cannot install Android `.apk` packages, **but `pc-bridge/` is 100% platform-agnostic**! You can use the mobile Web UI today (`https://<your-tunnel>.trycloudflare.com/?token=<TOKEN>`), or build a native watch client using the API contract below and submit a PR (see [`CONTRIBUTING.md`](./CONTRIBUTING.md)).

---

## Quickstart (Windows, macOS & Linux)

### Prerequisites
- **Node.js 18+**
- **Antigravity** (IDE, Desktop 2.0, or CLI)
- *(For building/installing `wear-app/`)*: **JDK 17 or 21**, **Android SDK (API 34)**, and **ADB (`platform-tools`)**

---

### Step 1: Configure & Install the Global Antigravity Hook

```bash
cd pc-bridge

# Optional: copy .env.example to .env to customize port, timeout, or matcher
cp .env.example .env

# Run the automated test suite (verifies Zero-Trust auth, filters, UDP & E2E flow)
npm test

# Register the global PreToolUse hook in ~/.gemini/config/hooks.json
npm run install-hook
```

Need to intercept `write_file` and `edit_file` in addition to `run_command`, or uninstall later?
```bash
# Custom tool matcher:
node install-global-hook.js --matcher="run_command|write_file|edit_file"

# Uninstall cleanly anytime:
npm run uninstall-hook
```

> **Tip — Avoid Double Confirmation Prompts:**
> In Antigravity **Settings -> General -> Permissions**, set **This computer** to **`Turbo`** while running the watch bridge so your smartwatch acts as the single approval gatekeeper without a second popup on your laptop.

---

### Step 2: Start the Bridge Server (+ Optional Cloudflare Tunnel)

#### Windows (CMD / PowerShell / Double-Click)
```cmd
iniciar-todo.bat
```
*(Or run `iniciar-puente.bat` for local Wi-Fi only without Cloudflare).*

#### macOS & Linux
```bash
# Start both PC Bridge (:8765) and Cloudflare Quick Tunnel:
bash scripts/start-all.sh

# Or run local Wi-Fi bridge only:
cd pc-bridge && npm start
```
*(On first run, `start-tunnel` automatically downloads the official `cloudflared` binary into `pc-bridge/bin/` if it isn't already installed on your machine).*

---

### Step 3: Build, Install & Sync the Wear OS App

1. On your Wear OS watch:
   - Go to **Settings -> System -> About** and tap **Build number** 7 times.
   - Go to **Settings -> Developer options** and enable **ADB debugging** + **Wireless debugging**.
2. Build the debug APK using the included Gradle Wrapper:
   ```bash
   # macOS / Linux
   cd wear-app && ./gradlew assembleDebug

   # Windows
   cd wear-app && .\gradlew.bat assembleDebug
   ```
3. Pair, install, and auto-inject your LAN IP, Cloudflare URL, and `X-Watch-Token`:
   - **Windows interactive assistant:**
     ```powershell
     powershell -ExecutionPolicy Bypass -File .\install-watch.ps1
     ```
   - **macOS / Linux interactive assistant:**
     ```bash
     bash scripts/install-watch.sh
     ```
   - **Or manual ADB + cross-platform sync from any OS:**
     ```bash
     adb pair <WATCH_IP>:<PAIRING_PORT> <6_DIGIT_CODE>
     adb connect <WATCH_IP>:<CONNECTION_PORT>
     adb install -r wear-app/app/build/outputs/apk/debug/app-debug.apk
     cd pc-bridge && npm run sync-watch
     ```

Once launched once on your watch, **`BridgeMonitorService`** stays active in the background — press the crown to return to your normal watch face, and incoming Antigravity commands will pop up like WhatsApp messages with **`✓ Sí`**, **`✕ No`**, and **`🎤 Voice Reason`** actions! (Long-press the idle companion screen anytime to inspect connection details, ping the PC, or toggle background notifications ON/OFF).

---

## API Contract for Custom Watch Clients

Want to build an **Apple Watch (`watchOS`)**, **Garmin (`Connect IQ`)**, **Amazfit (`Zepp OS`)**, or **CLI/TUI** client? `pc-bridge/server.js` speaks plain JSON + SSE.

### Authentication
Every `/api/*` request must authenticate using **one** of:
- HTTP Header: `X-Watch-Token: <WATCH_AUTH_TOKEN>` *(recommended)*
- HTTP Header: `Authorization: Bearer <WATCH_AUTH_TOKEN>`
- Query Parameter: `?token=<WATCH_AUTH_TOKEN>` *(useful for `EventSource` SSE clients)*

Unauthenticated requests receive `HTTP 403 Forbidden`:
```json
{
  "error": "Forbidden: Acceso no autorizado. Se requiere cabecera X-Watch-Token válida.",
  "code": "AUTH_REQUIRED"
}
```

---

### 1. `GET /api/status` — Bridge Health & Network Metadata
```bash
curl -H "X-Watch-Token: YOUR_32_CHAR_TOKEN" http://127.0.0.1:8765/api/status
```
**Response (`200 OK`):**
```json
{
  "status": "online",
  "uptime": 342,
  "port": 8765,
  "pendingCount": 0,
  "localIps": [
    { "interface": "en0", "address": "192.168.1.42" }
  ],
  "tunnelUrl": "https://example-random-words.trycloudflare.com",
  "timeoutSeconds": 120,
  "authRequired": true
}
```

---

### 2. `GET /api/pending` — Poll Active Tool Approval Requests
```bash
curl -H "X-Watch-Token: YOUR_32_CHAR_TOKEN" http://127.0.0.1:8765/api/pending
```
**Response (`200 OK`):**
```json
{
  "success": true,
  "count": 1,
  "tunnelUrl": "https://example-random-words.trycloudflare.com",
  "localIps": [
    { "interface": "en0", "address": "192.168.1.42" }
  ],
  "pending": [
    {
      "id": "req_1765312000123_a8f3k",
      "timestamp": 1765312000123,
      "conversationId": "ec33ebf9-0cba-4100-8142-c61503f6c587",
      "workspacePaths": ["/path/to/project"],
      "toolCall": {
        "name": "run_command",
        "args": {
          "CommandLine": "npm run db:migrate",
          "toolSummary": "Run database migration"
        }
      },
      "lastUserInput": "Apply the new schema migrations",
      "stepIdx": 4,
      "expiresInMs": 120000
    }
  ]
}
```

---

### 3. `POST /api/respond` — Approve, Deny, or Defer to PC
Valid `decision` values: `"allow"`, `"deny"`, `"ask"`, `"force_ask"`.

```bash
curl -X POST http://127.0.0.1:8765/api/respond \
  -H "Content-Type: application/json" \
  -H "X-Watch-Token: YOUR_32_CHAR_TOKEN" \
  -d '{
    "id": "req_1765312000123_a8f3k",
    "decision": "deny",
    "reason": "Run against staging database first"
  }'
```
**Response (`200 OK`):**
```json
{
  "success": true,
  "id": "req_1765312000123_a8f3k",
  "decision": "deny",
  "tunnelUrl": "https://example-random-words.trycloudflare.com",
  "localIps": [
    { "interface": "en0", "address": "192.168.1.42" }
  ]
}
```

---

### 4. `GET /api/events` — Real-Time Server-Sent Events (SSE) Stream
Keep an HTTP stream open for instant `<50ms` push delivery without aggressive polling (`: heartbeat` sent every 15s):
```bash
curl -N -H "X-Watch-Token: YOUR_32_CHAR_TOKEN" http://127.0.0.1:8765/api/events
```
**Emitted SSE Events:**
- `event: connected` — Initial handshake containing `{ "message": "...", "pending": [...] }`
- `event: new_request` — Sanitized `PendingRequest` JSON object when Antigravity triggers `PreToolUse`
- `event: request_resolved` — `{ "id": "...", "decision": "allow" | "deny", "reason": "..." }`
- `event: request_timeout` — `{ "id": "..." }` when 120s expire and control falls back to PC

---

### 5. UDP LAN Auto-Discovery (`PORT + 1`, default `UDP :8766`)
Send an ASCII UDP broadcast packet containing `ANTIGRAVITY_DISCOVER` to `255.255.255.255:8766`. The bridge replies immediately with:
```json
{
  "port": 8765,
  "localIps": [{ "interface": "en0", "address": "192.168.1.42" }],
  "tunnelUrl": "https://example-random-words.trycloudflare.com"
}
```

---

## Configuration Reference (`pc-bridge/.env`)

| Variable | Default | Description |
| :--- | :---: | :--- |
| `PORT` | `8765` | HTTP listening port for `server.js` (UDP discovery uses `PORT + 1`) |
| `HOST` | `0.0.0.0` | Bind address (`0.0.0.0` exposes LAN Wi-Fi + localhost) |
| `BRIDGE_HOST` | `127.0.0.1` | Hostname contacted by `hook.js` |
| `BRIDGE_PORT` | `8765` | Port contacted by `hook.js` |
| `HOOK_TIMEOUT_MS` | `120000` | Milliseconds to wait for a watch response before returning `{"decision":"ask"}` |
| `HOOK_MATCHER` | `run_command` | Regex of tool names intercepted by `install-global-hook.js` & `hook.js` |
| `WATCH_FILTER_READONLY` | `1` | Set `1` to auto-allow safe read-only commands (`ls`, `rg`, `git status`); `0` to prompt on all |
| `WATCH_AUTH_TOKEN` | *(auto)* | 32-char secret hex token (auto-generated on first start if empty) |

---

## Dragon CyberPet Companion & Custom Sprites

When idle, your watch displays an original 2-stage **Dragon CyberPet** (**Stage 1 Ground Dragon** in the morning `00:00–12:59`, silently evolving into **Stage 2 Flying Dragon** at `13:00`). When a command arrives, the companion steps aside so 100% of the watch screen is dedicated to the scrollable command card and action buttons.

Want to load your own custom sprites locally? Follow [`assets/CUSTOM_SPRITES.md`](./assets/CUSTOM_SPRITES.md) — custom folders are git-ignored by default.

---

## 🇪🇸 Guía Rápida en Español

**Centro de Comandos** conecta los hooks `PreToolUse` de **Antigravity** con cualquier reloj **Wear OS 3.0+** (Pixel Watch, Galaxy Watch, OnePlus Watch, Xiaomi Watch) a costo **$0**:

1. **Instalar el Hook Global y ejecutar tests:**
   ```bash
   cd pc-bridge
   npm test
   npm run install-hook
   ```
2. **Iniciar Servidor Puente + Cloudflare Tunnel:**
   - **Windows:** Ejecuta `iniciar-todo.bat`.
   - **macOS / Linux:** Ejecuta `bash scripts/start-all.sh`.
3. **Compilar, instalar y sincronizar tu reloj Wear OS por Wi-Fi ADB:**
   - **Windows:** `cd wear-app && .\gradlew.bat assembleDebug` y luego `powershell -ExecutionPolicy Bypass -File .\install-watch.ps1` (o `cd pc-bridge && npm run sync-watch`).
   - **macOS / Linux:** `bash scripts/install-watch.sh`.
4. **Notificaciones estilo WhatsApp:** Una vez abierta la app por primera vez, puedes salir a la esfera normal de tu reloj. Cuando Antigravity intente ejecutar un comando que modifique el sistema, tu reloj vibrará con botones directos **`✓ Sí`**, **`✕ No`** y **`🎤 Rechazar con voz`** sin necesidad de abrir la app.

---

## License & Contributing

- Licensed under the **[MIT License](./LICENSE)**.
- Contributions and new smartwatch clients are welcome! Read **[CONTRIBUTING.md](./CONTRIBUTING.md)** to get started.
