# Privacy

Speak for Me has no server, no account, no ads and no tracking. The people who made it receive nothing from your phone.

**Once the translator is downloaded (Settings, "Translator"), conversations are understood, translated and spoken on the phone. Nothing that is said leaves it.**

## What leaves your phone

| What | When | Where to |
|---|---|---|
| The sound of a sentence | Only without the download, and only if you added your own Google key: while the app is listening | Google (Gemini API), with your own key |
| Text you type, and sentences to translate back | When it is translated online | Google |
| A photo you take or choose on the Photo page | When it is read | Google |
| A request for a file | When you download a language for offline use | Hugging Face, and Mozilla's files on Google Storage |

Nothing else. The speech library the app uses can report usage to Microsoft; that part is taken out.

**With a free Google key**, Google may use what you send to improve its products, and people there may read it. With a paid key it does not use it that way. The rules are in [Google's terms](https://ai.google.dev/gemini-api/terms). For anything private, switch on "Never use the internet" in Settings: then nothing you say leaves the phone.

## What stays on your phone

- **Your Google key**, encrypted with a key held by Android's keystore. It is sent only to Google.
- **Your settings and saved phrases.**
- **History**, only if you switch it on. Text, never sound. You can delete it at any time.
- **The last photo** taken inside the app, in its temporary folder, until the next one replaces it.

Sound is never stored. The app is left out of phone backups. Uninstalling it deletes everything.

## Permissions

| Permission | What for |
|---|---|
| Microphone | To hear the conversation. Only while it is listening, with a notification you can see |
| Notifications | The notification with the Pause button |
| Internet | The translation |
| Show on top of other apps | Only if you switch on translations over other apps |
| Ignore battery optimisation, start after a restart | So the phone does not stop it in the middle of a conversation. After a restart it only offers to go on, it never listens by itself |

## Other people

The app also hears the person you talk to. Tell them that a phone is translating. In some places the law asks for it.

Questions: [open an issue](https://github.com/subhadeeproy3902/speak-for-me/issues). Last changed on 29 December 2026.
