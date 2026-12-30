package io.github.subhadeeproy3902.speakforme.core

/** Samples a second: what the microphone gives and what the models were taught with. */
const val RATE_IN = 16_000

/** Something that translates speech both ways while it is being spoken. In the app it is always the phone itself ([PhoneInterpreter]), in the tests it is made up. */
interface Interpreter {
    /** Somebody starts to talk. `only` is set when it is already known who that is. */
    fun begin(turn: Long, only: Who?)
    fun audio(turn: Long, pcm: ShortArray)
    /** A short silence: the sentence may be over. A chance to start work early. */
    fun pause(turn: Long) {}
    fun end(turn: Long)
    /** Forget this one, nothing about it is wanted any more. */
    fun drop(turn: Long)
    fun close()

    sealed interface Out {
        val turn: Long
        /** Everything heard so far, in the language it was spoken in. */
        data class Heard(override val turn: Long, val side: Who, val text: String, val lang: Lang?) : Out
        /** The whole translation so far. Side Them: into your language. Side Me: into theirs. */
        data class Said(override val turn: Long, val side: Who, val text: String, val sure: Boolean = true) : Out
        /** One sentence of the voice, complete. */
        class Voice(override val turn: Long, val side: Who, val pcm: ShortArray, val rate: Int) : Out
        /** It is clear now who is talking. */
        data class Turned(override val turn: Long, val who: Who) : Out
        data class Done(override val turn: Long) : Out
    }
}
