# APKs

No APK is committed to Git. Builds land here locally and stay ignored.

- **Published snapshot asset**: `AudioRing-0.3.16-noWallpaper-64bit-debug.apk`, an unsigned Debug
  APK. Its SHA-256 is published with the GitHub Release. See `docs/deployment.md`.
- **Debug** (the build on the development phone, `app.podium.debug`):
  `./gradlew :app:assembleDebug`, then `adb install -r` and
  `adb shell cmd package compile -m speed -f app.podium.debug` (deployment.md §3). It carries the
  debug commands and test tones, so it is not the public Release asset.
