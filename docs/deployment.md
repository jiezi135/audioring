# Deployment

**Date:** 2026-10-02 · Distribution channel is a **pending user decision** (D-13 sibling); the build is designed to satisfy Google Play requirements so no option is closed.

## 1. Toolchain (pinned; verify at Phase 3 start)
Gradle wrapper 9.8.0 · AGP 9.4.1 · Kotlin 2.4.20 · KSP 2.3.12 · JDK toolchain 21 (Temurin; JDK 22 on the dev machine also works) · compileSdk 37 · targetSdk 36 · minSdk 29 · build-tools 37.0.0.

## 2. Local development setup (Windows)
```bash
sdkmanager "platforms;android-37" "build-tools;37.0.0" "platform-tools"
```
```bash
sdkmanager "system-images;android-36;google_apis;x86_64"
```
(only if no physical device) then create one AVD. `local.properties`: `sdk.dir=D\:\\Android`. `gradle.properties` caps: `org.gradle.jvmargs=-Xmx2g -XX:+UseParallelGC`, `kotlin.daemon.jvmargs=-Xmx1536m`, `org.gradle.configuration-cache=true`, `org.gradle.caching=true`.
Common commands:
```bash
./gradlew :app:installDebug
```
```bash
./gradlew testDebugUnitTest verifyRoborazziDebug lintDebug
```

## 3. Build variants
| Variant | Purpose | Notes |
|---|---|---|
| `debug` | Development and the phone's daily build | `sources:fixture` included; debug overlay; user CAs trusted; applicationIdSuffix `.debug` (installs beside release). **Not debuggable** by default (D-67) so ART compiles it and every open is as smooth as a warm one; `-Ppodium.debuggable=true` for a debugger; `-Ppodium.applicationIdSuffix=.walktest` (any suffix, release too) installs a separate copy beside the phone's own app, for testing when that one was signed with another key (D-98); `-Ppodium.minifyDebug=true` runs R8 on a debug build, so its debug commands can prove a release's paths under minification (D-99) |
| `release` | Distribution | R8 full mode, resource shrinking, no fixture source, no debug overlay, logs redacted, baseline profiles |
| `benchmark` | Macrobenchmark target | release-like, debuggable=false, signed with debug key |

After installing on the phone, compile it at once rather than waiting for the phone's idle-time compilation (a debuggable build can't be compiled at all):
```bash
adb shell cmd package compile -m speed -f app.podium.debug
```
Right after an install there's no profile yet, so `-m speed-profile` only verifies the code (`dumpsys package dexopt` shows `status=verify`). `-m speed` compiles all of it (`status=speed`). After the app has run for a while, `-m speed-profile` compiles what was actually used, at a smaller size.

No product flavors in v1. (If the user later chooses F-Droid + Play, a `foss`/`play` split would only differ in nothing, since Podium has no proprietary SDKs — a deliberate advantage.)

## 4. Versioning
SemVer `versionName` (`0.x` until v1.0); `versionCode` = `major*1_000_000 + minor*1_000 + patch` (monotonic), CI-overridable. Changelog per release in `CHANGELOG.md` (Keep a Changelog format).

## 5. Signing
- The published `0.3.16` snapshot asset is a Debug APK built without a release keystore; it is
  unsigned. The `applicationId` and package namespace remain `app.podium` as internal source
  identifiers, while the public application label and Release asset use AudioRing naming.
- A future signed release can keep the external-keystore layout described in `app/build.gradle.kts`:
  `keystore.properties` (never committed), or `PODIUM_KEYSTORE_FILE`, `PODIUM_KEYSTORE_PASSWORD`,
  `PODIUM_KEY_ALIAS` and `PODIUM_KEY_PASSWORD`. Without those inputs, the release build has no signing
  configuration.
- If a signed build is published, back the keystore up in a password manager plus an offline copy.
  Android rejects installing a differently signed APK over an existing installation.
- Play App Signing can be considered only if a Play distribution channel is later chosen (upload
  key ≠ app signing key).

## 6. Release automation status
- This snapshot was published manually through GitHub Releases. No in-app update checker is included.
- Local verification currently covers the Debug build, unit-test compilation, source-tree review and
  published SHA-256 checksums. A future CI workflow could run Debug assembly, unit/Robolectric tests,
  lint and APK-size checks on pull requests.
- Caching: Gradle build cache + configuration cache; JDK 21 Temurin.

## 7. Distribution options (decision for the user)
| Channel | Fit | Notes |
|---|---|---|
| Google Play | ✓ (legit sources only) | targetSdk 36+, Data safety form (no collection), content rating, privacy policy URL |
| GitHub Releases + Obtainium | ✓ | Simplest; reproducible builds encouraged |
| F-Droid / IzzyOnDroid | ✓ | Requires FOSS license for Podium and no proprietary deps (already none) |

## 7a. Publishing a release
1. Build and verify the local Debug Release asset. The current published asset name is
   `AudioRing-0.3.16-noWallpaper-64bit-debug.apk`; its SHA-256 is published in the Release checksum
   manifest. Do not run a release-signature certificate check against this unsigned Debug snapshot.
2. Publish a GitHub Release tagged `v<versionName>`. Release notes should record the APK size,
   SHA-256 and any source-archive checksum. Never commit APKs or source archives to the Git tree
   (`.gitignore`).
3. This snapshot has no in-app update checker. The Release tag and asset are used by the GitHub
   Releases page only; no app-side download, install prompt or update-notice flow reads the Release.
3. The website is served by Vercel from `site/`. In Vercel, import
   `jiezi135/audioring`, leave the Root Directory at the repository root, and deploy
   `main`. The repository's `vercel.json` selects the no-build **Other** framework and sets
   `site/` as the output directory. Vercel then deploys `main` to production and creates previews
   for pull requests. The website's Download and View on GitHub links remain GitHub URLs; do not
   host APKs in the Vercel deployment. Once the Vercel site is verified, unpublish the legacy
   GitHub Pages deployment in **Settings → Pages**; deleting its workflow alone leaves the last
   Pages deployment online. No production website URL has been deployed for this snapshot;
   keep the repository link in the root README until a Vercel site is verified.

## 8. Release checklist (Phase 12)
License audit complete (`docs/licenses.md`) · About screen attributions generated · Privacy notice published · README with screenshots · Known limitations documented · Baseline profiles regenerated · All phase-exit device checklists passed on API 29, 33, 36, 37 · Version bumped, changelog written · Signed artifacts' SHA-256 published.
