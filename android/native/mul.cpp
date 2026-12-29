// One row of 8-bit numbers times a matrix of 8-bit numbers. Built more than once with different CPU flags (see build.sh).
// The matrix lies in panels of 16 outputs; inside a panel come 4 inputs of all 16 outputs, then the next 4 (that is what the dot-product instruction eats).
#include <cstdint>
#include <cstring>
#if defined(__aarch64__)
#include <arm_neon.h>
#elif defined(__AVXVNNI__)
#include <immintrin.h>
#endif
/** x: `rows` rows of `in` numbers, 0..255 with 128 taken off. y: 16 sums for every row. */
extern "C" void MUL(const int8_t* w, const int8_t* x, int in, int rows, int32_t* y) {
#if defined(__ARM_FEATURE_DOTPROD)
    int r = 0;
    for (; r + 4 <= rows; r += 4) {
        int32x4_t s[4][4]; for (auto& a : s) for (auto& b : a) b = vdupq_n_s32(0);
        const int8_t* p = w;
        for (int i = 0; i < in; i += 4, p += 64) {
            int8x16_t w0 = vld1q_s8(p), w1 = vld1q_s8(p + 16), w2 = vld1q_s8(p + 32), w3 = vld1q_s8(p + 48);
#define ROW(k) { int8x16_t v = vreinterpretq_s8_s32(vld1q_dup_s32((const int32_t*)(x + (r + k) * in + i))); s[k][0] = vdotq_s32(s[k][0], w0, v); s[k][1] = vdotq_s32(s[k][1], w1, v); s[k][2] = vdotq_s32(s[k][2], w2, v); s[k][3] = vdotq_s32(s[k][3], w3, v); }
            ROW(0) ROW(1) ROW(2) ROW(3)
        }
        for (int k = 0; k < 4; k++) for (int j = 0; j < 4; j++) vst1q_s32(y + (r + k) * 16 + j * 4, s[k][j]);
    }
    for (; r < rows; r++) {
        int32x4_t s[1][4]; for (auto& b : s[0]) b = vdupq_n_s32(0);
        const int8_t* p = w;
        for (int i = 0; i < in; i += 4, p += 64) { int8x16_t w0 = vld1q_s8(p), w1 = vld1q_s8(p + 16), w2 = vld1q_s8(p + 32), w3 = vld1q_s8(p + 48); ROW(0) }
        for (int j = 0; j < 4; j++) vst1q_s32(y + r * 16 + j * 4, s[0][j]);
    }
#elif defined(__aarch64__)
    for (int r = 0; r < rows; r++) {
        int32x4_t s[4]; for (auto& b : s) b = vdupq_n_s32(0);
        const int8_t* p = w;
        for (int i = 0; i < in; i += 4, p += 64) {
            int8x16_t v = vreinterpretq_s8_s32(vld1q_dup_s32((const int32_t*)(x + r * in + i)));
            for (int j = 0; j < 4; j++) { int8x16_t a = vld1q_s8(p + 16 * j); s[j] = vpadalq_s16(s[j], vpaddq_s16(vmull_s8(vget_low_s8(a), vget_low_s8(v)), vmull_s8(vget_high_s8(a), vget_high_s8(v)))); }
        }
        for (int j = 0; j < 4; j++) vst1q_s32(y + r * 16 + j * 4, s[j]);
    }
#elif defined(__AVXVNNI__)
    // This instruction wants 0..255, so the 128 goes back on here, and off again below.
    const __m256i top = _mm256_set1_epi8((char)0x80), ones = _mm256_set1_epi8(1);
    for (int r = 0; r < rows; r++) {
        __m256i a = _mm256_setzero_si256(), b = a, ca = a, cb = a; const int8_t* p = w;
        for (int i = 0; i < in; i += 4, p += 64) {
            int32_t q; std::memcpy(&q, x + r * in + i, 4); __m256i v = _mm256_xor_si256(_mm256_set1_epi32(q), top), w0 = _mm256_loadu_si256((const __m256i*)p), w1 = _mm256_loadu_si256((const __m256i*)(p + 32));
            a = _mm256_dpbusd_avx_epi32(a, v, w0); b = _mm256_dpbusd_avx_epi32(b, v, w1); ca = _mm256_dpbusd_avx_epi32(ca, ones, w0); cb = _mm256_dpbusd_avx_epi32(cb, ones, w1);
        }
        _mm256_storeu_si256((__m256i*)(y + r * 16), _mm256_sub_epi32(a, _mm256_slli_epi32(ca, 7))); _mm256_storeu_si256((__m256i*)(y + r * 16 + 8), _mm256_sub_epi32(b, _mm256_slli_epi32(cb, 7)));
    }
#else
    for (int r = 0; r < rows; r++) {
        int32_t s[16] = {}; const int8_t* p = w;
        for (int i = 0; i < in; i += 4, p += 64) for (int o = 0; o < 16; o++) for (int k = 0; k < 4; k++) s[o] += int32_t(p[o * 4 + k]) * x[r * in + i + k];
        std::memcpy(y + r * 16, s, sizeof s);
    }
#endif
}
