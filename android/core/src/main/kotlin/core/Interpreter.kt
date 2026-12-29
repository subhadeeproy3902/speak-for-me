package io.github.subhadeeproy3902.speakforme.core

/** What went wrong, in terms the screen can explain. */
enum class Trouble { NoInternet, BadKey, Limit, Busy }

/**
 * Something that can translate speech both ways while it is being spoken.
 * There are two: Google's live service, and the phone on its own.
 */
interface Interpreter {
    /** True for the phone on its own, without the internet. */
    val alone: Boolean get() = false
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
        /** Everything heard so far, in the language it was spoken in. `side` is the translator that heard it. */
        data class Heard(override val turn: Long, val side: Who, val text: String, val lang: Lang?) : Out
        /** The whole translation so far. Side Them: into your language. Side Me: into theirs. */
        data class Said(override val turn: Long, val side: Who, val text: String, val sure: Boolean = true) : Out
        class Voice(override val turn: Long, val side: Who, val pcm: ShortArray, val rate: Int, /** Made on the phone in one piece: there is nothing to repair in it. */ val whole: Boolean = false) : Out
        /** It is clear now who is talking. */
        data class Turned(override val turn: Long, val who: Who) : Out
        data class Done(override val turn: Long) : Out
        data class Failed(override val turn: Long, val why: Trouble) : Out
    }
}
