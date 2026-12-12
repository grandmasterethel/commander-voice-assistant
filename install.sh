#!/bin/zsh
# Build and install Errand into the test profile only (user 10), never the owner's profile.
. ~/Android/env.sh
cd "$(dirname "$0")" && ./gradlew -q assembleFullDebug && adb install -r --user 10 app/build/outputs/apk/full/debug/app-full-debug.apk
