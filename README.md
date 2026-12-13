# Commander - Voice Assistant

A small, rule-based voice assistant for Android: timers, alarms, music on your chosen app, navigation and everyday phone commands.
No AI, no account, no server. The internet is used only for optional lookups such as weather; the Offline build has no internet permission at all.

The project was called Errand at first. The package ID (`app.errand`), code names and this folder still use that name, so existing installs update in place.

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

1. Open Commander, tap **Microphone permission**.
2. **Default assistant**: Settings → Apps → Default apps → Digital assistant app → Commander.
3. Pixel power button: Settings → System → Gestures → Press and hold power button → Digital assistant.
4. Optional: wake word, volume-key shortcut (needs the "Commander button trigger" accessibility service), default apps.

## Layout

- `command/` — the parser (pure Kotlin, unit-tested) and the `Command` model.
- `CommandExecutor` — hands commands to the clock, music and maps apps via standard Android intents.
- `speech/` — recognizers: phone's on-device, FUTO Voice Input (Whisper), offline Vosk; text-to-speech.
- `assistant/` — the VoiceInteractionService that makes Commander selectable as the digital assistant.
- `wake/` — wake-word foreground service (Vosk keyword grammar).
- `keys/` — accessibility service for volume-key triggers.

The bundled offline model is vosk-model-small-en-us-0.15 (Apache 2.0).

## More commands

Besides timers, alarms, music and navigation, Commander also handles:

- **Phone controls:** flashlight, volume, brightness, Wi-Fi, Bluetooth, NFC and other settings panels, silent/vibrate, camera, screenshot, lock screen, battery level.
- **People:** call, text (SMS, WhatsApp or Signal) and email. Messages and emails open prefilled, and you press send. Calls open the dialer unless "Place calls directly" is on.
- **Calendar, reminders and notes:** create events, read today's agenda, find your next meeting, set reminders (Commander's own notifications), and send notes and lists to your notes app.
- **Answers:** the time and date, arithmetic, weather (open-meteo.com), definitions and synonyms (dictionaryapi.dev), plus web and image search. Anything Commander doesn't recognise falls back to a web search.
- **Apps and web:** open apps or settings pages, go to websites, find YouTube videos, show your photos, search the app store, show maps and nearby places, and preview a route.

Each kind of action has a default-app setting.

**Replies** (Settings › Speech) can be *Spoken* ("Alarm set for 10:00 am"), *Sounds* (a bing when a command worked and an uh-oh when it didn't; answers to questions such as the time or the weather are still read out), or *Silent*. The sounds are generated in code, so there are no audio files.

Testing: `./install.sh` installs only into the test profile (user 10). `./say.sh "what's the weather"` sends a typed command with no spoken reply or sound (the log still records which sound would have played).

## Privacy levels

Settings › Privacy level. Choosing a level sets every default to match and lists what changed.

- **Standard:** uses whatever works best, Google services included.
- **No Google:** no Google speech recognition (including the Pixel's on-device recognizer), search, maps, YouTube, Photos or text-to-speech defaults. Commander picks non-Google apps where one is installed. Web fallbacks go to DuckDuckGo and OpenStreetMap. Apps you choose yourself are still used.
- **Offline:** No Google, plus Commander makes no network requests of its own: no weather, dictionary or YouTube Music lookups, no automatic web search, and only offline speech recognition (Vosk, FUTO Voice Input, or a non-Google on-device recognizer).

There are two builds:

- `./gradlew assembleFullDebug`: the normal app, `app.errand`.
- `./gradlew assembleOfflineDebug`: **Commander Offline** (`app.errand.offline`). It has no INTERNET permission, so Android itself guarantees it never goes online. It's locked to the Offline level and installs alongside the full app.
