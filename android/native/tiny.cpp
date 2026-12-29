// A small CPU engine for Mozilla's "tiny" Firefox translation models (MPL-2.0 weights):
// a Marian transformer encoder (6 layers) and an SSRU decoder (2 layers), 256 wide, 8-bit weights, one shared word table.
// Written for this app so that translating needs no internet and no big library.
#include "tiny.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <memory>
#include <string_view>
#include <unordered_map>
#if defined(__aarch64__)
#include <sys/auxv.h>
#endif

extern "C" int32_t dot_base(const int8_t*, const int8_t*, int);
extern "C" int32_t dot_fast(const int8_t*, const int8_t*, int);

namespace {
using Vec = std::vector<float>;
using DotFn = int32_t (*)(const int8_t*, const int8_t*, int);

DotFn pickDot() {
#if defined(__aarch64__)
    return (getauxval(AT_HWCAP) & (1ul << 20)) ? dot_fast : dot_base;  // HWCAP_ASIMDDP
#elif defined(__x86_64__)
    return __builtin_cpu_supports("avx2") ? dot_fast : dot_base;
#else
    return dot_base;
#endif
}
const DotFn dot8 = pickDot();

template <class T> T rd(const uint8_t* p) { T v; std::memcpy(&v, p, sizeof v); return v; }

// ---------------------------------------------------------------- word pieces (SentencePiece, unigram)

struct Pieces {
    std::vector<std::string_view> piece;
    std::vector<float> value;
    std::vector<uint8_t> type;
    std::unordered_map<std::string_view, int> id;
    size_t longest = 0;
    int unk = 1, eos = 0, bytes[256] = {};               // letters it has never seen are spelled out in bytes
    float floor = 0;

    static uint64_t varint(const uint8_t*& p, const uint8_t* end) {
        uint64_t r = 0;
        for (int s = 0; p < end && s < 64; s += 7) { uint8_t c = *p++; r |= uint64_t(c & 127) << s; if (c < 128) break; }
        return r;
    }
    template <class F> static void fields(const uint8_t* p, const uint8_t* end, F f) {
        while (p < end) {
            uint64_t key = varint(p, end); int wire = key & 7;
            const uint8_t* at = p; uint64_t n = 0;
            if (wire == 0) n = varint(p, end);
            else if (wire == 1) p += 8;
            else if (wire == 5) p += 4;
            else if (wire == 2) { n = varint(p, end); at = p; if (n > uint64_t(end - p)) return; p += n; }
            else return;
            f(int(key >> 3), at, n);
        }
    }
    bool load(const uint8_t* data, size_t size) {
        fields(data, data + size, [&](int f, const uint8_t* p, uint64_t n) {
            if (f != 1) return;
            std::string_view s; float v = 0; int t = 1;
            fields(p, p + n, [&](int g, const uint8_t* q, uint64_t m) {
                if (g == 1) s = {reinterpret_cast<const char*>(q), size_t(m)};
                else if (g == 2) v = rd<float>(q);
                else if (g == 3) t = int(m);
            });
            piece.push_back(s); value.push_back(v); type.push_back(uint8_t(t));
        });
        if (piece.empty()) return false;
        for (size_t i = 0; i < piece.size(); i++) {
            if (type[i] == 2) unk = int(i);
            else if (type[i] == 3) { if (piece[i] == "</s>") eos = int(i); }
            else if (type[i] == 6) bytes[std::stoi(std::string(piece[i].substr(3, 2)), nullptr, 16)] = int(i);
            else { id.emplace(piece[i], int(i)); longest = std::max(longest, piece[i].size()); }
            floor = std::min(floor, value[i]);
        }
        floor -= 10;
        return true;
    }
    static size_t charLen(unsigned char c) { return c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4; }

