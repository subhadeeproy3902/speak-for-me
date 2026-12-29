// Phones have a few fast processor cores and several slow ones. Work that is shared evenly takes as long as the slowest of them, and another app may
// take the fast ones at any moment. So the threads that listen and translate ask for the fast cores, and for being served before other apps' threads.
#include "cores.h"
#if defined(__ANDROID__)
#include <cstdio>
#include <sched.h>
#include <sys/resource.h>
#include <unistd.h>

namespace {
struct Cores {
    cpu_set_t all, quick; int count = 0;
    Cores() {
        CPU_ZERO(&all); CPU_ZERO(&quick); long speed[CPU_SETSIZE] = {}, top = 0, low = 0; const int n = (int)sysconf(_SC_NPROCESSORS_CONF);
        for (int i = 0; i < n && i < CPU_SETSIZE; i++) {
            CPU_SET(i, &all); char name[96]; snprintf(name, sizeof name, "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", i);
            if (FILE* f = fopen(name, "r")) { if (fscanf(f, "%ld", &speed[i]) != 1) speed[i] = 0; fclose(f); }
            if (speed[i] > top) top = speed[i]; if (!low || speed[i] < low) low = speed[i];
        }
        if (low == 0) return;      // the phone does not tell
        for (int i = 0; i < n && i < CPU_SETSIZE; i++) if (speed[i] > low) { CPU_SET(i, &quick); count++; }
    }
};
const Cores& cores() { static const Cores c; return c; }
}
int fast_cores() { return cores().count; }
void fast(bool on) {
    const Cores& c = cores();
    if (c.count >= 3) sched_setaffinity(0, sizeof(cpu_set_t), on ? &c.quick : &c.all);      // refused when the app is out of sight, and then it runs where it may
    setpriority(PRIO_PROCESS, 0, on ? -10 : 0);
}
#else
int fast_cores() { return 0; }
void fast(bool) {}
#endif
