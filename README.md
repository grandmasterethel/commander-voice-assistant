# Commander - Voice Assistant

A small, rule-based voice assistant for Android: timers, alarms, music on your chosen app, navigation and everyday phone commands.
Contains no AI, LLM or chatbot: commands are matched by plain rules on your phone. No account, no server. The internet is used only for optional lookups such as weather; the Offline build has no internet permission at all.

Commander is for people who want a dumb voice assistant that does tasks, rather than a genius that can't set a timer or play music. It understands a fixed set of commands and carries them out the same way every time.

**Commander was built using AI (Claude Code), for the purpose of escaping the AI assistant on your phone. The app itself contains no AI, LLM or chatbot.**

## Install

Download the APK from the [latest release](https://github.com/grandmasterethel/commander-voice-assistant/releases/latest), or let [Obtainium](https://github.com/ImranR98/Obtainium) install it and keep it updated:

1. Install Obtainium.
2. On your phone, open [Add Commander to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/grandmasterethel/commander-voice-assistant). Or, in Obtainium, tap **Add app** and paste `https://github.com/grandmasterethel/commander-voice-assistant`.
3. Each release has four APKs for phones: the normal app (`commander-…`) and **Commander Offline** (`commander-offline-…`), which has no internet permission, each for two processor types. Nearly every phone wants `arm64-v8a`; `armeabi-v7a` is for older 32-bit devices, such as an Echo Show 5 running LineageOS. Obtainium picks the processor type for you. To make it always pick the Offline app, set **Filter APKs by regular expression** to `offline` in the app's settings in Obtainium.

Commander needs Android 10 or newer (version 1.4.0 and older need Android 11).

Then follow [Setup on the phone](#setup-on-the-phone).

Releases are signed with this certificate (SHA-256), which you can check with AppVerifier or `apksigner verify --print-certs`:

```
91:20:0D:6D:B7:C4:10:75:AD:40:DE:C3:B5:EE:2F:FA:68:8D:11:B1:C8:37:70:3E:BA:74:26:BA:04:3E:8B:9B
```

## Setup on the phone

1. Open Commander and tap **Microphone permission**.
2. Tap **Default assistant** and choose Commander as the digital assistant app.
3. Start Commander the way your phone opens its assistant. Depending on the phone, that's pressing and holding the power button, long-pressing the home button, or swiping in from a bottom corner. Some phones need this turned on in system settings: search Settings for "digital assistant" or "power button".
4. Optional: default apps for music, maps and the rest, the volume-key shortcut (needs the "Commander button trigger" accessibility service), and the wake word.

**About the wake word:** saying "hey commander" uses a lot of battery. Android keeps the low-power listening chip in phones for the manufacturer's own assistant, so Commander has to keep the microphone and main processor running all the time instead. It isn't recommended unless the phone is plugged in, for example in the car or on a desk charger. The power button or gesture costs nothing.

## On a watch (experimental)

> **Test build: use at your own risk.** This has only been run on emulators, never on a real watch, and the Bluetooth connection between watch and phone hasn't been tried on real hardware. It may not connect, may stop working, or may miss things. **Don't rely on its timers and alarms** for anything that matters. It comes with no warranty.
>
> It's out now so people with a watch can try it. This is a first step: further support for watches is planned, guided by what testers report.

Commander for Wear OS, made for the Pixel Watch, is a separate small app. Open it on the watch and speak:

- **With your phone nearby** it's a remote. The watch sends your voice to the phone over an encrypted Bluetooth connection, and Commander on the phone understands it with its own speech model and does what you asked. Reply text appears on the watch. While the phone is locked, anything that would open an app has to wait until you unlock it; timers and alarms are set on the watch instead.
- **Without your phone** the watch handles timers, alarms, sums, unit conversions, the time and date, its battery, coins and dice by itself. For this it uses the watch's own speech recognition, which on a Pixel Watch is Google's; Commander asks it to work offline, but can't guarantee that it does.

The watch app has no internet permission. In languages other than English, the phone needs a downloaded speech model (Settings › Language and listening) to understand the watch; otherwise the watch uses its own speech recognition then too.

### Installing it

You need a Wear OS 3 or newer watch paired with your phone, Commander 1.4.0 or newer on the phone, and a computer with [adb](https://developer.android.com/tools/releases/platform-tools). Obtainium can't install to a watch.

**On the watch**

1. Open **Settings › System › About** (then **Versions** on some watches) and tap **Build number** seven times.
2. In **Settings › Developer options**, turn on **ADB debugging** and **Wireless debugging**. The watch and computer must be on the same Wi-Fi.
3. In **Wireless debugging**, tap **Pair new device**. It shows an address and a code.

**On the computer**, run these. The addresses below are made-up examples: replace them with the ones your watch shows. The address for `connect` is on the main Wireless debugging screen, and its port is different from the pairing one.

```
adb pair 192.0.2.10:37000
adb connect 192.0.2.10:41000
adb -s 192.0.2.10:41000 install commander-watch-0.1.0.apk
```

**On the phone**

4. Make Commander the default assistant, or Android won't let it open apps for the watch.
5. In Commander's settings, open **Car and Bluetooth** and tap **Watch** (in 1.4, Watch is on the main settings page), allow Nearby devices, and choose your watch. Only that watch can send commands.

Then open Commander on the watch, allow what it asks for, and speak. Turn **Wireless debugging** off again when you're done. To remove the app, uninstall it on the watch like any other.

### Telling me how it went

[Open an issue](https://github.com/grandmasterethel/commander-voice-assistant/issues/new) and say what worked as well as what didn't. Please include your watch model and Wear OS version, your phone model and Android version, and what you said and what happened. The most useful things to know:

- Does it connect to your phone, and how long does that take?
- Does it understand you, both with the phone nearby and with the phone's Bluetooth off?
- Do timers and alarms ring, on your wrist and on the charger?

## What you can say

Besides timers, alarms, music and navigation, Commander also handles the following. In the app, **Things you can say** lists example phrases.

- **Phone controls:** flashlight, volume, brightness, Wi-Fi, Bluetooth, NFC and other settings panels, silent/vibrate, camera, screenshot, lock screen, battery level.
- **People:** calls, texts, chat messages and email.
  - **Texts:** "text Bob" or "send an SMS to Bob" uses your **Text messages (SMS)** app.
  - **Chat apps:** "message Bob" or "send a message to Bob" uses your **Messenger** (Signal, WhatsApp, Telegram, Facebook Messenger, Instagram, Kik and others).
  - **Naming the app** always wins: "send a Telegram message to Bob", "…on WhatsApp".
  - **What to say:** if you leave the message out, Commander asks "What's the message?" and listens for it.
  - **Sending it yourself** (the default): the message opens ready for you to press send.
    - SMS and WhatsApp open with the message filled in.
    - Signal and Telegram open at the chat, with the message copied to paste.
    - Other chat apps open their share screen, where you pick the person.
  - **Send messages for me** (a setting): Commander reads the message back ("I got '…'. Send it to Bob?") and sends it when you say yes.
    - Texts are sent directly. This needs the SMS permission.
    - Chat apps don't let other apps send messages, so this only works as a reply to a notification from that person.
  - **Calls** open the dialer, unless "Place calls directly" is on.
  - **Two people with the same name:** Commander asks "Which Bob: Bob Smith or Bob Jones?" Answer with the surname, the full name or "the second one".
- **Calendar, reminders and notes:** create events, read today's agenda, find your next meeting, set reminders (Commander's own notifications), and send notes and lists to your notes app.
- **Answers:** the time and date, arithmetic, weather (open-meteo.com), definitions and synonyms (dictionaryapi.dev), plus web and image search. Anything Commander doesn't recognise falls back to a web search.
- **Apps and web:** open apps or settings pages, go to websites, find YouTube videos, show your photos, search the app store, show maps and nearby places, and preview a route.

- **Days until:** "how many days until Christmas", "how many sleeps till Easter", "when is Thanksgiving", "how many days since Halloween", or any date ("how many weeks until March 3rd").
- **Sunrise and sunset:** "when is sunset", "what time is sunrise tomorrow", "when does it get dark". Worked out on the phone for where you are (or your saved home), with nothing sent anywhere.
- **Spelling:** "how do you spell necessary" spells the word out letter by letter.
- **Translating:** "how do you say thank you in Spanish", "translate where is the station into French". Uses the MyMemory service (mymemory.translated.net); not at the Offline privacy level.
- **Stopwatch:** "start a stopwatch", "what's the stopwatch at", "stop the stopwatch". It runs in a notification with its own Stop button.
- **Parking:** "I parked here" (or "I parked on level 3") saves where you are; "where did I park" says how far away the car is and how long ago you left it, and shows it on the map; "take me to my car" gives walking directions.
- **Taxis and rides:** "call me a cab", "get me a taxi to Times Square", "I need a ride to 123 Main Street", "get me an Uber home". Opens your taxi app (Settings › Apps › Taxis and rides, or the one you name: Uber, Lyft, Waymo, Curb, Bolt, Cabify, and others such as FREE NOW, Grab, DiDi, Ola and Careem). Uber and Lyft open with the destination filled in, ready to check the price and confirm; nothing is booked without you.
- **Things to remember:** "remember that my locker is 42", "remember I put the spare key under the blue pot". Ask later ("what's my locker number", "where's the spare key"), or say "what do you remember", "forget my locker", "forget everything". These stay on the phone. A question Commander can't match to anything you told it carries on as before (Home Assistant, then a web search).
- **What's playing:** "what's playing" names the song this phone is playing (any music app that shows a media notification; this needs notification access). If nothing is playing here, it opens your song recognition app to listen to music around you, as "what song is this" does. In the Offline privacy level it only names what this phone is playing.
- **Stops on the way:** when you ask for directions and a place reminder is near the route ("buy eggs at the supermarket"), Commander asks whether to stop there on the way.
- **Conversions and chance:** units ("how many cups in a litre", "30 degrees in Fahrenheit"), currencies (European Central Bank rates from frankfurter.dev), coin flips, dice and random numbers.
- **Notifications:** "read my messages", "any new messages on Signal", "read my notifications". This needs notification access. After reading a message, Commander asks "Do you wish to reply?". Say yes, wait for the listening tone, and say your message; Commander repeats it back ("I got '…'. Would you like me to send it?"), and only sends after a second yes. It replies through the messaging app's own notification reply button, as Android Auto and watches do, so it needs no SMS permission and works with WhatsApp, Signal, Google Messages and others. Nothing is sent without that final yes.
- **Journey times:** "how long to get to work", "how far is Leeds". These are answered aloud using OpenStreetMap (Nominatim to find the place, FOSSGIS OSRM for the route). Your location is sent to OpenStreetMap's servers. The answer doesn't include traffic.
- **Place reminders:** "remind me to call Mum when I get home" / "when I leave work" fire once. They use Android's own proximity alerts, with no Google location services, so they work in the Offline build too if you save home and work as locations in settings.
- **Address reminders:** "remind me to drop off the keys when I get to 123 Fake Street", "…when I leave 123 Fake Street", "…when I get to Sam's house". These fire once; say "whenever I'm at" for every visit. Commander looks near you first and reads back the address it found, town included. If the map only has the street, or the match is a long way off, it asks first. "Sam's house" and "Sam's office" use the home and work addresses in your contacts. The address (not the name) is sent to OpenStreetMap to find it, so this needs online lookups.
- **Repeating place reminders:** "remind me to buy eggs when I go to the supermarket", "if I go near a CVS, remind me to pick up my prescription", "remind me to return the books when I'm at the library on Main Street". Commander finds the nearest matches with OpenStreetMap's search (a kind of shop, a chain, or one place) and reminds you every time you arrive, until you tap **Done** on the notification. Swiping it away doesn't stop it. When you travel elsewhere, it looks for the nearest matches again.
- **Journey reminders:** "remind me to start dinner when I'm an hour away from home", "…when I'm 20 minutes from work". Commander checks your travel time every 10 to 60 minutes while one is set (more often as you get close), using OpenStreetMap routing, and reminds you each trip until you tap Done. Settings › Place reminders lists them all and stops any of them.
- **About place reminders:** they need precise location set to "Allow all the time". Android checks location in the background only a few times an hour, so a reminder can arrive a few minutes late, and a very short stop can be missed.
- **Several commands at once:** "turn on the flashlight and set a timer for 5 minutes", "take me home and then play music". A sentence is split at "and"/"then" only when every part is understood, and never inside free text such as a reminder or a message. Commands that open another app run last.
- **Routines:** in settings, add lines like `good night: set an alarm for 7 am; turn on do not disturb`, then say the name.
- **Message announcements:** in Settings › Speech › Announce new messages, tick your car (or any Bluetooth device). While it's connected, a new message makes Commander ask "Signal message from Sam. Read it?". Yes reads it ("Sam says: … Wanna reply?"), then offers the reply flow. For the next 10 minutes after you listen or reply, Sam's new messages are read straight out. Saying no twice in a row offers to mute that conversation for 10 minutes. It stays quiet during calls, while you're already talking to Commander, and for old messages re-posted by the app; a burst of messages is announced once. It needs notification access and the Nearby devices permission (to list paired devices). It works best with Commander as the default assistant, which lets it open over the lock screen.
- **In the car:** with a Bluetooth car kit or headset connected, Commander listens through its microphone and replies through its speakers, using the hands-free (call) audio link. With the Nearby devices permission, it also answers the steering-wheel voice button.
- **Music while you talk:** Settings › Speech › Music while I'm speaking lowers or pauses other audio for the whole conversation, listening included, and brings it back a moment after the card closes.

Each kind of action has a default-app setting.

**Voice** (Settings › Speech › Voice): the phone's own voice, or a Piper voice you download yourself. *Browse voices* lists the voices packaged by the sherpa-onnx project, character voices such as GLaDOS included, in Commander's language first (tick *All languages* for the rest: any voice can read any language). "High" voices that also come in a lighter version are left out: on a phone they take longer to work out a sentence than to say it. Voices run on the phone, and Commander suggests none of its own: check each voice's licence.

**Replies** (Settings › Speech) can be *Spoken* ("Alarm set for 10:00 am"), *Sounds* (a bing when a command worked and an uh-oh when it didn't; answers to questions such as the time or the weather are still read out), or *Silent*. The sounds are generated in code, so there are no audio files.

**Accessibility** (Settings › Accessibility): a full-screen card with large text, and how Commander replies. It also follows Android's own settings by itself: text size, *Time to take action*, and TalkBack. With TalkBack on, Commander waits for it to finish before listening, and the card stays open for a minute after a reply. If you use a screen reader, please open an issue about anything that doesn't work as you'd expect.

## Languages

Commander speaks and understands **English, French, Italian, Spanish, German, Dutch, Portuguese and Swedish**: screens, settings, spoken replies, help, and the voice commands themselves ("mets un minuteur de 5 minutes", "ricordami di chiamare la mamma quando arrivo a casa", "¿qué tiempo hará mañana?", "weck mich um halb sieben", "kun je de zaklamp aanzetten", "me acorda às sete", "väck mig kvart i åtta"). Portuguese is written in Brazilian Portuguese, and the commands also understand European Portuguese. It follows the phone's language; Settings › Language picks another one for Commander alone. The translations are built in.

For speech recognition, Commander uses **Kroko** (by Banafo, CC BY-SA), a streaming model that runs on the phone. It replaces Vosk, which Commander used before 1.2: Kroko is far more capable. A small English Kroko is built in, and on first launch Commander offers to download the newer Kroko for its language (117–120 MB, every language including English). The models come from Commander's own release, checked against the checksums in [docs/MODELS.md](docs/MODELS.md). Without a downloaded Kroko, Commander uses the phone's own recognizer, then (in English) the built-in one. The wake word uses a separate, small keyword spotter. The **offline edition** carries the newer English Kroko in the app itself (which makes its APK about 144 MB) and uses it by default. The wake word is English-only for now. Any downloaded voice can read the replies, whatever its language: a Swedish voice can speak English.

## Home Assistant

Settings → Smart home → **Connect to Home Assistant**. Enter the address you open Home Assistant with (and, optionally, a second one, such as a home address and a Tailscale address), plus a long-lived access token (in Home Assistant: your profile → Security → Long-lived access tokens). The token stays on the phone and is only sent to your server. Then choose:

- **Control your home by voice.** Anything Commander doesn't recognise goes to Home Assistant's Assist first, for example "turn on the bedroom lamp", "turn off all the lights" or "which lights are on". If Assist doesn't understand either, Commander carries on as usual (a web search, if that's on). Entities need to be exposed to Assist in Home Assistant, and aliases there ("Fridge") help it match what you say.
- **Read out Home Assistant alerts.** Notifications from the Home Assistant app are read aloud, with no question, while a device chosen under "Announce new messages" is connected.

Not available in the offline build or at the Offline privacy level. Plain `http://` addresses are allowed for servers on your own network.

## Tasks.org

*Coming in the next version, after 1.5.0.*

If you keep lists in [Tasks.org](https://tasks.org) (15.12 or later), Commander can use them directly: Settings › Apps › Lists › **Tasks.org**. Allow it, then choose which lists are your to-do list and shopping list.

- "Add call the plumber to my to-do list", "add nails to the hardware list" (any list, by its name)
- "Add pay rent to my to-do list for Friday", "…due tomorrow at 5 pm". With a time, Tasks.org reminds you then.
- "What's on my to-do list?", "what's on my to-do list for tomorrow?", "what's due today?", "what's due this week?", "what's overdue?"
- "Mark call the plumber as done", "take nails off the hardware list"

It all happens on the phone, so it works in the offline build too. Tasks.org does any syncing, with whichever account you've set up there. Its interface for other apps is new and may still change, so please open an issue if this stops working after a Tasks.org update.

## Nextcloud

Settings › **Nextcloud**. Enter your server's address and tap Log in: Nextcloud opens in the browser, you log in and allow Commander, and Nextcloud gives Commander its own app password (revoke it any time in Nextcloud under Settings › Security). You can also type an app password instead. Commander then adds to your lists directly, without opening an app:

- **Shopping lists** in the [Shopping List](https://github.com/otherworld-dev/Shopping-List) server app. "Add 2 litres of milk to my shopping list" goes to the list you choose under Apps › Lists, and the server works out the quantity and the shop area. Lists can be shared with your household in Nextcloud, and everyone sees them in the [Shopping List for Nextcloud](https://f-droid.org/packages/dev.otherworld.shoppinglist/) app.
- **Pantry checklists** in [Pantry](https://github.com/chenasraf/nextcloud-pantry), a household app with its own [Android](https://f-droid.org/packages/dev.casraf.pantry/) and [iPhone](https://apps.apple.com/app/id6762161619) apps. Pick a Pantry checklist as the shopping list, or say its name: "add paper towels to the Costco list".
- **To-do lists** in Nextcloud Tasks (any CalDAV task list): "add call the plumber to my to-do list", "add pay rent to my to-do list for Friday". These sync to Tasks.org or jtx Board through DAVx⁵, and can be shared with other Nextcloud users.
- **Other lists by name**: "add nails to the hardware list" finds a shopping or task list called Hardware.
- **Reading and ticking off:** "what's on my shopping list" reads what's left to get; "how many items on my shopping list" just counts them; "cross milk off my shopping list" ticks it off; "take bread off the shopping list" removes it. "My list" on its own means the shopping list. Pantry items you add by voice go into the category Pantry last used for them (so "milk" lands in your dairy aisle), and an item that's already ticked off is put back on the list instead of added twice.
- **Nextcloud Notes** can be chosen as the notes app: "take a note…" makes a note, and a list with no other home becomes a note with one line per item.

Not available in the offline build or at the Offline privacy level.

## Privacy levels

Settings › Privacy level. Choosing a level sets every default to match and lists what changed.

- **Standard:** uses whatever works best, Google services included.
- **No Google:** no Google speech recognition (including Google's on-device recognizer), search, maps, YouTube, Photos or text-to-speech defaults. Commander picks non-Google apps where one is installed. Web fallbacks go to DuckDuckGo and OpenStreetMap. Apps you choose yourself are still used.
- **Offline:** No Google, plus Commander makes no network requests of its own: no weather, dictionary or YouTube Music lookups, no automatic web search, and only offline speech recognition (Kroko, FUTO Voice Input, or a non-Google on-device recognizer).

**Commander Offline** is a separate app with no internet permission, so Android itself guarantees it never goes online. It's locked to the Offline level and installs alongside the normal app.

## Building from source

You need JDK 17 or newer and the Android SDK (Android Studio installs both). Then:

```sh
./gradlew testFullDebugUnitTest    # unit tests
./gradlew assembleFullDebug        # normal app:  app/build/outputs/apk/full/debug/
./gradlew assembleOfflineDebug     # Offline app: app/build/outputs/apk/offline/debug/
```

Debug builds are signed with your own debug key, so they can't update a release install, or the other way round. To try a command without speaking:

```sh
adb shell am start -n io.github.grandmasterethel.commander/app.errand.AssistActivity --es text "set a timer for 5 minutes"
```

The project was called Errand at first; the Kotlin package (`app.errand`) and some class names still use that name.

### Layout

- `command/` — the parser (pure Kotlin, unit-tested) and the `Command` model.
- `CommandExecutor` — hands commands to the clock, music and maps apps via standard Android intents.
- `speech/` — recognizers: phone's on-device, FUTO Voice Input (Whisper), and Kroko (small English built in, newer per language downloadable) plus other optional models (VoxNexus 24M, Parakeet 110M), run with sherpa-onnx; text-to-speech, including downloadable Piper voices (Voices.kt, OnnxMeta.kt).
- `assistant/` — the VoiceInteractionService that makes Commander selectable as the digital assistant.
- `wake/` — wake-word foreground service, using sherpa-onnx's keyword spotter (a small model in `assets/kws`).
- `keys/` — accessibility service for volume-key triggers.

The bundled offline model is vosk-model-small-en-us-0.15 (Apache 2.0). The bundled keyword-spotting model is sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01 (Apache 2.0).

## Licence

Commander is free software under the GNU General Public License, version 3 or later (see `LICENSE`). The built-in small English Kroko (Banafo) is CC BY-SA 4.0. sherpa-onnx (k2-fsa, included as its release AAR in `app/libs`) is Apache-2.0. The optional downloadable models are not part of Commander and keep their own licences: Parakeet 110M and NeMo FastConformer (NVIDIA) are CC BY 4.0; Kroko English is CC BY-SA 4.0; VoxNexus 24M is under the VoxNexus ASR Community License (free for personal use; Powered by VoxNexus). Downloadable voices are chosen by you, not included with Commander, and keep their own licences.
