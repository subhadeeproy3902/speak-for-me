// A small engine for AI4Bharat's IndicTrans2 (MIT-licensed weights): a transformer with 18 encoder and 18 decoder layers, 512 wide, 8 heads.
// The general program ONNX Runtime needed 0.1 s for every word piece on a real phone, nearly all of it for managing 2,000 tiny steps.
// Here the same sums run in one go, straight from the file.
#include "bridge.h"
#include "cores.h"
#include <algorithm>
#include <atomic>
#include <cmath>
#include <condition_variable>
#include <cstdio>
#include <cstring>
#include <fcntl.h>
#include <functional>
#include <memory>
#include <chrono>
#include <mutex>
#include <sstream>
#include <sys/mman.h>
#include <sys/stat.h>
#include <thread>
#include <unistd.h>
#if defined(__aarch64__)
#include <sys/auxv.h>
#endif

extern "C" void mul_base(const int8_t*, const int8_t*, int, int, int32_t*);
extern "C" void mul_fast(const int8_t*, const int8_t*, int, int, int32_t*);

namespace {
constexpr int D = 512, H = 8, HD = 64, LAYERS = 18, PANEL = 16, LONGEST = 250;      // the table of places has room for 256 pieces
#ifndef OUT
#define OUT 3.f      // how many times the usual size counts as "far bigger"
#endif
constexpr int PAD = 1, END = 2, UNKNOWN = 3;
constexpr char MAGIC[8] = {'S', 'F', 'M', 'B', '0', '0', '0', '1'};
using Vec = std::vector<float>;

using MulFn = void (*)(const int8_t*, const int8_t*, int, int, int32_t*);
MulFn pick() {
#if defined(__aarch64__)
    return (getauxval(AT_HWCAP) & (1ul << 20)) ? mul_fast : mul_base;  // HWCAP_ASIMDDP
#elif defined(__x86_64__) && defined(HAS_VNNI)
    return mul_fast;
#else
    return mul_base;
#endif
}
const MulFn mul = pick();

// ---------------------------------------------------------------- helpers that share the work

/** While a sentence is being translated its helpers wait awake, because the pieces of work are only microseconds long. Afterwards they sleep. */
class Crew {
    // One number holds the whole order: which job, how many parts it has, and which part is next. Whoever adds one owns the part it got, and only that
    // is waited for. So a helper whom the phone has sent away for a while holds nobody up, and comes back to whatever is being done then.
    static constexpr int PART = 20; static constexpr uint64_t MASK = (1u << PART) - 1;
    std::vector<std::thread> all; std::mutex m; std::condition_variable wake; bool awake = false, stop = false;
    std::atomic<uint64_t> order{0}; std::atomic<int> done{0}; std::atomic<bool> on{false}; const std::function<void(int)>* work = nullptr; uint64_t job = 0;
    static void breathe() {
#if defined(__aarch64__)
        __asm__ __volatile__("yield");
#elif defined(__x86_64__)
        __builtin_ia32_pause();
#endif
    }
    bool open() const { uint64_t o = order.load(std::memory_order_acquire); return (o & MASK) < (o >> PART & MASK); }
    void take() { while (open()) { uint64_t o = order.fetch_add(1, std::memory_order_acq_rel); if ((o & MASK) >= (o >> PART & MASK)) return; (*work)(int(o & MASK)); done.fetch_add(1, std::memory_order_release); } }
    void live() {
        fast(true);
        for (;;) {
            { std::unique_lock l(m); wake.wait(l, [&] { return awake || stop; }); if (stop) return; }
            for (int idle = 0; on.load(std::memory_order_acquire);) if (open()) { take(); idle = 0; } else if (++idle < 20000) breathe(); else std::this_thread::yield();
        }
    }
public:
    explicit Crew(int threads) { for (int i = 1; i < threads; i++) all.emplace_back([this] { live(); }); }
    ~Crew() { rest(); { std::lock_guard l(m); stop = true; } wake.notify_all(); for (auto& t : all) t.join(); }
    void start() { if (all.empty()) return; { std::lock_guard l(m); on = true; awake = true; } wake.notify_all(); }
    void rest() { if (all.empty()) return; { std::lock_guard l(m); awake = false; on = false; } }
    void run(int n, const std::function<void(int)>& f) {
        if (all.empty() || n < 2) { for (int i = 0; i < n; i++) f(i); return; }
        work = &f; done.store(0, std::memory_order_relaxed); order.store(++job << (2 * PART) | uint64_t(n) << PART, std::memory_order_release);
        take(); while (done.load(std::memory_order_acquire) < n) breathe();
    }
};

// ---------------------------------------------------------------- the parts of the network

struct Lin { int in = 0, out = 0; const int8_t* w = nullptr; const int32_t* sum = nullptr; const float *scale = nullptr, *bias = nullptr; };
struct Norm { const float *w = nullptr, *b = nullptr; };
struct EncLayer { Norm n1; Lin k, q, v, o; Norm n2; Lin f1, f2; };
struct DecLayer { Norm n1; Lin k, q, v, o; Norm n2; Lin ck, cv, cq, co; Norm n3; Lin f1, f2; };
struct Table { int rows = 0; const uint8_t* w = nullptr; float scale = 0, zero = 0; };

struct Gelu {      // from a table: 37,000 of them for every piece
    static constexpr float SIDE = 8, STEP = 1 / 128.f; std::vector<float> t;
    Gelu() : t(int(2 * SIDE / STEP) + 2) { for (size_t i = 0; i < t.size(); i++) { double x = i * STEP - SIDE; t[i] = float(x * .5 * std::erfc(-x / std::sqrt(2.))); } }
    float operator()(float x) const { if (x >= SIDE) return x; if (!(x > -SIDE)) return 0; float p = (x + SIDE) * (1 / STEP); int i = (int)p; float f = p - i; return t[i] + f * (t[i + 1] - t[i]); }
};
const Gelu gelu;

inline float dot(const float* a, const float* b, int n) { float s = 0; for (int i = 0; i < n; i++) s += a[i] * b[i]; return s; }
void normal(const Norm& n, const float* x, float* y) {
    float mean = 0; for (int i = 0; i < D; i++) mean += x[i]; mean /= D; float v = 0; for (int i = 0; i < D; i++) v += (x[i] - mean) * (x[i] - mean); float s = 1 / std::sqrt(v / D + 1e-5f);
    for (int i = 0; i < D; i++) y[i] = (x[i] - mean) * s * n.w[i] + n.b[i];
}
void softmax(float* x, int n) { float m = x[0]; for (int i = 1; i < n; i++) m = std::max(m, x[i]); float s = 0; for (int i = 0; i < n; i++) { x[i] = std::exp(x[i] - m); s += x[i]; } s = 1 / s; for (int i = 0; i < n; i++) x[i] *= s; }

std::atomic<int> stops{0};

struct Net final : Bridge {
    const uint8_t* base = nullptr; size_t size = 0; Crew crew;
    Table words, places, given; Norm eIn, eOut, dIn, dOut; EncLayer enc[LAYERS]; DecLayer dec[LAYERS]; Lin head; std::mutex one;
    explicit Net(int threads) : crew(threads) {}
    ~Net() override { if (base) munmap((void*)base, size); }

