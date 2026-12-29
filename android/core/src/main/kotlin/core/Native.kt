package io.github.subhadeeproy3902.speakforme.core

import java.nio.ByteBuffer

/** The translation engine in C++ (folder `native`). Load the library "tiny" before using it. It keeps the two files open until `close`. */
object Native {
    external fun open(model: ByteBuffer, modelSize: Long, vocab: ByteBuffer, vocabSize: Long): Long
    external fun translate(engine: Long, text: ByteArray, beam: Int, n: Int): ByteArray
    external fun score(engine: Long, source: ByteArray, target: ByteArray): Float
    external fun close(engine: Long)
}

/** Translates text on the phone, one direction. */
interface Engine {
    /** The best `n` translations of a sentence, best first, each with how likely it is (closer to 0 is better). */
    fun translate(text: String, beam: Int, n: Int): List<Pair<Float, String>>
    fun score(source: String, target: String): Float
}

/** After `close` it answers nothing, so a late question can do no harm. */
class TinyEngine private constructor(private var at: Long) : Engine, AutoCloseable {
    @Synchronized override fun translate(text: String, beam: Int, n: Int) = if (at == 0L) emptyList() else Native.translate(at, text.toByteArray(), beam, n).decodeToString().lines().filter { '\t' in it }.map { it.substringBefore('\t').toFloat() to it.substringAfter('\t') }
    @Synchronized override fun score(source: String, target: String) = if (at == 0L) -99f else Native.score(at, source.toByteArray(), target.toByteArray())
    @Synchronized override fun close() { if (at != 0L) Native.close(at); at = 0L }
    companion object { fun open(model: ByteBuffer, vocab: ByteBuffer): TinyEngine? = Native.open(model, model.capacity().toLong(), vocab, vocab.capacity().toLong()).takeIf { it != 0L }?.let(::TinyEngine) }
}
