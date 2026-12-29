#pragma once
#include <cstdint>
#include <string>
#include <vector>

/** A translation in the translator's own word pieces. Score = average log-probability per piece. */
struct Path { std::vector<int> ids; float score; };

/** IndicTrans2 (the small version, 18 + 18 layers, 512 wide) with 8-bit weights. The file stays memory-mapped, so it takes hardly any memory of its own. */
struct Bridge {
    /** Makes that file out of the downloaded ones. `recipe` says where in them every matrix lies. Empty when it worked, or what went wrong. */
    static std::string build(const std::string& recipe, const std::string& folder, const std::string& out);
    static Bridge* open(const std::string& file, int threads);
    virtual ~Bridge() = default;
    /** The best translations, best first. With `beam` 1 it takes the likeliest piece every time. */
    virtual std::vector<Path> translate(const std::vector<int>& source, int beam, int most) = 0;
    /** How likely `target` is as a translation of `source`. */
    virtual float score(const std::vector<int>& source, const std::vector<int>& target) = 0;
    /** Fetches back what the phone has thrown out of its memory meanwhile, so that the next sentence does not have to wait for it. */
    virtual void touch() const = 0;
    /** What is being translated right now is no longer wanted: it ends at once, with nothing. */
    static void stop();
};
