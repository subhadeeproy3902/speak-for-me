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
- **Quick.** On the test phone the voice starts about 1 to 2 seconds after the last word.
- **A voice that does not break.** The phone makes it itself, in one piece, with an Indian voice for each language: a woman's, when the phone has one. Google's voices from Kerala, Bengal and so on can be chosen in the settings.
- **You can check what was said for you:** the words, how Malayalam sounds in English letters, and what it means when translated back.
- **Prices stand out,** so you do not miss the important number.
- **For noisy places:** hold the button while you speak, and only you are heard.
- **Also:** type, translate a photo of a sign or menu, ready phrases, big letters to hold up, translations on top of other apps, a switch in the quick settings, dark mode.
- **Without the internet:** phrases, and typing between English and Malayalam, work at once. Talking offline needs a download of 130 to 165 MB per language.

No ads, no account, no tracking, no server in between.

## Start in three steps

1. **Install.** Open [the latest release](https://github.com/subhadeeproy3902/speak-for-me/releases/latest) on your phone, download the `.apk` file and open it. Android asks once whether your browser may install apps. You need Android 11 or newer on a 64-bit phone.
2. **Add your own free Google key.** The app opens [Google AI Studio](https://aistudio.google.com/apikey) for you. Tap "Create API key", copy it, and paste it into the app. You do this once.
3. **Pick the two languages at the top and press Start listening.** Left is what the other person speaks, right (yellow) is what you speak.

<details>
<summary><b>Why do I need my own key?</b></summary>
<br>

The translation comes from Google's live translation model, and every key has a free limit. With your own key the limit is yours alone, and your words go straight from your phone to Google, not through somebody else's server. The key is stored encrypted on your phone and is sent only to Google.

</details>

<details>
<summary><b>Before you use it</b></summary>
<br>

- With a free key, Google may use what is said to improve its products, and people there may read it. **For the bank, the hospital or anything private, switch on "Never use the internet" in Settings.**
- Google's [terms](https://ai.google.dev/gemini-api/terms) ask for users to be 18 or older, and for a paid key in the European Economic Area, Switzerland and the United Kingdom.
- Tell the other person that a phone is translating.
- It makes mistakes. For anything medical, legal or about a lot of money, let a person confirm.

</details>

## What it cannot do well yet

- **Google mishears** now and then: amounts of money, and short Bengali sentences next to Malayalam. When no translation comes back, the app asks you to say it once more.
- **"কাল" and "कल"** mean both tomorrow and yesterday, and sometimes the wrong one is chosen. Say the day.
- **Tested on one phone only,** a Redmi with Android 16. Reports from other phones are very welcome.
- **Crowds** are tested with mixed recordings, not yet in a real market.
- **A whole conversation without the internet** is not tested on a phone yet.
- It uses roughly 0.5 to 1 MB of mobile data per sentence.

## How it works

```mermaid
flowchart LR
  mic[Microphone] --> vad[Is somebody speaking?<br/>Silero VAD]
  vad --> a[Google: into your language]
  vad --> b[Google: into their language]
  a --> who{Who was it?}
  b --> who
  vad --> turn[Is the sentence over?<br/>Smart Turn]
  who --> own[The phone's own voice<br/>says Google's words]
  own --> say[Say it out loud]
  turn --> say
```

Every sentence goes to Google twice, once into each language. As soon as it is clear who is speaking, the line that is not needed is closed. Google translates, and the phone's own voice says it: Google's words are right, but its live voice sometimes freezes for a moment, and that sounds like a crackle inside a word. Google's voices can still be chosen in the settings. Then the app cuts the frozen bits out.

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
./gradlew :core:test :shots:test               # more than 120 tests
```

You need JDK 21 and the Android SDK. No key and no secret is needed to build. An app you built yourself cannot update the released one, because it is signed differently.

## Help

Found a wrong translation or a phone it does not work on? [Open an issue](https://github.com/subhadeeproy3902/speak-for-me/issues/new/choose). The two languages and the sentence are enough to start. Want to change something? See [CONTRIBUTING.md](CONTRIBUTING.md).

## Licence

[MIT](LICENSE). The models, fonts and libraries inside have their own licences: [THIRD-PARTY.md](THIRD-PARTY.md). This project is not connected to Google.
