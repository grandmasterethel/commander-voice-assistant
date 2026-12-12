# Errand

A small, rule-based voice assistant for Android: timers, alarms, music on your chosen app, and navigation.
No AI, no account, no internet permission.

## Build & install

```sh
. ~/Android/env.sh                 # JDK, Android SDK, Gradle paths
./gradlew testDebugUnitTest        # parser tests
./gradlew installDebug             # build and install to the connected phone
```

Try a command without speaking:

```sh
adb shell am start -n app.errand/.AssistActivity --es text "set a timer for 5 minutes"
```

## Setup on the phone

1. Open Errand, tap **Microphone permission**.
2. **Default assistant**: Settings → Apps → Default apps → Digital assistant app → Errand.
3. Pixel power button: Settings → System → Gestures → Press and hold power button → Digital assistant.
4. Optional: wake word, volume-key shortcut (needs the "Errand button trigger" accessibility service), default apps.

## Layout

- `command/` — the parser (pure Kotlin, unit-tested) and the `Command` model.
- `CommandExecutor` — hands commands to the clock, music and maps apps via standard Android intents.
- `speech/` — recognizers: phone's on-device, FUTO Voice Input (Whisper), offline Vosk; text-to-speech.
- `assistant/` — the VoiceInteractionService that makes Errand selectable as the digital assistant.
- `wake/` — wake-word foreground service (Vosk keyword grammar).
- `keys/` — accessibility service for volume-key triggers.

The bundled offline model is vosk-model-small-en-us-0.15 (Apache 2.0).
