# Speak for Me: the developer guide

An app that listens to a conversation between two people who do not share a language: any two of English, Hindi, Bengali and Malayalam. It shows and tells you what they say, and says in their language what you say. How it looks: [../DESIGN.md](../DESIGN.md).

## Build and test

Run in this folder. It needs JDK 21 and the Android SDK. `--offline` works once everything has been downloaded.

| What | Command | Result |
|---|---|---|
| The app | `./gradlew :app:assembleRelease` | `app/build/outputs/apk/release/app-release.apk` |
| Android's own check | `./gradlew :app:lintRelease` | `app/build/reports/lint-results-release.txt` |
| Tests of the logic | `./gradlew :core:test` | `python3 core/results.py` |
| Tapping through every screen | `./gradlew :shots:test` | `python3 core/results.py 'shots/build/test-results/test/*.xml'` |
| Pictures of every screen | `./gradlew :shots:run` | `../design/snapshots/` |

Put several in one command and they run side by side. Never run two Gradle commands at once: they wait for each other.

**Tests on the phone itself:** `./gradlew :app:assembleProbe` builds the same optimized app with a small extra door that only the cable can use (`app/src/probe/`). It opens every page, types, translates under pressure and reports in the phone's log under "Probe". Never give that build to anybody.

The translation engine in `native/` is built by hand after a change: `KT_LAB=<folder with the test models> bash native/build.sh`.

**Signing.** Without anything else the app is signed with your computer's test key. For a release, `local.properties` names a file with the real one: `signing=/path/to/key.properties` (with `storeFile`, `storePassword`, `keyAlias`). Neither ever goes into the repository. An update installs over the old app only when both carry the same signature.

## What is where

| Folder | What it does |
|---|---|
| `core/` | Everything that can be tested without a phone: who is speaking, when a sentence is over, hearing and translating on the phone, everyday talk, the connection to Google, prices, Malayalam in English letters, phrases |
| `ui/` | All screens. The app and the pictures are made from the same files |
| `app/` | What only a phone has: microphone, loudspeaker, notification, quick settings, translations on top of other apps, storage |
| `native/` | The small C++ engine that translates on the phone |
| `shots/` | Draws the pictures and taps through the screens on the laptop |

## How a sentence travels

1. The microphone delivers 32 ms at a time. **Silero VAD** says whether somebody is talking, and `Front` (`Sound.kt`) whether it is the person in front of the phone.
2. At every short pause, what was said so far goes to **SraVaani 1.5** (`Hearing.kt`). It writes the words and says which language they are. Long talk is cut at pauses into pieces, and finished pieces are never heard again.
3. `Clauses.kt` cuts the words into sentences, because nobody speaks full stops. `Care.kt` puts everyday talk into words the translator knows ("brother", "half past five", a polite request, an English word in the middle), and **IndicTrans2** (`Bridge.kt`, `native/bridge.cpp`) translates sentence by sentence.
4. **Smart Turn** listens to the melody of the voice and says whether the sentence is over. Then it waits half a second, or 0.9 seconds if it is not sure. The translation is usually finished by then.
5. The phone's own voice says it, sentence by sentence. While the phone speaks it does not listen, so it never translates itself.

Without the download, and with a Google key, **Gemini Live Translate** does steps 2 and 3: the sound goes there twice, once into each language, and as soon as the language is clear the other line is closed.

## The engine on the phone

| Part | Good to know |
|---|---|
| Files | `Packs.kt` lists every file with its size and checksum. `hear` 502 MB, `indic-indic` 337 MB, `indic-en` + `en-indic` 525 MB. For tests they can go in by cable: `/sdcard/Android/data/<app id>/files/packs/` |
| Hearing | `assets/hear/plan.onnx` is a graph of our own that reads the weights of the downloaded encoder and needs less work for the same result |
| Translating | `native/bridge.cpp` reads the weights straight from the file (memory mapped), so Android can take that memory back and give it again |
| Fast cores | An app that is not on the screen only gets the four slow cores, unless its threads ask for the fast ones: `native/cores.cpp` |
| Limits | After 0.6 s only the best way is finished, after 5 s it gives up. Rubbish that repeats itself is cut (`loops`). A translation nobody needs any more is stopped (`Bridge::stop`) |
| Checked sentences | `core/src/test/resources/everyday.tsv`: from, to, text, and what the answer has to contain. After changing a rule, always try sentences the rules have never seen, too |

