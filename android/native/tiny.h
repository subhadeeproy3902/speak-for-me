#pragma once
#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

struct Hyp { std::string text; float score; };

/** One translation direction, e.g. Malayalam to English. The files stay memory-mapped: about 17 MB each, not copied. */
struct Tiny {
    static Tiny* open(const uint8_t* model, size_t modelSize, const uint8_t* vocab, size_t vocabSize);
    virtual ~Tiny() = default;
    /** The best `n` translations of one sentence, best first. Score = average log-probability per word piece. */
    virtual std::vector<Hyp> translate(const std::string& text, int beam, int n) = 0;
    /** How likely `target` is as a translation of `source` (average log-probability per word piece). */
    virtual float score(const std::string& source, const std::string& target) = 0;
};
