# Design: Speak for Me

28 December 2026. This is how the app looks and behaves. It is a plain translator: no mascot, no jokes, nothing that gets in the way of reading and talking. All pictures below are the app's real screens, drawn on a computer from the same code that runs on the phone. The conversations and numbers in them are examples. All screens at a glance: [design/snapshots/00-overview.png](design/snapshots/00-overview.png).

## 1. The idea

**Two people talk. The phone lies between them and nobody has to press anything.**

1. **They speak their language. You read it, big, in yours.** Both are chosen at the top: a list drops down on each side, with English, Hindi, Bengali and Malayalam. Taking the language of the other side swaps the two.
2. **You speak. You stop. The phone says it in their language.** The goal is less than one second.
3. **You can always see what was said for you:** the words, how Malayalam sounds in English letters, and what they mean when translated back.

| Ready | They speak | Conversation | The phone speaks for you |
|---|---|---|---|
| ![](design/snapshots/01-start.png) | ![](design/snapshots/02-they-speak.png) | ![](design/snapshots/03-conversation.png) | ![](design/snapshots/04-phone-speaks.png) |

## 2. Rules for the main screen

- **White is them, yellow is you.** The side and the colour never change.
- **The newest translation is the biggest thing on the screen.** Older lines get smaller, long ones shrink so they still fit.
- **Prices stand out** in yellow, every price in the sentence.
- **One main button, always in the same place, always with words.** It says what is going on: "Listening", "They are speaking", "Speaking Malayalam".

| You do this | This happens |
|---|---|
| Tap "Start listening" | It listens to both of you until you pause it |
| Just talk | It notices by the language who is speaking |
| Tap ⇄ between the two languages | They change places: whoever stands on the left is speaking. It listens to that side only, says so, and "Both" or a second tap on ⇄ goes back to normal |
| Tap while it listens | Pause. A sentence that was being said is still finished |
| Hold it while you speak | Only you are heard. Let go, and it speaks at once. For noisy places |
| Tap while it speaks | It stops speaking |
| Tap a ready answer ("Yes", "How much is this?") | The phone says it, and it appears in the conversation |
| Tap an older line | Shows the original words and the buttons again |

- **When it is not sure, it says so.** An uncertain translation is spoken, so the conversation does not stop, and marked "I'm not sure this is right."
- **When the place is too loud,** it says what helps: "Hold the phone close to whoever is speaking."
- **Problems are said in one plain sentence**, with one button that helps: no internet, microphone taken by another app, a phone call, sound too low, key not accepted.

## 3. The other screens

| Face to face | Show it | Type | Photo |
|---|---|---|---|
| ![](design/snapshots/07-face-to-face.png) | ![](design/snapshots/08-show.png) | ![](design/snapshots/09-type.png) | ![](design/snapshots/10-photo.png) |
| Half the screen for each of you. Their half is upside down for you, so it is right for them | Malayalam as big as it goes, to hold up for somebody | For when you cannot talk, or to read a message | Signs, menus, bills |

| Phrases | History | Settings | Voice |
|---|---|---|---|
| ![](design/snapshots/11-phrases.png) | ![](design/snapshots/12-history.png) | ![](design/snapshots/13-settings.png) | ![](design/snapshots/14-voice.png) |

| Google key | Without the internet | Get ready | Test the app |
|---|---|---|---|
| ![](design/snapshots/15-google-key.png) | ![](design/snapshots/16-offline.png) | ![](design/snapshots/17-get-ready.png) | ![](design/snapshots/18-test.png) |

| Hindi | Bengali | Dark | Not sure |
|---|---|---|---|
| ![](design/snapshots/05-hindi.png) | ![](design/snapshots/06-bengali.png) | ![](design/snapshots/19-dark.png) | ![](design/snapshots/21-not-sure.png) |

History is off until you switch it on. It keeps text only, never sound.

Outside the app there are four more pieces: a notification with Pause, a switch in the quick settings, a strip with translations on top of other apps (off until you switch it on), and "Translate" in the share menu for text and pictures.

## 4. Colour

| Name | Light | Dark | For |
|---|---|---|---|
| Page | `#F5F5F7` | `#181818` | Background |
| Card | `#FFFFFF` | `#272727` | Their words, lists |
| Ink | `#252525` | `#F5F5F7` | Text |
| Soft | `#63636B` | `#B4B4BC` | Smaller text |
| **You** | `#FFE500` | `#FFE500` | Your words, the main button, what is switched on |
| On yellow | `#252525`, softer `#5E5400` | the same | Text on yellow. Never white |

- No red, no gradients, no shadows. Colour is never the only sign: there is always a word too.
- The palette is `#252525`, `#FFE500` and `#F5F5F7`, from [Coolors](https://coolors.co/palette/252525-ffe500-f5f5f7-f0ff00). Its lime `#F0FF00` is not used, because it cannot be told apart from the yellow.

## 5. Letters

**Onest** for English and the app itself. **Anek** Malayalam, Devanagari and Bangla for the other scripts, because it is one family drawn for all three. Both are free (SIL Open Font License).

| Use | Size / line height | Weight |
|---|---|---|
| Newest translation | 29 / 36, longer ones 25 or 21 | 600 |
| Older lines | 19 / 27 | 500 |
| Text | 17 / 25 | 450 |
| Small text | 14 / 20 | 450 |

Indian scripts get more room between the lines, and their letter spacing is never changed. Malayalam words are long, so big text picks a size at which no word is split. Everything follows the text size set on the phone.

## 6. Shapes and movement

- Cards 22 dp round, bubbles 24 with one tighter corner on the speaker's side, main button 22.
- Everything you can tap is at least 40 dp high, the main button 66.
- Movement only where it tells something: four small bars move with the sound, new lines slide in, a pressed button gets slightly smaller. Nothing else moves.

## 7. Words

- Short sentences. Say what happens, then what to do.
- Name things by what they do for you: "Malayalam voice for offline", not "TTS engine".
- No jokes, and no exclamation marks.

## 8. Drawing the pictures again

In `android/`: `./gradlew :shots:run`. It takes a few seconds and writes to `design/snapshots/`.
