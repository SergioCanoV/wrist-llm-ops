# Contributing to Centro de Comandos

Thank you for your interest in contributing to **Centro de Comandos** — the open-source smartwatch approval bridge for **Antigravity (IDE, 2.0 & CLI)**!

---

## Ways to Contribute

1. **New Smartwatch & Wearable Clients (`clients/<platform>/`)**
   - The `pc-bridge/` server exposes a clean, zero-dependency HTTP + Server-Sent Events (SSE) + UDP auto-discovery protocol documented in [`README.md`](./README.md#api-contract-for-custom-watch-clients).
   - We actively welcome community client implementations for non-Wear OS platforms:
     - `clients/watchos/` — Apple Watch (SwiftUI / WatchKit)
     - `clients/garmin/` — Garmin Connect IQ (Monkey C)
     - `clients/zeppos/` — Amazfit / Zepp OS (JavaScript)
     - `clients/banglejs/` — Bangle.js / Espruino
2. **Bridge & Hook Enhancements (`pc-bridge/`)**
   - Keep `pc-bridge/` **zero external npm runtime dependencies** (pure Node.js standard library: `http`, `dgram`, `crypto`, `fs`, `path`, `os`) so any developer can run it immediately without supply-chain bloat.
   - Preserve the **Golden Hook Rule**: `hook.js` must **never** hang or block Antigravity on network errors, auth failures, or timeouts — it must always fall back to `{"decision": "ask"}` with exit code `0`.
3. **Wear OS App Improvements (`wear-app/`)**
   - Maintain compatibility with **Wear OS 3.0+ (`minSdk = 30`)** and round/square watch displays.

---

## Local Development & Verification

### 1. Run the Bridge Test Suite
```bash
cd pc-bridge
npm test
npm run test:security
```
All tests spawn an isolated server on an ephemeral port and must pass at 100%.

### 2. Build the Wear OS APK
Make sure JDK 17 or JDK 21 and the Android SDK (`API 34`) are installed:
```bash
# macOS / Linux
cd wear-app
./gradlew assembleDebug

# Windows (PowerShell / CMD)
cd wear-app
.\gradlew.bat assembleDebug
```

---

## Security & Copyright Hygiene (Required for all PRs)

- **No Secrets or Local Paths**: Never commit `.env` files, `WATCH_AUTH_TOKEN` values, `local.properties`, hardcoded private LAN IPs (`192.168.x.x`), or personal filesystem paths.
- **Original / Permissively Licensed Assets Only**: Do not submit copyrighted characters, sprites, or audio. Personal sprites belong strictly in git-ignored `custom/` folders as documented in [`assets/CUSTOM_SPRITES.md`](./assets/CUSTOM_SPRITES.md).
- **Line Endings**:
  - Windows `.bat` scripts must use **pure ASCII** and `CRLF` (`\r\n`) line endings so `cmd.exe` never shifts byte offsets.
  - Unix `.sh` scripts and `wear-app/gradlew` must use `LF` (`\n`) line endings.

---

## Pull Request Checklist

- [ ] `cd pc-bridge && npm test` passes 100%.
- [ ] `wear-app` compiles cleanly with `./gradlew assembleDebug` (if Android files were modified).
- [ ] `git status` shows no `.env`, `.tunnel_url`, `local.properties`, `.idea/`, `build/`, or binary tools.
- [ ] Documentation in `README.md` is updated if endpoints, CLI flags, or environment variables changed.