    std::vector<int> encode(const std::string& text) const {
        std::string t;
        bool gap = true;
        for (char c : text) {
            if (c == ' ' || c == '\n' || c == '\t' || c == '\r') { gap = true; continue; }
            if (gap) { t += "\u2581"; gap = false; }
            t += c;
        }
        size_t n = t.size();
        std::vector<float> best(n + 1, -1e30f); std::vector<int> from(n + 1, -1), with(n + 1, -1);
        best[0] = 0;
        for (size_t i = 0; i < n;) {
            size_t step = std::min(charLen(static_cast<unsigned char>(t[i])), n - i);
            for (size_t j = i + step; j <= std::min(n, i + longest); j += j < n ? charLen(static_cast<unsigned char>(t[j])) : 1) {
                auto it = id.find(std::string_view(t).substr(i, j - i));
                if (it != id.end() && best[i] + value[it->second] > best[j]) { best[j] = best[i] + value[it->second]; from[j] = int(i); with[j] = it->second; }
            }
            if (best[i] + floor > best[i + step]) { best[i + step] = best[i] + floor; from[i + step] = int(i); with[i + step] = unk; }
            i += step;
        }
        std::vector<int> out;
        for (int j = int(n); j > 0 && from[j] >= 0; j = from[j]) {
            if (with[j] != unk || !bytes[t[from[j]] & 255]) out.push_back(with[j]);
            else for (int k = j - 1; k >= from[j]; k--) out.push_back(bytes[t[k] & 255]);
        }
        std::reverse(out.begin(), out.end());
        out.push_back(eos);
        return out;
    }
    std::string decode(const std::vector<int>& ids) const {
        std::string s;
        for (int i : ids) {
            if (type[i] == 6) s += char(std::stoi(std::string(piece[i].substr(3, 2)), nullptr, 16));
            else if (type[i] == 1) s += piece[i];
        }
        std::string out;
        for (size_t i = 0; i < s.size();) {
            if (s.compare(i, 3, "\u2581") == 0) { if (!out.empty()) out += ' '; i += 3; }
            else out += s[i++];
        }
        return out;
    }
};

// ---------------------------------------------------------------- the network

constexpr int D = 256, HEADS = 8, DK = D / HEADS;

/** y = x W + b, with 8-bit W and x rounded to 8 bits just before, exactly as the model was trained to expect. */
struct Affine {
    const int8_t* w = nullptr; const float* b = nullptr;
    int in = 0, out = 0; float qx = 1, back = 1;
    void operator()(const float* x, float* y) const {
        alignas(64) int8_t a[2048];
        for (int i = 0; i < in; i++) a[i] = int8_t(std::clamp(std::nearbyintf(x[i] * qx), -127.f, 127.f));
        for (int j = 0; j < out; j++) y[j] = float(dot8(a, w + size_t(j) * in, in)) * back;
        if (b) for (int j = 0; j < out; j++) y[j] += b[j];
    }
};
struct Norm {
    const float *scale = nullptr, *bias = nullptr;
    void operator()(float* x) const {
        float m = 0, v = 0;
        for (int i = 0; i < D; i++) m += x[i];
        m /= D;
        for (int i = 0; i < D; i++) v += (x[i] - m) * (x[i] - m);
        float k = 1 / std::sqrt(v / D + 1e-6f);
        for (int i = 0; i < D; i++) x[i] = (x[i] - m) * k * scale[i] + bias[i];
    }
};
struct Attention {
    Affine q, k, v, o; Norm norm;
    /** One query against `n` keys and values; adds to x and normalises it. */
    void operator()(float* x, const float* query, const float* keys, const float* values, int n, Vec& tmp) const {
        float mixed[D], y[D];
        tmp.resize(n);
        for (int h = 0; h < HEADS; h++) {
            const float* qh = query + h * DK;
            float top = -1e30f;
            for (int t = 0; t < n; t++) {
                const float* kh = keys + size_t(t) * D + h * DK;
                float s = 0;
                for (int i = 0; i < DK; i++) s += qh[i] * kh[i];
                tmp[t] = s / std::sqrt(float(DK)); top = std::max(top, tmp[t]);
            }
            float sum = 0;
            for (int t = 0; t < n; t++) sum += tmp[t] = std::exp(tmp[t] - top);
            float* mh = mixed + h * DK;
            std::fill(mh, mh + DK, 0.f);
            for (int t = 0; t < n; t++) {
                const float* vh = values + size_t(t) * D + h * DK; float a = tmp[t] / sum;
                for (int i = 0; i < DK; i++) mh[i] += a * vh[i];
            }
        }
        o(mixed, y);
        for (int i = 0; i < D; i++) x[i] += y[i];
        norm(x);
    }
};
struct FeedForward {
    Affine a, b; Norm norm;
    void operator()(float* x) const {
        float h[2048], y[D];
        a(x, h);
        for (int i = 0; i < a.out; i++) h[i] = std::max(h[i], 0.f);
        b(h, y);
        for (int i = 0; i < D; i++) x[i] += y[i];
        norm(x);
    }
};
struct Memory { int n = 0; Vec k[2], v[2]; };             // the sentence, ready for the decoder to look at
struct State { float c[2][D] = {}; };                      // what the decoder remembers
struct Beam { State s; std::vector<int> ids; float sum = 0; bool done = false; };

struct Engine final : Tiny {
    Pieces words;
    const int8_t* table = nullptr; float tableScale = 1, outScale = 1, outQ = 1; const float* outBias = nullptr; int vocab = 0;
    struct { Attention self; FeedForward ff; } enc[6];
    struct { Affine w, f; Norm norm; Attention look; FeedForward ff; } dec[2];

