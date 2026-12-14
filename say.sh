#!/bin/zsh
# Send a typed command to Errand in the test profile (user 10), silently (no spoken reply):
#   ./say.sh "what's the time"
. ~/Android/env.sh
q=${1//\'/\'\\\'\'}
adb shell "am start --user 10 -n io.github.grandmasterethel.commander/app.errand.AssistActivity --es text '$q' --ez silent true" >/dev/null
