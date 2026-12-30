# Tolv

A local-first Android fitness & biometrics tracker combining:
- **Zero-API-key AI workout coaching** — copy/paste plain-text routines & completed workout logs with ChatGPT, Gemini, or Claude
- **Direct BLE weigh-ins** — Xiaomi Mi Body Composition Scale 2 without a cloud account
- **System Health Connect telemetry** — optional steps, resting/sleeping HR, nocturnal HRV, and per-set workout HR/HRR merging

All data stays on your device in SQLite. No accounts, no ads, no subscriptions, no analytics.

---

## Download

Grab the latest APK from **[GitHub Releases](https://github.com/albu/tolv/releases/latest)**.

- Requires **Android 14+** (`minSdk = 34`, uses the built-in system Health Connect API — no Google Play Services required).
- **Standalone ready:** Both **Health Connect** and a **Xiaomi smart scale** are completely optional. You can track routines, live workouts, manual weigh-ins, and tape measurements with zero extra hardware.

---

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/biometrics.png" width="200" alt="Biometrics dashboard" /><br /><sub>Biometrics & Trends</sub></td>
    <td align="center"><img src="docs/screenshots/workouts.png" width="200" alt="Workouts tab" /><br /><sub>Routines & Active Session</sub></td>
    <td align="center"><img src="docs/screenshots/paste_import.png" width="200" alt="Paste-to-Workout import" /><br /><sub>Paste-to-Workout Import</sub></td>
    <td align="center"><img src="docs/screenshots/live_workout.png" width="200" alt="Live workout logging" /><br /><sub>Live Workout Logging</sub></td>
  </tr>
</table>

---

## 5-Second Plain-Text Routine Example

Paste this straight into **Workouts → Import** (or copy the built-in template into ChatGPT, Gemini, or Claude):

```text
=== ROUTINE: Upper Push ===
Notes: Focus on controlled reps
- Elliptical Warm-Up | 1x5m | Stand upright holding moving handles; stride at an easy pace to warm up shoulders and hips.
- Barbell Bench Press | 4x6-8 | 80kg | Lie flat on bench with feet planted and shoulder blades pinched back; lower bar slowly to mid-chest, pause 1s, then press straight back up.
- Push-Ups | 3x15 | bw | Start in high plank with hands just outside shoulders and body straight; bend elbows at 45 degrees to lower chest near floor, then push back to full lockout.
- Pull-Ups | 3x8 | bw | Hang from bar with overhand shoulder-width grip and straight arms; drive elbows down to pull chest toward bar, then lower slowly to full hang. // Lat Pulldown | 3x10 | 60kg | Sit tall with thighs locked under pads and wide overhand grip; lean back slightly, pull bar smoothly to upper chest, then control arms back overhead.
```

Supports weighted lifts (`4x6-8 @ 80kg`), bodyweight reps (`bw`), timed holds/cardio (`1x5m`, `3x45s`), weighted holds (`3x40s @ 32kg`), and alternating/rotating slots (`//`) that automatically rotate between workouts.

---

## Features

### 1. Biometrics Tab
- **On-Demand Weigh-Ins (`Weigh In` / `Stop`):** Scans BLE (`0x181B` / `0x181D`) only when you tap **Weigh In**, decodes weight + 50 kHz impedance, applies your configurable household weight filter, and writes to Health Connect.
- **Weight & Waist Trends (`Weight` | `Waist`):** Switch between daily/EWMA weight (`kg/wk` pace) and recorded waist circumference with a dashed `WHtR < 0.50` target line.
- **Tape & Body Fat:** US Navy & DXA-calibrated Relative Fat Mass (RFM) + Waist-to-Height Ratio (`WHtR < 0.50`) with a step-by-step measurement guide; footpad BIA is shown only as a secondary reference.
- **Fat vs. Muscle Check:** Cross-checks weekly loss pace (`≤ 1.0 kg/wk`), waist change, and gym strength retention (Epley e1RM across weighted lifts) alongside tape-derived lean mass.
- **Sleep, Resting Tone & Daily Steps:** Displays sleep duration, sleep avg/nadir HR, nocturnal HRV (RMSSD), resting HR, and yesterday / 7-day average steps via Health Connect.
- **Profile Settings & Local JSON Backup:** Configure name, biological sex, height, age, household scale weight filter (`Min`–`Max kg`), optional VO₂max and resting HR, and export or restore your complete SQLite history + profile as a single `.json` file via Android's system file picker.

### 2. Workouts Tab
- **Plain-Text AI Routine Import & Edit:** Generate or tweak routines in any chat LLM and paste straight back in with live preview and tap-to-edit / drag-reorder exercises.
- **Focused Live Workout Logging:** Pre-filled targets, previous-session comparison (`PREV`), 1-tap `✓ All` quick-complete with auto-collapsing finished blocks, session progress bar, mid-workout rotating-slot swap, in-set stopwatch for timed exercises, batch weight adjustments (`All kg` with ±2.5 / ±5 kg chips), optional planned-weight updates on finish, and per-exercise progression history (`e1RM`, reps, peak HR).
- **Automatic Health Connect HR Merge:** Syncs per-set average & peak HR and full session HR/HRR stats from your wearable via Health Connect, with an `HR PENDING` badge and automatic retry until wearable HR lands.
- **1-Tap AI Workout Export:** Copy a compact structured summary (planned weights, actual sets/reps, per-set HR, session HRR, and comparison vs. previous workouts) back into your LLM coach.
- **Exercise Visual Library & Custom GIFs:** Auto-matches exercise names from an offline index, copies a pre-filled `Copy GIF Prompt` for Gemini/Nano Banana, plays looping animated GIFs/WebPs in a preview lightbox, and supports `Paste Image`, Gallery picker, or Android `Share → Tolv`.

---

## Privacy & Permissions

- **100% local SQLite storage:** Zero accounts, zero cloud backend, zero analytics or crash-reporting SDKs.
- **No Google Play Services dependency:** Uses Android 14's built-in system **Health Connect** API directly.
- **`INTERNET`:** Used solely to download optional exercise illustrations on demand from [`yuhonas/free-exercise-db`](https://github.com/yuhonas/free-exercise-db) on GitHub (and cache them locally).
- **`BLUETOOTH_SCAN` (`neverForLocation`) & `BLUETOOTH_CONNECT`:** Never requests location permission and only scans on-demand when you tap **Weigh In**.
- **Health Connect permissions:** Requested on-demand when you tap **Sync ↻** (used to read HR, resting HR, HRV, sleep, steps, calories, distance, exercise sessions, and VO₂max, and write scale/manual weight & body fat back).

---

## Building from Source

Fresh clones build immediately with zero extra configuration (falling back to Gradle's standard `~/.android/debug.keystore`):

```bash
./gradlew testDebugUnitTest --rerun-tasks
./gradlew assembleDebug
./build.sh            # Builds non-debuggable release APK to bin/tolv.apk
./build.sh --install  # Builds and installs to connected ADB device
```

For signed release builds, either create a gitignored `keystore.properties` in the repo root:

```properties
storeFile=path/to/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

or pass the equivalent environment variables: `TOLV_KEYSTORE_PATH`, `TOLV_KEYSTORE_PASSWORD`, `TOLV_KEY_ALIAS`, and `TOLV_KEY_PASSWORD`.

---

## Credits & License

- Exercise illustration index & images sourced from [`yuhonas/free-exercise-db`](https://github.com/yuhonas/free-exercise-db) (Unlicense).
- Licensed under the [MIT License](LICENSE).