    struct Item { const uint8_t* p; uint64_t type; std::vector<int> shape; size_t bytes; };

    bool load(const uint8_t* d, size_t size) {
        if (size < 16 || rd<uint64_t>(d) != 1) return false;
        uint64_t n = rd<uint64_t>(d + 8);
        if (n > 1000 || 16 + n * 32 > size) return false;
        std::unordered_map<std::string, Item> items;
        const uint8_t *head = d + 16, *names = head + n * 32, *shapes = names;
        for (uint64_t i = 0; i < n; i++) shapes += rd<uint64_t>(head + i * 32);
        const uint8_t* data = shapes;
        for (uint64_t i = 0; i < n; i++) data += 4 * rd<uint64_t>(head + i * 32 + 16);
        data += 8 + rd<uint64_t>(data);
        for (uint64_t i = 0; i < n; i++) {
            const uint8_t* h = head + i * 32;
            uint64_t nameLen = rd<uint64_t>(h), rank = rd<uint64_t>(h + 16), bytes = rd<uint64_t>(h + 24);
            Item it{data, rd<uint64_t>(h + 8), {}, size_t(bytes)};
            for (uint64_t k = 0; k < rank; k++) it.shape.push_back(rd<int32_t>(shapes + 4 * k));
            if (data + bytes > d + size) return false;
            items.emplace(reinterpret_cast<const char*>(names), it);
            names += nameLen; shapes += 4 * rank; data += bytes;
        }
        bool ok = true;
        auto fl = [&](const std::string& s) -> const float* {
            auto it = items.find(s);
            if (it == items.end() || it->second.type != 0x404) { ok = false; return nullptr; }
            return reinterpret_cast<const float*>(it->second.p);
        };
        auto aff = [&](const std::string& pre, const char* w, const char* b) {
            Affine a; auto it = items.find(pre + w);
            const float* q = fl(pre + w + "_QuantMultA");
            if (it == items.end() || !q || it->second.shape.size() != 2) { ok = false; return a; }
            a.in = it->second.shape[0]; a.out = it->second.shape[1];
            if (a.in > 2048 || a.out > 2048) { ok = false; return a; }
            a.w = reinterpret_cast<const int8_t*>(it->second.p);
            a.qx = *q; a.back = 1 / (a.qx * rd<float>(it->second.p + size_t(a.in) * a.out));
            if (b) a.b = fl(pre + b);
            return a;
        };
        auto norm = [&](const std::string& pre) { return Norm{fl(pre + "_ln_scale"), fl(pre + "_ln_bias")}; };
        auto att = [&](const std::string& p) { return Attention{aff(p, "Wq", "bq"), aff(p, "Wk", "bk"), aff(p, "Wv", "bv"), aff(p, "Wo", "bo"), norm(p + "Wo")}; };
        auto ff = [&](const std::string& p) { return FeedForward{aff(p, "W1", "b1"), aff(p, "W2", "b2"), norm(p + "ffn")}; };
        for (int l = 0; l < 6; l++) { std::string p = "encoder_l" + std::to_string(l + 1); enc[l] = {att(p + "_self_"), ff(p + "_ffn_")}; }
        for (int l = 0; l < 2; l++) {
            std::string p = "decoder_l" + std::to_string(l + 1);
            dec[l] = {aff(p + "_rnn_", "W", nullptr), aff(p + "_rnn_", "Wf", "bf"), norm(p + "_rnn_ffn"), att(p + "_context_"), ff(p + "_ffn_")};
        }
        auto t = items.find("Wemb"); const float* q = fl("none_QuantMultA"); outBias = fl("decoder_ff_logit_out_b");
        if (!ok || t == items.end() || t->second.shape.size() != 2 || t->second.shape[1] != D) return false;
        vocab = t->second.shape[0]; table = reinterpret_cast<const int8_t*>(t->second.p);
        tableScale = 1 / rd<float>(t->second.p + size_t(vocab) * D); outQ = *q; outScale = tableScale / outQ;
        return size_t(vocab) <= words.piece.size();
    }

