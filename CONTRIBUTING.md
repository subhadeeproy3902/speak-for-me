# Helping

## Without writing code

The most useful thing is a sentence that went wrong. [Open an issue](https://github.com/subhadeeproy3902/speak-for-me/issues/new/choose) with the two languages, what was said, and what the app said. Reports from phones that are not a Redmi help a lot too, even if everything works.

If you speak one of the languages at home: does the voice sound natural, and are the ready phrases what people really say?

## With code

1. Read [the developer guide](android/README.md), above all "Things that broke once". Most odd-looking lines are there because of one of those.
2. In `android/`: `./gradlew :core:test :shots:test :app:lintRelease`. The tests with a clock need a quiet computer that is plugged in.
3. A mistake that was found gets a test that fails before the fix.
4. If a screen changed, draw the pictures again: `./gradlew :shots:run`.

## How it should stay

- A plain translator: no mascot, no jokes, no ads, no account.
- Every sentence on the screen is short and says what to do.
- Free for the person using it.
- Claims in the README are measured, and what is not tested is called not tested.
- No code under the GPL or without a licence, because the app is MIT.
