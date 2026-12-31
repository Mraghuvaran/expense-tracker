# Minimalist Expenses

A private, offline-first Android expense tracker that parses bank SMS transactions directly on your device using an optional local model.

## Features

- **100% on-device SMS parsing:** Detects bank debit/credit transactions locally without uploading SMS data to any server.
- **Optional local AI model:** Supports an on-device GGUF model (`llama.cpp`) for transaction categorisation.
- **Transfers & split-settlement aware:** Keeps internal transfers out of spending totals.
- **Review queue & smart nudges:** Confirm auto-tagged transactions and set category caps.
- **Local backup & export:** Export and restore your ledger with full review-state round-tripping.

## Build from source

### Prerequisites
- JDK 17
- Android SDK (compileSdk / targetSdk 35, minSdk 29)
- Android NDK 29 + CMake 3.31 (for native `llama.cpp` support)

### Debug build
```bash
./gradlew assembleDebug
```

### Release build (signed)
Create a `signing.properties` file in the project root (git-ignored):

```properties
storeFile=/path/to/your/release.keystore
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

Then run:
```bash
./gradlew assembleRelease   # APK: app/build/outputs/apk/release/app-release.apk
./gradlew bundleRelease     # AAB: app/build/outputs/bundle/release/app-release.aab
```

### Run unit tests
```bash
./gradlew testDebugUnitTest
```

## Privacy

Your SMS inbox and financial transactions never leave your phone. See [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for full details.

## Support

Minimalist Expenses is free and open-source. If it helps you, optional donations are welcome via UPI: `raghuvaranchowdary1@ybl`

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