    static void addPosition(float* x, int pos) {
        const int half = D / 2; const float step = std::log(10000.f) / (half - 1);
        for (int i = 0; i < half; i++) { float a = pos * std::exp(-step * i); x[i] += std::sin(a); x[half + i] += std::cos(a); }
    }
    void embed(int id, float* x) const { for (int i = 0; i < D; i++) x[i] = table[size_t(id) * D + i] * tableScale * 16.f; }

    Memory read(const std::vector<int>& ids) const {
        int n = int(ids.size());
        Vec x(size_t(n) * D), q(x.size()), k(x.size()), v(x.size()), tmp;
        for (int t = 0; t < n; t++) { embed(ids[t], &x[size_t(t) * D]); addPosition(&x[size_t(t) * D], t); }
        for (auto& l : enc) {
            for (int t = 0; t < n; t++) { float* p = &x[size_t(t) * D]; l.self.q(p, &q[size_t(t) * D]); l.self.k(p, &k[size_t(t) * D]); l.self.v(p, &v[size_t(t) * D]); }
            for (int t = 0; t < n; t++) { float* p = &x[size_t(t) * D]; l.self(p, &q[size_t(t) * D], k.data(), v.data(), n, tmp); l.ff(p); }
        }
        Memory m; m.n = n;
        for (int l = 0; l < 2; l++) {
            m.k[l].resize(x.size()); m.v[l].resize(x.size());
            for (int t = 0; t < n; t++) { dec[l].look.k(&x[size_t(t) * D], &m.k[l][size_t(t) * D]); dec[l].look.v(&x[size_t(t) * D], &m.v[l][size_t(t) * D]); }
        }
        return m;
    }

    /** One decoder step: takes the previous word piece (-1 at the start), leaves log-probabilities of the next one in `out`. */
    void step(State& s, const Memory& m, int prev, int pos, Vec& out, Vec& tmp) const {
        float x[D] = {}, f[D], w[D], q[D];
        if (prev >= 0) embed(prev, x);
        addPosition(x, pos);
        for (int l = 0; l < 2; l++) {
            auto& d = dec[l];
            d.f(x, f); d.w(x, w);
            for (int i = 0; i < D; i++) {
                float g = 1 / (1 + std::exp(-f[i]));
                s.c[l][i] = g * s.c[l][i] + (1 - g) * w[i];
                x[i] += std::max(s.c[l][i], 0.f);
            }
            d.norm(x);
            d.look.q(x, q);
            d.look(x, q, m.k[l].data(), m.v[l].data(), m.n, tmp);
            d.ff(x);
        }
        alignas(64) int8_t a[D];
        for (int i = 0; i < D; i++) a[i] = int8_t(std::clamp(std::nearbyintf(x[i] * outQ), -127.f, 127.f));
        out.resize(vocab);
        float top = -1e30f;
        for (int k = 0; k < vocab; k++) { out[k] = float(dot8(a, table + size_t(k) * D, D)) * outScale + outBias[k]; top = std::max(top, out[k]); }
        double sum = 0;
        for (int k = 0; k < vocab; k++) if (out[k] > top - 16) sum += std::exp(out[k] - top);
        float z = top + float(std::log(sum));
        for (int k = 0; k < vocab; k++) out[k] -= z;
    }

