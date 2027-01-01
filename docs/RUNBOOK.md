# RUNBOOK — Minimalist Expenses (v4)

Build, verification and device-deploy detail. Linked from `AGENTS.md` §8, which holds the directives;
read this file when you are about to build, test, or put the app on a device. Last verified
September 2026.

## Build & signing

- `./gradlew assembleDebug` (emulator), `./gradlew assembleRelease` (R8 minify — must stay green;
  release is what ships), `./gradlew testDebugUnitTest`, `./gradlew :app:compileDebugKotlin`
  (cheap structural check after refactors).
- Release signing comes from `signing.properties` + your release keystore
  (e.g. `~/.config/expenses/release.keystore`). Verify a built APK with
  `build-tools/35.0.0/apksigner verify --print-certs <apk>`.
- Release APK path: `app/build/outputs/apk/release/app-release.apk` (~17MB, arm64-v8a + x86_64).

## Toolchain

- Single `:app` module, AGP 8.6.1, Kotlin 2.0.20, Compose BOM 2025.07.00, Room 2.7.2, JDK 17,
  NDK 29.0.13113456, CMake 3.31.6, `abiFilters` arm64-v8a + x86_64.
- Removed deliberately (do not re-add): the `baselineprofile` plugin + its version-catalog entries,
  the `androidx.profileinstaller` dependency, and Jetifier in `gradle.properties` (the plugin was
  applied but never configured).

## On-device models

- **Primary (default download):** `thx01-v2-int8.onnx` + `thx_tokenizer.bin` (~317 MB combined,
  SHA-256 verified in `ModelManager.kt`, hosted at `varanraghu/thx01-indian-sms`). Non-autoregressive
  3-task decision model (`direction` + 9-category + `payment_mode`, OOD Real-30: `100%` dir /
  `0%` FPR / `96%` mode / `88.24%` 9-cat). Runs via `onnxruntime-android:1.20.0` with cached
  `OrtSession`, released in `MainActivity.onTrimMemory`/`onLowMemory`.
- **GGUF fallback (llama.cpp):** `sms-classifier-v1-Q4_K_M.gguf` (custom Kaggle LoRA) or legacy
  `functiongemma-270m-bank-sms-parser-Q4_K_M.gguf`. The superseded `functiongemma-270m-it-Q4_K_M.gguf`
  is deleted on sight by `ModelManager.deleteLegacy`.
- Users can reclaim disk space anytime via **More → AI parsing → DELETE MODEL**.

## Release version

- `versionCode = 3` / `versionName = "3.0"` · Room DB v6 (`MIGRATION_2_3` → `3_4` → `4_5` → `5_6`,
  no destructive fallback).

## Tests

- `app/src/test/java/com/minimalist/expenses/data/` — 13 JVM files (parser, fingerprints, txn-type,
  promo gate, dedup keys, stored-ref dedup, scan paging, resync AI precedence, restore hardening,
  backup review state, SMS import row, split settlement, month totals, export round-trip).
- `app/src/test/java/com/minimalist/expenses/ui/MonthOverviewTest.kt` — the month-aware pace maths.
- `app/src/androidTest/java/com/minimalist/expenses/ai/ModelVerdictTest.kt` — the only instrumented
  test; needs a real model file in `filesDir`.

## Emulator (`hearopilot`, `emulator-5554`)

- Boot: `$ANDROID_HOME/emulator/emulator -avd <avd-name> -no-boot-anim -no-snapshot-save`.
  Emulator data is disposable.
- Install `-r`, then drive the UI through your ADB / UI automation tooling:
  `adb -s emulator-5554 shell uiautomator dump` / `screencap` (or an Android MCP client).
- Seed bank SMS: `adb -s emulator-5554 emu sms send <sender> '<body>'` — an all-digits sender of
  5-7 chars passes `isBankSender`. Grant SMS with `pm grant com.minimalist.expenses
  android.permission.READ_SMS` / `…RECEIVE_SMS`, then scan from MORE.
- Gotcha: `install -r` over a build signed with a different key fails with
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE` — `uninstall` first when switching between debug and release
  signatures.

## Connected physical device

- Install: `adb -s <device-serial> install -r app/build/outputs/apk/debug/app-debug.apk`
- Launch: `adb -s <device-serial> shell am start -n com.minimalist.expenses/.MainActivity`
- Screenshot: `adb -s <device-serial> shell screencap -p /sdcard/screen.png && adb -s <device-serial> pull /sdcard/screen.png screen.png`

## Phone deploy (S24 Ultra SM-S928B)

- Wireless ADB ports rotate every session — always ask the user for a fresh `IP:PORT` from Developer
  options → Wireless debugging → **IP address & Port** (NOT the pairing-code screen; those ports
  never accept connections).
- If Wi-Fi ADB is unreachable, fall back to Bluetooth OPP push or USB ADB (an update preserves data).
- `install -r` requires a matching release signature; a mismatch fails cleanly with data intact.
- Status Sep 2026: the phone runs the v3 release (BT-installed); the v4 release (DB v4, signed,
  verified) is built and pending delivery — same versionCode, so an update preserves data and first
  launch runs `MIGRATION_2_3` + `MIGRATION_3_4`.
- Data note: no transaction data on the phone; the old 445-txn backup was lost to a `/tmp` wipe.
  Recovery path is MORE → scan old SMS (the parser emits canonical categories directly; imports set
  `autoTagged`, `reviewed = false` so rescanned rows land in the review queue).

## Verification log

- Sep 2026, emulator: onboarding pages, 6-SMS scan→import, feed + AUTO badges, nudge → confirm-all →
  all-clear, top-habit smart move → one-tap cap, Transfers-excluded hero/day totals, 2-cap limit,
  paise round-trips, backup `reviewed` round-trip, debug + release builds, creative pass in light +
  dark (hero aura, serif eyebrow/amounts, CTAs, feed, Activity).
- Sep 2026, release APK: `assembleRelease` green under R8 + signing, 165/165 JVM tests passing, and
  the exported backup carried `"reviewed": true` for all rows.

## Working practice

- Never `edit` multi-line blocks without re-reading the region afterwards.
- Run `./gradlew :app:compileDebugKotlin` after structural edits — a misplaced brace is the cheapest
  failure to catch.