**A whole conversation on the phone without installing anything and without a sound:** `PHONE=<serial> bash phone-test/bench.sh <app-probe.apk> talk=<name>` plays a recording from `/data/local/tmp/sfm/` in real time through the same code as the app and prints when each sentence was heard, translated and would have been spoken.

| Conversation (29 December 2026, 39 to 40 °C) | From the last word to the first sound |
|---|---|
| Computer voices, canteen: crowd 15 to 20 dB quieter | 1.0, 0.6, 1.2, 0.6 s |
| Computer voices, market: crowd 6 to 10 dB quieter | 0.8, 2.3, 2.1, 0.9 s, and one sentence was not said (repaired afterwards: `whatWasUnderstoodOnceIsNotLost`) |
| Real people (FLEURS), crowd 18 dB quieter | 1.5, 1.6, 1.1, 1.1 s |

Sound is never stored. The history is off until you switch it on. It holds text only and stays on the phone.

## Good to know on a Xiaomi phone

- **Installing by cable:** the phone shows a pop-up and closes it after about 10 seconds. If nobody taps Install, the answer is `INSTALL_FAILED_USER_RESTRICTED`, which looks like a refusal but is only a timeout.
- **The cable cannot press buttons** on the phone, so every tap in a test is done by hand.
- **"Stay awake" opens Xiaomi's own battery page.** The right choice there is "No restrictions". A second tap in the app asks Android itself.

## Testing on the phone

`android/phone-test/` needs the test build (`app-probe.apk`) and an unlocked phone on the cable. With several phones connected, `export PHONE=<serial>` says which one. The recordings are not in the repository: `make-stories.sh` makes them from `stories.txt`. `when-ready.sh <apk> test.sh` waits for the phone, offers the app (tap Install within 10 seconds) and starts the round. `talk.py` plays a landlord (Malayalam) and a newcomer (Bengali) from the laptop's loudspeaker, and the phone interprets between them out loud. `talk.py me` plays only the landlord, so a real person can answer. `talk-report.py` measures at the phone's own microphone how long each answer took and whether a voice had holes in it. Put the release build back afterwards.

## Things that broke once