    /**
     * Every row of x is brought to 0..255 on its own scale, multiplied, and brought back. A few numbers in a row are often far bigger than all others, and
     * would leave only a handful of steps for the rest: up to FEW of them are taken out and multiplied exactly. That makes it more precise than the original.
     */
    static constexpr int FEW = 16;
    struct Row { float step; int zero, few; int at[FEW]; float big[FEW]; };
    void times(const Lin& m, const float* x, int rows, float* y) {
#ifdef WITHOUT_ROUNDING      // the slow and exact sum, to judge the fast one by
        for (int r = 0; r < rows; r++) for (int o = 0; o < m.out; o++) { double s = 0; const int8_t* w = m.w + size_t(o / PANEL) * PANEL * m.in; const float* a = x + size_t(r) * m.in; for (int i = 0; i < m.in; i++) s += a[i] * w[(i / 4) * 64 + (o % PANEL) * 4 + i % 4]; y[size_t(r) * m.out + o] = float(s) * m.scale[o] + (m.bias ? m.bias[o] : 0); }
        return;
#endif
        static thread_local std::vector<int8_t> q; static thread_local std::vector<Row> s; q.resize(size_t(rows) * m.in); s.resize(rows);
        for (int r = 0; r < rows; r++) {
            const float* a = x + size_t(r) * m.in; Row& w = s[r]; w.few = 0; float e = 0; for (int i = 0; i < m.in; i++) e += a[i] * a[i]; const float limit = OUT * std::sqrt(e / m.in); float lo = 0, hi = 0;
            for (int c = 0; c < m.in; c += 64) {      // 64 at a time: hardly any of them holds a big one
                float l = 0, h = 0; for (int i = c; i < c + 64; i++) { l = std::min(l, a[i]); h = std::max(h, a[i]); }
                if (l < -limit || h > limit) { l = h = 0; for (int i = c; i < c + 64; i++) { if (std::fabs(a[i]) > limit && w.few < FEW) { w.at[w.few] = i; w.big[w.few++] = a[i]; } else { l = std::min(l, a[i]); h = std::max(h, a[i]); } } }
                lo = std::min(lo, l); hi = std::max(hi, h);
            }
            float step = (hi - lo) / 255; if (!(step > 1e-20f)) step = 1e-20f; const float inv = 1 / step; w.step = step; w.zero = std::clamp((int)std::lrintf(-lo * inv), 0, 255); int8_t* b = q.data() + size_t(r) * m.in; const float z = float(w.zero) - 128;
            for (int i = 0; i < m.in; i++) { float v = a[i] * inv + z; v = v < -128 ? -128 : v > 127 ? 127 : v; b[i] = (int8_t)(int)(v + (v < 0 ? -.5f : .5f)); }
            for (int i = 0; i < w.few; i++) b[w.at[i]] = (int8_t)(w.zero - 128);      // these count as nothing here
        }
        const int panels = (m.out + PANEL - 1) / PANEL, per = std::max(1, int(16384 / (m.in * PANEL / 16 * (1 + rows / 4)))); const int jobs = (panels + per - 1) / per; const int8_t* xs = q.data(); const Row* sc = s.data();
        crew.run(jobs, [&, xs, sc](int j) {
            int32_t t[PANEL * 8];
            for (int p = j * per; p < std::min(panels, (j + 1) * per); p++) for (int r = 0; r < rows; r += 8) {
                const int n = std::min(8, rows - r), o0 = p * PANEL, on = std::min(PANEL, m.out - o0); const int8_t* w = m.w + size_t(p) * PANEL * m.in; mul(w, xs + size_t(r) * m.in, m.in, n, t);
                for (int k = 0; k < n; k++) {
                    const Row& c = sc[r + k]; float *out = y + size_t(r + k) * m.out + o0, v[PANEL]; const int off = 128 - c.zero; for (int o = 0; o < on; o++) v[o] = float(t[k * PANEL + o] + off * m.sum[o0 + o]) * c.step;
                    for (int i = 0; i < c.few; i++) { const int8_t* b = w + size_t(c.at[i] / 4) * 64 + c.at[i] % 4; for (int o = 0; o < on; o++) v[o] += c.big[i] * b[o * 4]; }
                    for (int o = 0; o < on; o++) out[o] = v[o] * m.scale[o0 + o] + (m.bias ? m.bias[o0 + o] : 0);
                }
            }
        });
    }
    void word(const Table& t, int id, int place, const Norm& n, float* y) const {
        id = id >= 0 && id < t.rows ? id : UNKNOWN; place = std::min(place + 2, places.rows - 1); const uint8_t *a = t.w + size_t(id) * D, *b = places.w + size_t(place) * D; float x[D];
        for (int i = 0; i < D; i++) x[i] = (a[i] - t.zero) * t.scale * 22.627417f + (b[i] - places.zero) * places.scale;
        normal(n, x, y);
    }
    /** What the words of the sentence have to do with each other. x: n rows. */
    Vec read(const std::vector<int>& ids) {
        const int n = ids.size(); Vec x(size_t(n) * D), y(x.size()), q(x.size()), k(x.size()), v(x.size()), f(size_t(n) * 2048); for (int i = 0; i < n; i++) word(words, ids[i], i, eIn, &x[size_t(i) * D]);
        for (auto& l : enc) {
            for (int i = 0; i < n; i++) normal(l.n1, &x[size_t(i) * D], &y[size_t(i) * D]);
            times(l.q, y.data(), n, q.data()); times(l.k, y.data(), n, k.data()); times(l.v, y.data(), n, v.data());
            crew.run(n, [&](int i) { std::vector<int> all(n); for (int j = 0; j < n; j++) all[j] = j; look(&q[size_t(i) * D], k.data(), v.data(), all.data(), n, &y[size_t(i) * D]); });
            times(l.o, y.data(), n, q.data()); for (size_t i = 0; i < x.size(); i++) x[i] += q[i];
            feed(l.n2, l.f1, l.f2, x.data(), n, y, f);
        }
        for (int i = 0; i < n; i++) normal(eOut, &x[size_t(i) * D], &y[size_t(i) * D]); return y;
    }
    void feed(const Norm& n, const Lin& a, const Lin& b, float* x, int rows, Vec& y, Vec& f) {
        y.resize(size_t(rows) * D); f.resize(size_t(rows) * 2048); for (int i = 0; i < rows; i++) normal(n, x + size_t(i) * D, &y[size_t(i) * D]);
        times(a, y.data(), rows, f.data()); for (size_t i = 0; i < size_t(rows) * 2048; i++) f[i] = gelu(f[i]); times(b, f.data(), rows, y.data()); for (size_t i = 0; i < size_t(rows) * D; i++) x[i] += y[i];
    }
    /** One row looks at others: `at` says which rows of k and v. */
    static void look(const float* q, const float* k, const float* v, const int* at, int n, float* y) {
        float a[LONGEST + 8]; std::memset(y, 0, D * sizeof(float));
        for (int h = 0; h < H; h++) { const int o = h * HD; for (int j = 0; j < n; j++) a[j] = dot(q + o, k + size_t(at[j]) * D + o, HD) * .125f; softmax(a, n); for (int j = 0; j < n; j++) { const float w = a[j], *b = v + size_t(at[j]) * D + o; for (int i = 0; i < HD; i++) y[o + i] += w * b[i]; } }
    }

