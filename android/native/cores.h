#pragma once
/** Puts the calling thread on the fast cores and ahead of other apps, or back. Threads that it starts meanwhile stay there. */
void fast(bool on);
/** How many fast cores this phone has. 0: all are the same, or it does not tell. */
int fast_cores();