- **A sentence was understood, shown, and never said (29 December 2026).** In a loud market the app listened to the same sentence again with more of the crowd in it, understood nothing the second time, and threw the first result away. What was understood once is kept now, and only what came after it is heard again (`whatWasUnderstoodOnceIsNotLost`).
- **A sentence was said twice, the next one not at all.** The second listening heard one sentence where the first had heard two, and the app counted sentences by number. Now it compares the words that were already handed over (`whatIsHeardDifferentlyTheSecondTimeIsSaidOnce`).
- **"The gate closes at ten" became "the gate goes away".** English words are heard in English letters, and the translator knows them far better in the letters of the language. `Care.ownLetters` writes the common ones that way.
- **"Shall I make it less spicy?" became "less itching", "less chicken" and "chilly".** The translator does not know the Malayalam word for hot food (`എരിവ്`). `Care.kt` says "chilli" instead and puts the right word into the answer. Found with 60 sentences the rules had never seen; 8 of them were wrong.
- **Answers took 1.4 to 5.7 seconds.** Translations of half sentences that nobody needed any more kept the fast cores busy, sentences were glued together by commas, and the first one found everything cold. Now old work is stopped, sentences are cut at their verbs, and one short sentence is worked through as soon as the app opens.
- **The real-time tests fail when a build runs at the same time.** `LiveTest` and `LongVoiceTest` measure time. Run the logic tests alone.
- **"You exceeded your current quota" in a normal conversation (29 December 2026).** The published limit is 20,000 input tokens a minute; Google had counted about 2,000 in all when it refused. What it really counts is not known. The app had opened 14 connections in under two minutes: about two for every sentence, and more because it gave up a line after 3 silent seconds although Google was only slow. Now a line that has not answered yet gets 6 seconds, and after a refusal every pause is longer (2 to 16 seconds). `Live.complaint` keeps Google's own words and the number of connections in the last minute; the app writes them to the log (`adb logcat -s SpeakForMe`).
- **After all the repairs it still crackled (29 December 2026).** The breaks are already in the voice that Google sends: it freezes and fades for 0.1 to 0.3 s. [Another developer](https://discuss.ai.google.dev/t/gemini-3-5-live-translate-preview-first-translated-word-distortion-bug/179033) cured that in the model before this one by sending 4 seconds of silence first, and our own recordings pointed the same way (frozen at the start: 19 of 34 phrases on young connections, 2 of 8 on older ones). But tried directly, with 4 sentences, it did not help: 1 of 4 voices froze on a new connection and 2 of 4 after 5 seconds of silence, and the older model froze as well (1 of 3 and 1 of 4). So there is no known way to get a clean voice from Google. The same model also [says earlier sentences again or mumbles](https://discuss.ai.google.dev/t/bug-gemini-4-live-translate-audio-replays-previous-turn-mumbles-on-repeated-sentence-prefixes-outputtranscription-is-right/212159) while its text is right. So only the text is used now, and the phone's own voice says it (`Talk.Rules.own`), sentence by sentence while the text is still coming in (`Talk.Bits`). Google's voice is kept in reserve for a language the phone has no voice for. Not solved by this: the model [loses the first word after a long pause](https://discuss.ai.google.dev/t/bug-gemini-4-live-translate-drops-or-misrecognizes-first-words-after-pauses-regression-from-3-5/215384).
- **A scratch at the beginning of some voices (29 December 2026).** Two causes, both in the sound that the app itself sent to the loudspeaker; the loudspeaker added nothing (recorded with the phone's microphone, 7 voices compared with what was sent).
  1. *The mended places scratched.* `Mender` cut out Google's stuck bits, but filled the seam with one swing of the voice, repeated: a small jump every time, 10 to 35 dB of treble above the voice around it. Google is late most often at the beginning, so 6 of 9 voices had it in their first 1.2 s. The seam now goes on with the stuck sound itself, brought back to its old loudness. `theSeamDoesNotScratch` fails with the old one.
  2. *Ticks of the lips and breathing in.* Google's voice opens its mouth before it speaks: one or two ticks, or up to 0.47 s of breath, turned up 1.8 times. `Hand.lead` finds the first word, and the voice begins there. A consonant that hangs together with the word stays, and so does everything loud.
  - Checking this on the phone: the app has to be on the screen, or Android gives it a silent microphone, and every number looks perfect. Look at the loudest sample first. And play a voice several times: a noise in the room looked exactly like a crackle once.
- **Words broke in the middle: "gho...or" (29 December 2026, found by ear).** Not the network, not the loudspeaker: it was already in the sound that Google sends. When Google's voice is not ready in time, its servers repeat the last few thousandths of a second, quieter each time, for up to 0.4 s, and then go on with the word. About once in every 2 to 5 seconds of voice. `Mender` finds these places (no person repeats a sound exactly), cuts them out and joins the word in step with the voice. A talk of 8 sentences on the phone: 32 places in what Google sent, 5 left, none over 0.1 s, and nothing missing in what the phone's microphone heard of the loudspeaker. Looking for holes, clicks and hiss had missed it for hours: **compare what was sent with what a word should sound like, not only with what was played.**
- **A burst of noise after every voice.** On a Xiaomi with HyperOS 3, media goes through Dolby, which stops and starts again at every sentence. For a day the voice left as an assistant's voice (`USAGE_ASSISTANT`) and went past Dolby, see the next point why not any more. An always-open loudspeaker was tried as well and made the ends worse.
- **At full power without anybody knowing (29 December 2026).** This Xiaomi has a volume slider of its own for assistants. It stood at 15 of 15 while the normal one stood at 9, so the voice always came out at full power, and the small loudspeaker broke up in the first quarter of a second of a loud sentence: in both recordings at 15 of 15, in none of the four at 8 or 9 of 15. The voice is now sent as a guiding voice (`USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`), which follows the normal slider. What lies below 200 Hz (40 percent of the power) stays away from the loudspeaker, because it cannot play it anyway.
  - Checked afterwards at 13 of 15, Bengali, Hindi and English: 5 of 5 voices without a single broken spot, 26 to 27 dB voice over dirt, the first half second as clean as the rest.
  - `phone-test/compare.sh` plays the same sentence with different settings and writes down where the volume stands each time. The first comparison was worthless because somebody had pressed the volume key in the middle of it.
- **Slow answers when somebody talks without a pause.** It waited for the end before it began to listen: 3.3 s after the last word. Now it listens every 3 s to what was said so far, and finished sentences are translated and voiced meanwhile. In the next test nine of ten answers began 0.8 to 1.1 s after the last word.
- **The voice itself came late (1.6 to 3 s after the last word).** Android puts a voice to sleep when it is not needed for a while: 1.1 to 1.3 s for the next Hindi or English sentence instead of 0.2 s. The app now wakes the voices up when somebody begins to talk (`PhoneVoice.wake`). And the loudspeaker, which needs a quarter of a second, wakes up when the sentence is over, not when the voice is ready (`Mouth.expect`).
- **Three times slower behind another app, but only in the test.** Android's background group has just the four slow cores. With its listening note the app keeps all eight (`phone-test/behind.sh`: 0.31 to 0.39 s in front, 0.33 to 0.45 s behind the home screen). The first tests ran without that note, and got a silent microphone, too.
- **1.6 GB of memory after changing the languages.** Both translators stayed open. The unused one is now closed 20 s later.
- **Harsh s and ch.** Google's general voices ("Kore") say them as loud as the vowels. `Calmer` turns only that part down, and the voices made for each language (`Live.native`) do it less.
- **In a crowd it never answered.** Somebody was always talking, so the silence it waited for never came. `Front` tells the voice in front of the phone from the others: with 8 people talking 8 to 20 dB quieter it now notices the end of all 8 test sentences. Checked with mixed sound, not yet in a real market.
- **The other person's sentence was said in the wrong direction.** Google called Bengali letters Malayalam. The letters decide now (`count` in `Live.kt`). And Google is not given the earlier sentences any more: it repeated them.
- **Words without a voice.** Google sometimes sends only the text. Then the phone's own voice says it (`speakIt`).
- **An internet that always stumbles.** The player remembers how late the last voice came (`hold`) and begins that much later.
- **The voice crackled and broke up (29 December 2026).** Four causes, all on the phone, none on the laptop:
  1. *The loudspeaker was switched off and on in the middle of a sentence.* Google said "that was all" and then sent more, in pieces of a quarter of a second. After every piece the app stopped Android's player and opened a new one: 13 times for 4 voices, eight of them in one sentence. The same happened when what was left of another voice came in between. Now one voice has one player: on once, off once (`Player.opened` counts it, `oneVoiceOneLoudspeaker` and `morePiecesAreOneVoice` test it).
  2. *Google only translates while sound comes in.* The app stopped sending after the last word, so Google froze: endings were missing, a scrap of the next word came out as a crack, and the rest came out in the next person's sentence. Now the line gets silence until the translation is finished (`LiveSession.keepGoing`).
  3. *No reserve.* Google's sound comes in bits. The player now waits until it has 700 ms (`Player.cushion`). A simulation with 11 real voices: 300 and 500 ms leave holes, 700 does not.
  4. *Android's LoudnessEnhancer on top of a voice that is already loud.* Removed.
- **It still cracked at the beginning of a sentence (29 December 2026, later).** Two causes:
  1. *The first word was turned down at once.* The voice started at the highest setting (2.4 times) and dropped by 16 to 53 % within 5 ms at the first loud sound, in all 20 real voices recorded that night. `Hand` now looks 0.3 s ahead and changes by 3 % at most (`theFirstWordDoesNotCrack`).
  2. *The loudspeaker was still asleep.* It is now opened as soon as the first piece of voice arrives and gets silence until the voice begins. It is also no longer named to Android unless something else is connected, because that made Android build the player a second time for every voice.
- **A bad network.** A voice that breaks off in the middle of a word doubles the reserve (700 ms, up to 2.5 s), also for the next voices, and it goes down again when the network is good. A line on which nothing arrives for 3 seconds is replaced and the sentence is sent again, because a dead mobile network does not say that it is dead. Tested with a network that freezes for 1.2 s after every 1.8 s.
- **Words lost when somebody answers quickly.** What came of the old sentence in the first second of the new one was counted as the new one's and dropped. `settle` gives it back.
- **Do not ask `wanted()` while holding the lock of a line.** It waits for the interpreter, and the interpreter may be waiting for the line. The tests froze.
- **Whole sentences were not heard.** The microphone setting made for speech recognition gave 28 to 37 dB and 3 of 8 sentences. The one made for phone calls (`VOICE_COMMUNICATION`) gave 58 to 60 dB and 8 of 8.
- **The phone talked over people** when the rest of a translation arrived late. `Talk.mustWait` now counts from the moment there is something to say.
- **Bengali was taken for Malayalam.** The line out of Malayalam writes Bengali as Malayalam now and then, and writes more of it than the other line. But the line that expects Bengali only wrote Bengali letters when it was Bengali, so those decide (`settle` in `Live.kt`). The other line counts too when it wrote at least eight Bengali letters and fewer Malayalam ones: later that day the line into Malayalam took 2 of 14 Bengali sentences for Malayalam, and the other one had written both in Bengali (`MisheardTest`). When both are wrong, Google says nothing, and the app asks you to say it once more. Telling Google the two languages as a setting (`languageCodes`) changed nothing. Measured with computer voices only. Hindi and English still go by the number of letters, then by "people take turns".
- **The voice stopped midway, and the phone was deaf afterwards (29 December 2026).** Android's sound player reports position 0 as soon as it is stopped. The app stopped it first and asked for the position afterwards, so it believed that nothing had been played yet and waited for the whole length again: 14.7 seconds after a voice of 14.5 seconds. The pretend loudspeaker in the tests kept its counter, so every test passed. It now behaves like Android's. **A stand-in in a test has to copy the bad habits of the real thing too.**
- **Long translations were cut off.** There was a limit of 9 seconds after the last word, and a pause by Google in the middle counted as the end. `LongVoiceTest` now checks a voice of 14 seconds, long pauses, somebody talking in between, Stop, and going on after a breath.
- **The swap arrow was only a picture.** On the Talk page it now chooses who is speaking. On the Type page the first English letter used to turn the direction back (`Way` in `Words.kt`).
- **The app closed itself after the first spoken sentence (28 December 2026).** The release build removes every Kotlin field that nobody reads. One of those fields was the only thing that kept the translation files open, so Android closed them and the engine read from nowhere. Now the engine holds its files itself (`native/jni.cpp`), and `theEngineHoldsOnToItsFiles` in `core` checks it. The laptop tests could not see this, because they do not run the shrunk app. That is why the test build above exists.
- **Google's live voice never stops.** While a line is open Google sends sound without a break, and between the words that is silence: 64 kB a second on every line. The first version played it. The answer came late, the phone stayed deaf for seven seconds after it had spoken, and one short test used 20 MB. Now `Tight` in `Sound.kt` lets only the words through, and the lines are closed soon. The stand-in for Google in the tests behaves the same way.
- **The last word of a sentence came out in the next one.** That happens on a line that was cut off in the middle, so such a line is never used again.
- **Malayalam was written into the code in thirty places.** Since 29 December 2026 `Both` in `Lang.kt` holds the two languages, and `Both.who` says whose words a text is. Nothing else may ask "is it Malayalam?", except where it is really about Malayalam: its English spelling, and the line into Malayalam that decides (`settle`).
- **English typed after a Malayalam text came back unchanged.** The page took it for Malayalam in English letters. `Words.english` tells the two apart.
- **One line to Google fails, the other one works.** Now the working one carries on. Before, the whole sentence was lost.

## Making a release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and write down what changed in `../CHANGELOG.md`.
2. `./gradlew :core:test`, then `./gradlew :app:assembleRelease :app:lintRelease :shots:test`.
3. Look at the signature: `apksigner verify --print-certs app-release.apk` must say `ac10aad3…`.
4. Install it over the old version on a real phone and talk to it.
5. `gh release create v1.x.x Speak-for-Me-1.x.x.apk`.

## No reports to anybody

The speech library (onnxruntime 1.32) brings a part that reports usage to Microsoft when an app starts. `AndroidManifest.xml` takes it out and `Models.kt` switches it off. Check this again after every update of that library: `aapt2 dump xmltree --file AndroidManifest.xml app-release.apk | grep -i telemetry` must print nothing.