    /** What is being written. Every piece keeps its place in the memory, and every sentence knows the places of its pieces, so nothing is ever copied. */
    struct Desk { int n = 0; std::vector<int> all; Vec ck, cv, k, v, y, q, f; size_t room = 0, used = 0; };
    Desk desk(const std::vector<int>& source, size_t room) {
        Desk d; d.n = source.size(); d.all.resize(d.n); for (int i = 0; i < d.n; i++) d.all[i] = i; const Vec h = read(source); const size_t part = size_t(d.n) * D; d.ck.resize(part * LAYERS); d.cv.resize(part * LAYERS);
        for (int l = 0; l < LAYERS; l++) { times(dec[l].ck, h.data(), d.n, &d.ck[part * l]); times(dec[l].cv, h.data(), d.n, &d.cv[part * l]); } d.room = room; d.k.resize(room * D * LAYERS); d.v.resize(room * D * LAYERS); return d;
    }
    /** Writes one piece more for every row. `way`: where in the memory the pieces before it lie, itself last; the rows follow each other there. `place`: how far into the sentence it is. */
    void write(Desk& d, const std::vector<int>& piece, const std::vector<const std::vector<int>*>& way, const std::vector<int>& place, Vec& x) {
        const int b = piece.size(); x.resize(size_t(b) * D); d.y.resize(x.size()); d.q.resize(x.size()); for (int i = 0; i < b; i++) word(given, piece[i], place[i], dIn, &x[size_t(i) * D]);
        const size_t slot = d.used, part = size_t(d.n) * D;
        for (int l = 0; l < LAYERS; l++) {
            auto& m = dec[l]; float *k = &d.k[d.room * D * l], *v = &d.v[d.room * D * l];
            for (int i = 0; i < b; i++) normal(m.n1, &x[size_t(i) * D], &d.y[size_t(i) * D]);
            times(m.q, d.y.data(), b, d.q.data()); times(m.k, d.y.data(), b, k + slot * D); times(m.v, d.y.data(), b, v + slot * D);
            for (int i = 0; i < b; i++) look(&d.q[size_t(i) * D], k, v, way[i]->data(), way[i]->size(), &d.y[size_t(i) * D]);
            times(m.o, d.y.data(), b, d.q.data()); for (size_t i = 0; i < x.size(); i++) x[i] += d.q[i];
            for (int i = 0; i < b; i++) normal(m.n2, &x[size_t(i) * D], &d.y[size_t(i) * D]);
            times(m.cq, d.y.data(), b, d.q.data()); for (int i = 0; i < b; i++) look(&d.q[size_t(i) * D], &d.ck[part * l], &d.cv[part * l], d.all.data(), d.n, &d.y[size_t(i) * D]);
            times(m.co, d.y.data(), b, d.q.data()); for (size_t i = 0; i < x.size(); i++) x[i] += d.q[i];
            feed(m.n3, m.f1, m.f2, x.data(), b, d.y, d.f);
        }
        for (int i = 0; i < b; i++) { float t[D]; normal(dOut, &x[size_t(i) * D], t); std::memcpy(&x[size_t(i) * D], t, sizeof t); }
    }
    /** The chance of every piece, as logarithms. */
    void chances(const Vec& x, int rows, Vec& z) {
        z.resize(size_t(rows) * head.out); times(head, x.data(), rows, z.data());
        for (int r = 0; r < rows; r++) { float* a = &z[size_t(r) * head.out]; float m = -1e30f; for (int i = 0; i < head.out; i++) m = std::max(m, a[i]); double s = 0; for (int i = 0; i < head.out; i++) if (a[i] > m - 18) s += std::exp(a[i] - m); const float t = m + (float)std::log(s); for (int i = 0; i < head.out; i++) a[i] -= t; a[PAD] = a[0] = a[UNKNOWN] = -1e30f; }
    }
    struct Up { Crew& c; explicit Up(Crew& c) : c(c) { c.start(); } ~Up() { c.rest(); } };

