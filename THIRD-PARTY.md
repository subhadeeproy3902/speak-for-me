# Other people's work in this app

The app's own code is [MIT](LICENSE). These parts belong to others. Their licence texts are in [`licenses/`](licenses).

## Inside the app and this repository

| Part | By | Licence | What it is |
|---|---|---|---|
| [Silero VAD](https://github.com/snakers4/silero-vad) | Silero Team | [MIT](licenses/silero-vad.txt) | `vad.onnx`: notices when somebody speaks |
| [Smart Turn](https://github.com/pipecat-ai/smart-turn) | Daily | [BSD 2-Clause](licenses/smart-turn.txt) | `turn.onnx`: notices when a sentence is over |
| [Firefox Translations models](https://github.com/mozilla/translations) | Mozilla | [MPL 2.0](licenses/firefox-translations-models.txt) | `assets/text/`: translate between English and Malayalam on the phone |
| [FLEURS](https://huggingface.co/datasets/google/fleurs) | Google | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | `sample.raw`, `malayalam.raw` and the recordings in `src/probe/assets`: sentences for tests, some cut shorter |
| Onest | The Onest Project Authors | [SIL OFL 1.1](design/fonts/Onest-OFL.txt) | Font, reduced to the needed letters inside the app |
| Anek | The Anek Project Authors | [SIL OFL 1.1](design/fonts/Anek-OFL.txt) | Fonts, reduced to the needed letters inside the app |
| [Lucide](https://lucide.dev) | Lucide contributors | [ISC](licenses/lucide.txt) | Icons |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | Microsoft | [MIT](licenses/onnxruntime.txt) | Runs the models |
| [OkHttp](https://github.com/square/okhttp), [Kotlin](https://github.com/JetBrains/kotlin), [Jetpack Compose](https://developer.android.com/jetpack/compose) | Square, JetBrains, Google | [Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0) | Libraries |
| [Live Translate](https://github.com/luoxiaoxin123/live-translate) | Live Translate contributors | [Apache 2.0](licenses/live-translate.txt) | Reference for the connection to Google |

## Downloaded only when you ask for it

| Part | By | Licence | What it is |
|---|---|---|---|
| [SraVaani 1.5](https://huggingface.co/ARTPARK-IISc/SraVaani-1.5), as [converted by Sumanth Bolle](https://huggingface.co/SumanthBolle/SraVaani-1.5-sherpa-onnx-int8) | ARTPARK, Indian Institute of Science | [MIT](licenses/sravaani.txt) | Understands speech. `assets/hear/plan.onnx` is our own, faster way through the same weights |
| [IndicTrans2](https://github.com/AI4Bharat/IndicTrans2), small versions, as [converted by hari31416](https://huggingface.co/hari31416) | AI4Bharat | [MIT](licenses/indictrans2.txt) | Translates |

## The online translation

Gemini Live Translate is a service by Google. It is used with your own key and under [Google's terms](https://ai.google.dev/gemini-api/terms). This project is not connected to Google, Mozilla or anybody else named here.
