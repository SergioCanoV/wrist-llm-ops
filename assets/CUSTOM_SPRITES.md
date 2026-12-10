# Bring Your Own Sprites (Custom Companion Guide)

By default, **Centro de Comandos** ships with **100% original, DMCA-safe pixel art**:
- **Stage 1 (`sentinel`)**: **Sentinel Bot** (Cyan/Cobalt tactical bot — active 00:00–12:59)
- **Stage 2 (`aegis`)**: **Aegis Prime** (Solar-Gold/Crimson armored guardian — evolves daily at 13:00)

If you want to use your own custom pixel-art companion locally **without committing copyrighted artwork to Git**, drop transparent PNG files into the git-ignored `custom/` directories below. Both the Web Simulator and the Wear OS app automatically detect and load them!

---

## Expected File Names (280x280 px transparent PNG recommended)

| File Name | Stage & Pose |
| :--- | :--- |
| `stage1_walk_left_1.png` | Stage 1 walking left (stride 1) |
| `stage1_walk_left_2.png` | Stage 1 walking left (stride 2) |
| `stage1_walk_right_1.png` | Stage 1 walking right (stride 1) |
| `stage1_walk_right_2.png` | Stage 1 walking right (stride 2) |
| `stage1_sleeping.png` | Stage 1 sleeping / resting (`280x196` recommended) |
| `stage2_walk_left_1.png` | Stage 2 walking left (stride 1) |
| `stage2_walk_left_2.png` | Stage 2 walking left (stride 2) |
| `stage2_walk_right_1.png` | Stage 2 walking right (stride 1) |
| `stage2_walk_right_2.png` | Stage 2 walking right (stride 2) |
| `stage2_sleeping.png` | Stage 2 sleeping / resting (`280x171` recommended) |

---

## Where to Place Your Custom PNGs

1. **For the Web Simulator (`http://127.0.0.1:8765`)**:
   Place any or all of the files above into:
   ```text
   pc-bridge/public/assets/custom/
   ```
   Refresh the browser — `server.js` exposes `/api/custom-sprites` and `guardian_engine.js` swaps in your custom frames automatically.

2. **For the Wear OS App (`wear-app/`)**:
   Place any or all of the files above into:
   ```text
   wear-app/app/src/main/assets/custom/
   ```
   Then rebuild and install the APK (`cd wear-app && ./gradlew assembleDebug`). `PetCanvas.kt` checks `assets/custom/` first and falls back to the built-in Cyber-Guardian for any missing frame.

> [!NOTE]
> All `custom/` sprite directories (`assets/custom/`, `pc-bridge/public/assets/custom/`, and `wear-app/app/src/main/assets/custom/`) are listed in `.gitignore` so personal sprites are never committed by accident.