    /** Noise that was taken for words makes the translator say the same thing for ever. */
    static bool loops(const std::vector<int>& a) {
        const int n = a.size();
        for (int p = 1; p <= 8; p++) { const int times = p == 1 ? 8 : p == 2 ? 5 : 4; if (n < p * times) continue; int i = n - p * (times - 1); while (i < n && a[i] == a[i - p]) i++; if (i == n) return true; }
        return false;
    }
    /** After SOON it no longer compares several ways to say it, but still finishes the sentence. After LATE it gives up, because people are waiting. */
    static constexpr int SOON = 600, LATE = 5000;
    void touch() const override { volatile uint8_t sum = 0; for (size_t i = 0; i < size; i += 4096) sum = sum + base[i]; }
    std::vector<Path> translate(const std::vector<int>& source, int beam, int most) override {
        std::lock_guard l(one); if (source.empty() || (int)source.size() > LONGEST) return {}; beam = std::clamp(beam, 1, 8); most = std::clamp(most, 1, LONGEST); Up up(crew);
        struct Sentence { std::vector<int> ids, way; float sum; }; Desk d = desk(source, size_t(beam) * most); std::vector<Sentence> live{{{}, {}, 0}}; std::vector<Path> done; Vec x, z;
        const auto began = std::chrono::steady_clock::now(); const int mine = stops.load();
        for (int t = 0; t < most && !live.empty(); t++) {
            const auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - began).count(); if (stops.load() != mine) return {}; if (ms > LATE) break;
            if (ms > SOON) { if (!done.empty()) { live.clear(); break; } live.resize(1); }      // they are in order, the best one first
            const int b = live.size(); std::vector<int> piece(b); std::vector<const std::vector<int>*> way(b); for (int i = 0; i < b; i++) { piece[i] = live[i].ids.empty() ? END : live[i].ids.back(); live[i].way.push_back(d.used + i); way[i] = &live[i].way; }
            write(d, piece, way, std::vector<int>(b, t), x); d.used += b; chances(x, b, z);
            struct Next { float sum; int from, id; }; std::vector<Next> best; const int want = ms > SOON ? 1 : beam - (int)done.size();
            for (int i = 0; i < b; i++) { const float* a = &z[size_t(i) * head.out]; for (int id = 0; id < head.out; id++) { float s = live[i].sum + a[id]; if ((int)best.size() < want || s > best.back().sum) { if ((int)best.size() == want) best.pop_back(); best.insert(std::upper_bound(best.begin(), best.end(), s, [](float v, const Next& n) { return v > n.sum; }), {s, i, id}); } } }
            std::vector<Sentence> then;
            for (auto& n : best) { if (n.id == END) { done.push_back({live[n.from].ids, n.sum / (live[n.from].ids.size() + 1)}); continue; } auto s = live[n.from]; s.ids.push_back(n.id); s.sum = n.sum; if (!loops(s.ids)) then.push_back(std::move(s)); }
            live = std::move(then);
        }
        for (auto& s : live) if (!s.ids.empty()) done.push_back({s.ids, s.sum / s.ids.size() - 1});      // cut off: it never came to an end
        std::stable_sort(done.begin(), done.end(), [](auto& a, auto& b) { return a.score > b.score; }); return done;
    }
    float score(const std::vector<int>& source, const std::vector<int>& target) override {
        std::lock_guard l(one); if (source.empty() || target.empty() || (int)source.size() > LONGEST || (int)target.size() >= LONGEST) return -99; Up up(crew);
        const int n = target.size() + 1; Desk d = desk(source, n); Vec x, z; std::vector<int> piece{END}, place(n); piece.insert(piece.end(), target.begin(), target.end()); std::vector<std::vector<int>> way(n); std::vector<const std::vector<int>*> ways(n);
        for (int i = 0; i < n; i++) { place[i] = i; way[i].resize(i + 1); for (int k = 0; k <= i; k++) way[i][k] = k; ways[i] = &way[i]; }
        write(d, piece, ways, place, x); float s = 0;      // all at once, because the text is known already
        for (int i = 0; i < n; i++) { chances({x.begin() + i * D, x.begin() + (i + 1) * D}, 1, z); const int id = i + 1 < n ? target[i] : END; s += id >= 0 && id < head.out && id != UNKNOWN ? std::max(-12.f, z[id]) : -12; }
        return s / n;
    }
};

