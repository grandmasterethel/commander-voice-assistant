# Commander - Voice Assistant

A small, rule-based voice assistant for Android: timers, alarms, music on your chosen app, navigation and everyday phone commands.
No AI, no account, no server. The internet is used only for optional lookups such as weather; the Offline build has no internet permission at all.

Commander is for people who want a dumb voice assistant that does tasks, rather than a genius that can't set a timer or play music. It understands a fixed set of commands and carries them out the same way every time.

This application was written with the help of Claude Code, but does not contain any LLM or AI parts.

The project was called Errand at first; the Kotlin package (`app.errand`) and some class names still use that name. The installed app ID is `io.github.grandmasterethel.commander`.

## Install

Download the APK from the [latest release](https://github.com/grandmasterethel/commander-voice-assistant/releases/latest), or let [Obtainium](https://github.com/ImranR98/Obtainium) install it and keep it updated:

1. Install Obtainium.
2. On your phone, open [Add Commander to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/grandmasterethel/commander-voice-assistant). Or, in Obtainium, tap **Add app** and paste `https://github.com/grandmasterethel/commander-voice-assistant`.
3. Each release has two APKs. Pick `commander-….apk` for the normal app, or `commander-offline-….apk` for **Commander Offline**, which has no internet permission. To make Obtainium always pick the Offline one, set **Filter APKs by regular expression** to `offline` in the app's settings in Obtainium.

Then follow [Setup on the phone](#setup-on-the-phone).

Releases are signed with this certificate (SHA-256), which you can check with AppVerifier or `apksigner verify --print-certs`:

```
91:20:0D:6D:B7:C4:10:75:AD:40:DE:C3:B5:EE:2F:FA:68:8D:11:B1:C8:37:70:3E:BA:74:26:BA:04:3E:8B:9B
```

## Build & install

```sh
. ~/Android/env.sh                 # JDK, Android SDK, Gradle paths
./gradlew testDebugUnitTest        # parser tests
./gradlew installDebug             # build and install to the connected phone
```

Try a command without speaking:

```sh
adb shell am start -n io.github.grandmasterethel.commander/app.errand.AssistActivity --es text "set a timer for 5 minutes"
```

### Release builds

Release APKs are signed with the key named in `keystore.properties` at the project root. That file is never committed:

```properties
storeFile=/path/to/commander-release.jks
storePassword=…
keyAlias=commander
keyPassword=…
```

Without it, `./gradlew assembleFullRelease assembleOfflineRelease` produces unsigned APKs, which is what F-Droid builds and signs itself. Store listing text lives in `fastlane/metadata/android/` (Offline: `app/src/offline/fastlane/`), and draft F-Droid recipes are in `fdroid/`.

To release a version, bump `versionCode` and `versionName` in `app/build.gradle.kts`, add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, commit, and tag it `v<versionName>`.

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

- **Conversions and chance:** units ("how many cups in a litre", "30 degrees in Fahrenheit"), currencies (European Central Bank rates from frankfurter.dev), coin flips, dice and random numbers.
- **Notifications:** "read my messages", "any new messages on Signal", "read my notifications". This needs notification access. After reading a message, Commander asks "Do you wish to reply?". Say yes, wait for the bing, and say your message; Commander repeats it back ("I got '…'. Would you like me to send it?"), and only sends after a second yes. It replies through the messaging app's own notification reply button, as Android Auto and watches do, so it needs no SMS permission and works with WhatsApp, Signal, Google Messages and others. Nothing is sent without that final yes.
- **Journey times:** "how long to get to work", "how far is Leeds". These are answered aloud using OpenStreetMap (Nominatim to find the place, FOSSGIS OSRM for the route). Your location is sent to OpenStreetMap's servers. The answer doesn't include traffic.
- **Place reminders:** "remind me to call Mum when I get home" / "when I leave work". These use Android's own proximity alerts, with no Google location services, so they work in the Offline build too if you save home and work as locations in settings. They need precise location set to "Allow all the time". Android checks location in the background only a few times an hour, so a reminder can arrive a few minutes late.
- **Several commands at once:** "turn on the flashlight and set a timer for 5 minutes", "take me home and then play music". A sentence is split at "and"/"then" only when every part is understood, and never inside free text such as a reminder or a message. Commands that open another app run last.
- **Routines:** in settings, add lines like `good night: set an alarm for 7 am; turn on do not disturb`, then say the name.
- **Message announcements:** in Settings › Speech › Announce new messages, tick your car (or any Bluetooth device). While it's connected, a new message makes Commander ask "New message from Sam. Shall I read it?". Yes reads it, then offers the reply flow. It stays quiet during calls, while you're already talking to Commander, and for old messages re-posted by the app; a burst of messages is announced once. It needs notification access and the Nearby devices permission (to list paired devices). It works best with Commander as the default assistant, which lets it open over the lock screen.
- **In the car:** with a Bluetooth car kit or headset connected, Commander listens through its microphone and replies through its speakers, using the hands-free (call) audio link. With the Nearby devices permission, it also answers the steering-wheel voice button.

Each kind of action has a default-app setting.

**Replies** (Settings › Speech) can be *Spoken* ("Alarm set for 10:00 am"), *Sounds* (a bing when a command worked and an uh-oh when it didn't; answers to questions such as the time or the weather are still read out), or *Silent*. The sounds are generated in code, so there are no audio files.

Testing: `./install.sh` installs only into the test profile (user 10). `./say.sh "what's the weather"` sends a typed command with no spoken reply or sound (the log still records which sound would have played).

## Privacy levels

Settings › Privacy level. Choosing a level sets every default to match and lists what changed.

- **Standard:** uses whatever works best, Google services included.
- **No Google:** no Google speech recognition (including the Pixel's on-device recognizer), search, maps, YouTube, Photos or text-to-speech defaults. Commander picks non-Google apps where one is installed. Web fallbacks go to DuckDuckGo and OpenStreetMap. Apps you choose yourself are still used.
- **Offline:** No Google, plus Commander makes no network requests of its own: no weather, dictionary or YouTube Music lookups, no automatic web search, and only offline speech recognition (Vosk, FUTO Voice Input, or a non-Google on-device recognizer).

There are two builds:

- `./gradlew assembleFullDebug`: the normal app, `io.github.grandmasterethel.commander`.
- `./gradlew assembleOfflineDebug`: **Commander Offline** (`io.github.grandmasterethel.commander.offline`). It has no INTERNET permission, so Android itself guarantees it never goes online. It's locked to the Offline level and installs alongside the full app.

## Licence

Commander is free software under the GNU General Public License, version 3 or later (see `LICENSE`). The bundled Vosk model and the Vosk library are Apache-2.0.