    std::vector<Hyp> translate(const std::string& text, int beam, int want) override {
        auto src = words.encode(text);
        if (src.size() < 2) return {};
        if (src.size() > 160) { src.resize(160); src.back() = words.eos; }
        Memory m = read(src);
        std::vector<Beam> live(1), done; Vec lp, tmp;
        int limit = std::min(200, int(src.size()) * 3 + 12);
        auto avg = [](const Beam& b) { return b.sum / float(b.ids.size() + (b.done ? 0 : 1)); };
        for (int pos = 0; pos < limit && !live.empty(); pos++) {
            struct Next { float sum; int from, id; };
            std::vector<Next> next;
            for (size_t b = 0; b < live.size(); b++) {
                step(live[b].s, m, live[b].ids.empty() ? -1 : live[b].ids.back(), pos, lp, tmp);
                lp[words.unk] = -1e30f;
                std::vector<int> order(vocab);
                for (int i = 0; i < vocab; i++) order[i] = i;
                int keep = std::min(beam + 1, vocab);
                std::nth_element(order.begin(), order.begin() + keep, order.end(), [&](int p, int q) { return lp[p] > lp[q]; });
                for (int i = 0; i < keep; i++) next.push_back({live[b].sum + lp[order[i]], int(b), order[i]});
            }
            std::sort(next.begin(), next.end(), [](const Next& p, const Next& q) { return p.sum > q.sum; });
            std::vector<Beam> now;
            for (auto& c : next) {
                if (int(now.size()) >= beam) break;
                Beam b = live[c.from]; b.sum = c.sum; b.ids.push_back(c.id);
                if (c.id == words.eos) { b.done = true; done.push_back(std::move(b)); } else now.push_back(std::move(b));
            }
            live = std::move(now);
            if (int(done.size()) >= beam) {
                float bestDone = -1e30f, bestLive = -1e30f;
                for (auto& b : done) bestDone = std::max(bestDone, avg(b));
                for (auto& b : live) bestLive = std::max(bestLive, avg(b));
                if (int(done.size()) >= beam * 2 || bestLive < bestDone) break;
            }
        }
        if (done.empty()) done = std::move(live);
        std::sort(done.begin(), done.end(), [&](const Beam& p, const Beam& q) { return avg(p) > avg(q); });
        std::vector<Hyp> out;
        for (auto& b : done) {
            if (int(out.size()) >= want) break;
            std::string t = words.decode(b.ids);
            bool seen = t.empty();
            for (auto& h : out) seen |= h.text == t;
            if (!seen) out.push_back({t, avg(b)});
        }
        return out;
    }

    float score(const std::string& source, const std::string& target) override {
        auto src = words.encode(source), tgt = words.encode(target);
        if (src.size() < 2 || tgt.size() < 2 || src.size() > 160 || tgt.size() > 200) return -99;
        Memory m = read(src); State s; Vec lp, tmp; float sum = 0;
        for (size_t i = 0; i < tgt.size(); i++) { step(s, m, i ? tgt[i - 1] : -1, int(i), lp, tmp); sum += std::max(lp[tgt[i]], -20.f); }
        return sum / float(tgt.size());
    }
};
}  // namespace

Tiny* Tiny::open(const uint8_t* model, size_t modelSize, const uint8_t* vocab, size_t vocabSize) {
    auto e = std::make_unique<Engine>();
    if (!e->words.load(vocab, vocabSize) || !e->load(model, modelSize)) return nullptr;
    return e.release();
}