// ---------------------------------------------------------------- the file

struct Reader {
    const uint8_t *p, *start, *end;
    const uint8_t* take(size_t n) { p = start + ((p - start + 63) & ~size_t(63)); if (p > end || n > size_t(end - p)) throw std::runtime_error("the file is too short"); auto r = p; p += n; return r; }
    template <class T> const T* of(size_t n) { return (const T*)take(n * sizeof(T)); }
    int number() { return *of<int32_t>(1); }
    Lin lin(int in, bool bias = true) { Lin m; m.in = number(); m.out = number(); if (m.in != in || m.out < 1 || m.out > 1'000'000) throw std::runtime_error("not the size it should be"); size_t full = size_t(m.out + PANEL - 1) / PANEL * PANEL; m.w = of<int8_t>(full * m.in); m.sum = of<int32_t>(full); m.scale = of<float>(m.out); if (bias) m.bias = of<float>(m.out); return m; }
    Norm norm() { Norm n; n.w = of<float>(D); n.b = of<float>(D); return n; }
    Table table() { Table t; t.rows = number(); t.scale = *of<float>(1); t.zero = *of<float>(1); if (t.rows < 200 || t.rows > 1'000'000) throw std::runtime_error("not the size it should be"); t.w = of<uint8_t>(size_t(t.rows) * D); return t; }
};
}

