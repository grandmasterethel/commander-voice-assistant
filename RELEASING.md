# Releasing Commander (maintainer notes)

## Signing

Release APKs are signed with the key named in `keystore.properties` at the project root. That file is never committed:

```properties
storeFile=/path/to/commander-release.jks
storePassword=…
keyAlias=commander
keyPassword=…
```

Without it, `./gradlew assembleFullRelease assembleOfflineRelease` produces unsigned APKs, which is what F-Droid builds and signs itself.

## Making a release

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, and copy it to `app/src/offline/fastlane/metadata/android/en-US/changelogs/`.
3. Run `./gradlew testFullDebugUnitTest assembleFullRelease assembleOfflineRelease`.
4. Commit, tag `v<versionName>`, and push the commit and the tag.
5. Create a GitHub release for the tag with the two APKs renamed `commander-<versionName>.apk` and `commander-offline-<versionName>.apk`. Obtainium picks them up from there.

Store listing text lives in `fastlane/metadata/android/` (Offline: `app/src/offline/fastlane/`). Draft F-Droid recipes are in `fdroid/`.

## Test scripts

- `./install.sh` builds a debug APK and installs it into a secondary test profile (user 10) only.
- `./say.sh "what's the weather"` sends a typed command to that profile with no spoken reply or sound. The log still records which sound would have played.

Both source `~/Android/env.sh` for the JDK and SDK paths; adjust for your machine.
