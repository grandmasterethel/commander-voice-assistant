#!/bin/zsh
# Send a typed command to Errand on the connected phone: ./say.sh "set a timer for 5 minutes"
. ~/Android/env.sh
adb shell am start -n app.errand/.AssistActivity --es text "'${1//\'/\\\'}'" >/dev/null