void Bridge::stop() { stops++; }
Bridge* Bridge::open(const std::string& file, int threads) {
    int f = ::open(file.c_str(), O_RDONLY | O_CLOEXEC); if (f < 0) return nullptr; struct stat st; if (fstat(f, &st) || st.st_size < 1'000'000) { ::close(f); return nullptr; }
    void* m = mmap(nullptr, st.st_size, PROT_READ, MAP_SHARED, f, 0); ::close(f); if (m == MAP_FAILED) return nullptr;
    auto n = std::make_unique<Net>(std::clamp(threads, 1, 8)); n->base = (const uint8_t*)m; n->size = st.st_size; madvise(m, st.st_size, MADV_WILLNEED);
    try {
        Reader r{n->base, n->base, n->base + n->size}; if (std::memcmp(r.take(8), MAGIC, 8)) return nullptr;
        n->words = r.table(); n->places = r.table(); n->eIn = r.norm();
        for (auto& l : n->enc) { l.n1 = r.norm(); l.k = r.lin(D); l.q = r.lin(D); l.v = r.lin(D); l.o = r.lin(D); l.n2 = r.norm(); l.f1 = r.lin(D); l.f2 = r.lin(2048); }
        n->eOut = r.norm(); n->given = r.table(); n->dIn = r.norm();
        for (auto& l : n->dec) { l.n1 = r.norm(); l.k = r.lin(D); l.q = r.lin(D); l.v = r.lin(D); l.o = r.lin(D); l.n2 = r.norm(); l.ck = r.lin(D); l.cv = r.lin(D); l.cq = r.lin(D); l.co = r.lin(D); l.n3 = r.norm(); l.f1 = r.lin(D); l.f2 = r.lin(2048); }
        n->dOut = r.norm(); n->head = r.lin(D, false); return n.release();
    } catch (const std::exception&) { return nullptr; }
}

