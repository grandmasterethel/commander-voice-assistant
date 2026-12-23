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
2. Add the changelog as `fastlane/metadata/android/en-US/changelogs/<versionCode>1.txt` and `…<versionCode>2.txt` (each processor type's APK has version code × 10 + 1 for armeabi-v7a, + 2 for arm64-v8a), and copy both to `app/src/offline/fastlane/metadata/android/en-US/changelogs/`. Add matching entries to the recipes in `fdroid/`.
3. Run `./gradlew testFullDebugUnitTest assembleFullRelease assembleOfflineRelease`.
4. Commit, tag `v<versionName>`, and push the commit and the tag.
5. Create a GitHub release for the tag with the four phone APKs from `app/build/outputs/apk/{full,offline}/release/`, renamed `commander-<versionName>-<abi>.apk` and `commander-offline-<versionName>-<abi>.apk`. Obtainium picks them up from there, choosing the processor type by the name.

The watch app (`:watch`) has its own version in `watch/build.gradle.kts` and builds with `./gradlew :watch:assembleRelease`. Add its APK to the release as `commander-watch-<its version>.apk`, with no processor type in the name, so Obtainium doesn't offer it to phones. Raise its version only when it changes.

Store listing text lives in `fastlane/metadata/android/` (Offline: `app/src/offline/fastlane/`). Draft F-Droid recipes are in `fdroid/`.

## Test scripts

- `./install.sh` builds a debug APK and installs it into a secondary test profile (user 10) only.
- `./say.sh "what's the weather"` sends a typed command to that profile with no spoken reply or sound. The log still records which sound would have played.

To try the watch app on emulators, which have no Bluetooth between them, choose any paired device as the watch in the phone's debug build, then run `adb -s <phone> forward tcp:47111 localabstract:commander-watch-test`. The watch's debug build connects through that. `adb -s <watch> shell am start -n io.github.grandmasterethel.commander.watch.debug/app.errand.watch.WatchActivity --es text "what time is it"` sends words without speaking.

Both source `~/Android/env.sh` for the JDK and SDK paths; adjust for your machine.
