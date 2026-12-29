// The bridge between the app (Kotlin class `Native`) and the translation engine.
#include "bridge.h"
#include "cores.h"
#include "tiny.h"
#include <jni.h>
#include <memory>
#include <string>

/** The engine reads straight from its two files, so they have to stay open for as long as it lives, and it holds on to them itself.
 *  A Kotlin field is not enough: the release build drops a field that nobody reads, Android then lets go of the files,
 *  and the next sentence crashes the app. That happened on a real phone on 28 December 2026. */
struct Held { std::unique_ptr<Tiny> engine; jobject model, vocab; };

static std::string utf8(JNIEnv* e, jbyteArray b) { std::string s(e->GetArrayLength(b), 0); e->GetByteArrayRegion(b, 0, s.size(), (jbyte*)s.data()); return s; }
static jbyteArray bytes(JNIEnv* e, const std::string& s) { auto b = e->NewByteArray(s.size()); e->SetByteArrayRegion(b, 0, s.size(), (const jbyte*)s.data()); return b; }
#define F(name) Java_io_github_subhadeeproy3902_speakforme_core_Native_##name

extern "C" {
JNIEXPORT jlong JNICALL F(open)(JNIEnv* e, jobject, jobject model, jlong modelSize, jobject vocab, jlong vocabSize) {
    auto m = (const uint8_t*)e->GetDirectBufferAddress(model), v = (const uint8_t*)e->GetDirectBufferAddress(vocab);
    if (!m || !v) return 0;
    try {
        std::unique_ptr<Tiny> t(Tiny::open(m, modelSize, v, vocabSize));
        return t ? (jlong)new Held{std::move(t), e->NewGlobalRef(model), e->NewGlobalRef(vocab)} : 0;
    } catch (...) { return 0; }
}
/** Lines of "score<TAB>text", best first. */
JNIEXPORT jbyteArray JNICALL F(translate)(JNIEnv* e, jobject, jlong h, jbyteArray text, jint beam, jint n) {
    std::string out;
    try { for (auto& x : ((Held*)h)->engine->translate(utf8(e, text), beam, n)) out += std::to_string(x.score) + "\t" + x.text + "\n"; } catch (...) {}
    return bytes(e, out);
}
JNIEXPORT jfloat JNICALL F(score)(JNIEnv* e, jobject, jlong h, jbyteArray source, jbyteArray target) {
    try { return ((Held*)h)->engine->score(utf8(e, source), utf8(e, target)); } catch (...) { return -99; }
}
/** Lets go of the engine first, and of its files after that. */
JNIEXPORT void JNICALL F(close)(JNIEnv* e, jobject, jlong h) {
    auto held = (Held*)h; jobject model = held->model, vocab = held->vocab;
    delete held; e->DeleteGlobalRef(model); e->DeleteGlobalRef(vocab);
}

JNIEXPORT void JNICALL F(fast)(JNIEnv*, jobject, jboolean on) { fast(on); }
JNIEXPORT jint JNICALL F(cores)(JNIEnv*, jobject) { return fast_cores(); }

static std::vector<int> ints(JNIEnv* e, jintArray a) { std::vector<int> v(e->GetArrayLength(a)); e->GetIntArrayRegion(a, 0, v.size(), v.data()); return v; }
/** Makes the translator's one file out of the downloaded ones. Empty when it worked, or what went wrong. */
JNIEXPORT jbyteArray JNICALL F(build)(JNIEnv* e, jobject, jbyteArray recipe, jbyteArray folder, jbyteArray out) {
    try { return bytes(e, Bridge::build(utf8(e, recipe), utf8(e, folder), utf8(e, out))); } catch (...) { return bytes(e, "out of memory"); }
}
JNIEXPORT jlong JNICALL F(openBridge)(JNIEnv* e, jobject, jbyteArray file, jint threads) { try { return (jlong)Bridge::open(utf8(e, file), threads); } catch (...) { return 0; } }
/** Lines of "score<TAB>number number ...", best first. */
JNIEXPORT jbyteArray JNICALL F(ask)(JNIEnv* e, jobject, jlong h, jintArray source, jint beam, jint most) {
    std::string out;
    try { for (auto& x : ((Bridge*)h)->translate(ints(e, source), beam, most)) { out += std::to_string(x.score) + "\t"; for (int i : x.ids) out += std::to_string(i) + " "; out += "\n"; } } catch (...) {}
    return bytes(e, out);
}
JNIEXPORT jfloat JNICALL F(rate)(JNIEnv* e, jobject, jlong h, jintArray source, jintArray target) { try { return ((Bridge*)h)->score(ints(e, source), ints(e, target)); } catch (...) { return -99; } }
JNIEXPORT void JNICALL F(touch)(JNIEnv*, jobject, jlong h) { ((Bridge*)h)->touch(); }
JNIEXPORT void JNICALL F(stop)(JNIEnv*, jobject) { Bridge::stop(); }
JNIEXPORT void JNICALL F(closeBridge)(JNIEnv*, jobject, jlong h) { delete (Bridge*)h; }
}