/** The recipe: one line for every thing, in the order of the file. "table rows file at scale zero", "norm file at file at", "lin in out file at file at [file at]" (weights, scales, bias). */
std::string Bridge::build(const std::string& recipe, const std::string& folder, const std::string& out) {
    struct Part { std::string name; std::unique_ptr<FILE, int (*)(FILE*)> f{nullptr, fclose}; }; std::vector<Part> open;
    auto get = [&](std::istringstream& s, size_t bytes) { std::string name; long at; if (!(s >> name >> at)) throw std::runtime_error("the recipe is broken"); auto p = std::find_if(open.begin(), open.end(), [&](auto& x) { return x.name == name; });
        if (p == open.end()) { open.push_back({name, {fopen((folder + "/" + name).c_str(), "rb"), fclose}}); p = open.end() - 1; if (!p->f) throw std::runtime_error("missing: " + name); }
        std::vector<uint8_t> b(bytes); if (fseek(p->f.get(), at, SEEK_SET) || fread(b.data(), 1, bytes, p->f.get()) != bytes) throw std::runtime_error("too short: " + name); return b; };
    const std::string tmp = out + ".part"; std::unique_ptr<FILE, int (*)(FILE*)> f(fopen(tmp.c_str(), "wb"), fclose); if (!f) return "cannot write"; size_t at = 0;
    auto put = [&](const void* p, size_t n) { static const char none[64] = {}; size_t gap = (64 - at % 64) % 64; if (fwrite(none, 1, gap, f.get()) != gap || fwrite(p, 1, n, f.get()) != n) throw std::runtime_error("the storage is full"); at += gap + n; };
    try {
        put(MAGIC, 8); std::istringstream lines(recipe); std::string line;
        while (std::getline(lines, line)) {
            std::istringstream s(line); std::string kind; if (!(s >> kind)) continue;
            if (kind == "table") { int32_t rows; float scale, zero; s >> rows; auto w = get(s, size_t(rows) * D); s >> scale >> zero; if (!s) throw std::runtime_error("the recipe is broken"); put(&rows, 4); put(&scale, 4); put(&zero, 4); put(w.data(), w.size()); }
            else if (kind == "norm") { auto w = get(s, D * 4), b = get(s, D * 4); put(w.data(), w.size()); put(b.data(), b.size()); }
            else if (kind == "lin") {
                int32_t in, outs; s >> in >> outs; auto w = get(s, size_t(in) * outs), scale = get(s, size_t(outs) * 4); const size_t full = size_t(outs + PANEL - 1) / PANEL * PANEL; std::vector<int8_t> p(full * in); std::vector<int32_t> sum(full); const auto* a = (const int8_t*)w.data();
                for (int i = 0; i < in; i++) { const int8_t* row = a + size_t(i) * outs; for (int o = 0; o < outs; o++) { p[size_t(o / PANEL) * PANEL * in + size_t(i / 4) * 64 + (o % PANEL) * 4 + i % 4] = row[o]; sum[o] += row[o]; } }
                put(&in, 4); put(&outs, 4); put(p.data(), p.size()); put(sum.data(), full * 4); put(scale.data(), scale.size()); std::string more; auto here = s.tellg(); if (s >> more) { s.seekg(here); auto b = get(s, size_t(outs) * 4); put(b.data(), b.size()); }
            } else throw std::runtime_error("the recipe is broken");
        }
        if (fflush(f.get()) || fsync(fileno(f.get()))) throw std::runtime_error("the storage is full"); f.reset(); if (rename(tmp.c_str(), out.c_str())) throw std::runtime_error("cannot rename"); return "";
    } catch (const std::exception& e) { f.reset(); remove(tmp.c_str()); return e.what(); }
}
