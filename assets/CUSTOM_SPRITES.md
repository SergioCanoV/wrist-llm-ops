# Bring Your Own Sprites (Custom Companion Guide)

By default, **Centro de Comandos** ships with an original **Dragon CyberPet** (`assets/dragon_stage1_*.png` and `assets/dragon_stage2_*.png`):
- **Stage 1 (Ground Dragon — `dragon_stage1_*`)**: Walks across the watch screen (00:00–12:59) and curls up to sleep (`dragon_stage1_sleeping.png`).
- **Stage 2 (Flying Dragon — `dragon_stage2_fly_*`)**: Evolves silently at 13:00 with animated flight and sleeping sprites (`dragon_stage2_sleeping.png`).

If you want to swap in your own custom companion locally **without committing personal artwork to Git**, drop transparent PNG files into the git-ignored `custom/` directories below. Both the Web Simulator and the Wear OS app automatically detect and load them!

---

## Custom Override File Names (280x280 px transparent PNG recommended)

| Custom Override File | Built-in Default Sprite | Pose |
| :--- | :--- | :--- |
| `stage1_walk_left_1.png` | `dragon_stage1_walk_left_1.png` | Stage 1 moving left (frame 1) |
| `stage1_walk_left_2.png` | `dragon_stage1_walk_left_2.png` | Stage 1 moving left (frame 2) |
| `stage1_walk_right_1.png` | `dragon_stage1_walk_right_1.png` | Stage 1 moving right (frame 1) |
| `stage1_walk_right_2.png` | `dragon_stage1_walk_right_2.png` | Stage 1 moving right (frame 2) |
| `stage1_sleeping.png` | `dragon_stage1_sleeping.png` | Stage 1 sleeping / resting |
| `stage2_walk_left_1.png` | `dragon_stage2_fly_left_1.png` | Stage 2 flying/moving left (frame 1) |
| `stage2_walk_left_2.png` | `dragon_stage2_fly_left_2.png` | Stage 2 flying/moving left (frame 2) |
| `stage2_walk_right_1.png` | `dragon_stage2_fly_right_1.png` | Stage 2 flying/moving right (frame 1) |
| `stage2_walk_right_2.png` | `dragon_stage2_fly_right_2.png` | Stage 2 flying/moving right (frame 2) |
| `stage2_sleeping.png` | `dragon_stage2_sleeping.png` | Stage 2 sleeping / resting |

---

## Where to Place Your Custom PNGs

1. **For the Web Simulator (`http://127.0.0.1:8765`)**:
   Place any or all of the files above into:
   ```text
   pc-bridge/public/assets/custom/
   ```
   Refresh the browser — `server.js` exposes `/api/custom-sprites` and `guardian_engine.js` swaps in your custom frames automatically while preserving their natural aspect ratio.

2. **For the Wear OS App (`wear-app/`)**:
   Place any or all of the files above into:
   ```text
   wear-app/app/src/main/assets/custom/
   ```
   Then rebuild and install the APK (`cd wear-app && ./gradlew assembleDebug`). `PetCanvas.kt` checks `assets/custom/` first and falls back to `dragon_stage1_*` / `dragon_stage2_*` for any missing frame.

> [!NOTE]
> All `custom/` sprite directories (`assets/custom/`, `pc-bridge/public/assets/custom/`, and `wear-app/app/src/main/assets/custom/`) are listed in `.gitignore` so personal sprites are never committed by accident.
