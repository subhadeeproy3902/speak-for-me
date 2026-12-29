// Laptop test: ./tiny <folder> <pair> [reverse-folder reverse-pair]  reads sentences from stdin.
#include "tiny.h"
#include <chrono>
#include <cstdio>
#include <fstream>
#include <iostream>
#include <iterator>
static std::string slurp(const std::string& p) { std::ifstream f(p, std::ios::binary); return {std::istreambuf_iterator<char>(f), {}}; }
static Tiny* load(const std::string& d, const std::string& p, std::string (&keep)[2]) {
    keep[0] = slurp(d + "/model." + p + ".intgemm.alphas.bin"); keep[1] = slurp(d + "/vocab." + p + ".spm");
    return Tiny::open((const uint8_t*)keep[0].data(), keep[0].size(), (const uint8_t*)keep[1].data(), keep[1].size());
}
int main(int c, char** v) {
    std::string a[2], b[2];
    int beam = getenv("BEAM") ? atoi(getenv("BEAM")) : 1;
    Tiny* f = load(v[1], v[2], a); Tiny* r = c > 4 ? load(v[3], v[4], b) : nullptr;
    if (!f || (c > 4 && !r)) { puts("could not load"); return 1; }
    std::string line; double total = 0; int n = 0;
    while (std::getline(std::cin, line)) {
        auto t = std::chrono::steady_clock::now();
        auto h = f->translate(line, beam, beam);
        std::vector<float> back;
        if (r) for (auto& x : h) back.push_back(r->score(x.text, line));
        double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t).count(); total += ms; n++;
        if (getenv("PICK")) {  // one line per sentence: the pick after checking backwards, its two scores, and what it means
            float k = atof(getenv("PICK")); size_t w = 0;
            for (size_t i = 1; i < h.size(); i++) if (h[i].score + k * back[i] > h[w].score + k * back[w]) w = i;
            printf("%5.2f %5.2f  %s  =>  %s  =>  %s%s\n", h[w].score, back[w], line.c_str(), h[w].text.c_str(), r->translate(h[w].text, 1, 1)[0].text.c_str(), w ? ("   (was: " + h[0].text + ")").c_str() : "");
            continue;
        }
        printf("# %s\n", line.c_str());
        for (size_t i = 0; i < h.size(); i++) {
            if (r) printf("%.3f\t%.3f\t%s\t%s\n", h[i].score, back[i], h[i].text.c_str(), r->translate(h[i].text, 1, 1)[0].text.c_str());
            else printf("%.3f\t%s\n", h[i].score, h[i].text.c_str());
        }
    }
    fprintf(stderr, "average %.1f ms a sentence over %d\n", total / n, n);
}
