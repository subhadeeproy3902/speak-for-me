// Sum of a[i] * b[i] over 8-bit numbers. Built more than once with different CPU flags (see build.sh);
// the compiler turns this plain loop into the fast dot-product instruction where the CPU has it.
#include <cstdint>
extern "C" int32_t DOT(const int8_t* __restrict a, const int8_t* __restrict b, int n) {
    int32_t s = 0;
    for (int i = 0; i < n; i++) s += int32_t(a[i]) * int32_t(b[i]);
    return s;
}
