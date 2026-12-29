<p align="center">
  <img src="design/banner.png" alt="Speak for Me: two people, two languages, one phone" width="100%">
</p>

<h1 align="center">Speak for Me</h1>

<p align="center">
  <b>Two people talk, each in their own language. The phone lies between them and interprets out loud.</b><br>
  English · हिन्दी · বাংলা · മലയാളം, in any combination
</p>

<p align="center">
  <a href="https://github.com/subhadeeproy3902/speak-for-me/actions/workflows/check.yml"><img src="https://github.com/subhadeeproy3902/speak-for-me/actions/workflows/check.yml/badge.svg" alt="Checks"></a>
  <img src="https://img.shields.io/badge/Android-11%2B-252525" alt="Android 11 or newer">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-252525" alt="Kotlin and Jetpack Compose">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licence-MIT-FFE500" alt="MIT licence"></a>
</p>

<p align="center">
  <a href="https://github.com/subhadeeproy3902/speak-for-me/releases/latest"><b>Download the app</b></a> ·
  <a href="#start-in-three-steps">Start</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#what-it-cannot-do-well-yet">Limits</a> ·
  <a href="PRIVACY.md">Privacy</a>
</p>

---

Made for living in a place whose language you do not speak: the landlord, the bus conductor, the shop.

| Pick two languages | They speak, you read and hear it | You speak, the phone says it | Face to face |
|---|---|---|---|
| ![Choosing the other person's language](design/snapshots/06g-choose-theirs.png) | ![A conversation with a price](design/snapshots/03-conversation.png) | ![The phone speaks Malayalam](design/snapshots/04-phone-speaks.png) | ![Half the screen for each person](design/snapshots/07-face-to-face.png) |

## What it does

- **Nobody has to press anything.** It hears by the language who is speaking, waits until the sentence is over, and says it in the other language.
- **It works on the phone itself, without limits.** After one download, hearing, translating and speaking need no internet, no key and no account, and nothing you say leaves the phone.
- **Quick.** On the test phone the voice starts about 0.6 to 1.6 seconds after the last word.
- **A voice that does not break.** The phone makes it itself, in one piece, with an Indian voice for each language: a woman's, when the phone has one. Google's voices from Kerala, Bengal and so on can be chosen in the settings.
- **You can check what was said for you:** the words, how Malayalam sounds in English letters, and what it means when translated back.
- **Prices stand out,** so you do not miss the important number.
- **For noisy places:** it follows the voice closest to the phone, and tells you when it is too loud to understand anybody. Hold the button while you speak, and only you are heard.
- **Also:** type, translate a photo of a sign or menu, ready phrases, big letters to hold up, translations on top of other apps, a switch in the quick settings, dark mode.
- **Before the download:** phrases, and typing between English and Malayalam, work at once.

No ads, no account, no tracking, no server in between.

## Start in three steps

1. **Install.** Open [the latest release](https://github.com/subhadeeproy3902/speak-for-me/releases/latest) on your phone, download the `.apk` file and open it. Android asks once whether your browser may install apps. You need Android 11 or newer on a 64-bit phone.
2. **Get the translator.** In Settings, "Translator", tap Get. Hearing (502 MB) and Malayalam, Bengali, Hindi (337 MB) are enough for those three. English is another 525 MB. Use Wi-Fi. You do this once.
3. **Pick the two languages at the top and press Start listening.** Left is what the other person speaks, right (yellow) is what you speak.

<details>
<summary><b>I do not want to download that much</b></summary>
<br>

Then the app can use Google's live translation instead, with your own free key: "Google key" in Settings. Every key has a limit, and in a longer conversation it is reached quickly. The key is stored encrypted on your phone and is sent only to Google. Reading photos needs it too.

</details>

<details>
<summary><b>Before you use it</b></summary>
<br>

- With the download, what is said stays on the phone. With a free Google key instead, Google may use it to improve its products, and people there may read it. **For the bank, the hospital or anything private, switch on "Never use the internet" in Settings.**
- For the key, Google's [terms](https://ai.google.dev/gemini-api/terms) ask for users to be 18 or older, and for a paid key in the European Economic Area, Switzerland and the United Kingdom.
- Tell the other person that a phone is translating.
- It makes mistakes. For anything medical, legal or about a lot of money, let a person confirm.

</details>

## What it cannot do well yet

- **It makes mistakes.** 138 everyday sentences are checked at every change and all come out right, but the rules were made with their help. Of 60 sentences it had never seen, 8 came out wrong (29 December 2026, judged by the author, not by native speakers). Those kinds were repaired since.
- **"কাল" and "कल"** mean both tomorrow and yesterday, and sometimes the wrong one is chosen. Say the day.
- **Tested on one phone only,** a Redmi with Android 16. Reports from other phones are very welcome.
- **Crowds** are tested with mixed recordings, not yet in a real market. Voices 15 dB quieter than the speaker do little harm. At 8 dB, about as loud as a full market around you, almost half of the letters are wrong: hold the phone close to whoever is speaking.
- **It needs memory:** about 1 GB while it listens. A phone with 6 GB or more is a good idea.
- **A hot phone is slower.** Above 40 °C the answer can take two to three times as long.

## How it works

```mermaid
flowchart LR
  mic[Microphone] --> vad[Is somebody speaking,<br/>and how close?<br/>Silero VAD]
  vad --> hear[What was said, in which language?<br/>SraVaani 1.5]
  vad --> turn[Is the sentence over?<br/>Smart Turn]
  hear --> move[Into the other language<br/>IndicTrans2]
  move --> say[Say it out loud<br/>the phone's own voice]
  turn --> say
```

At every short pause the phone already works out what was said and what it means. When the sentence is over, the translation is usually finished, and only the voice is missing. All of it runs on the phone.

Without the download, Google's live model does the two middle steps, and the phone's own voice says the words.

The whole story, with everything that broke and why, is in [the developer guide](android/README.md). How it looks and why: [DESIGN.md](DESIGN.md).

| Folder | What is in it |
|---|---|
| [`android/core`](android/core) | The conversation itself, in plain Kotlin, tested without a phone |
| [`android/ui`](android/ui) | All screens (Jetpack Compose) |
| [`android/app`](android/app) | Microphone, loudspeaker, notification, storage |
| [`android/native`](android/native) | A small C++ engine that translates on the phone |
| [`android/shots`](android/shots) | Draws and taps through the real screens on a computer. All pictures here come from it |

## Build it yourself

```bash
git clone https://github.com/subhadeeproy3902/speak-for-me
cd speak-for-me/android
./gradlew :app:assembleRelease                 # app/build/outputs/apk/release/app-release.apk
./gradlew :core:test :shots:test               # more than 150 tests
```

You need JDK 21 and the Android SDK. No key and no secret is needed to build. An app you built yourself cannot update the released one, because it is signed differently.

## Help

Found a wrong translation or a phone it does not work on? [Open an issue](https://github.com/subhadeeproy3902/speak-for-me/issues/new/choose). The two languages and the sentence are enough to start. Want to change something? See [CONTRIBUTING.md](CONTRIBUTING.md).

## Licence

[MIT](LICENSE). The models, fonts and libraries inside have their own licences: [THIRD-PARTY.md](THIRD-PARTY.md). This project is not connected to Google.
