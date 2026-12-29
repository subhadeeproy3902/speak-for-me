#!/usr/bin/env bash
# crackle.sh <test apk> <arguments>: does the loudspeaker get its sound in time while the engine works? Without a sound and without installing anything.
# Android's sound system counts every time its mixer came too late ("empty"). Each one is a hole of some milliseconds in a voice: a crackle. quiet=12 seconds, work=0 without the engine.
. "$(dirname "$0")/lib.sh"; count() { $A shell dumpsys media.audio_flinger 2>/dev/null </dev/null | grep -m1 -oP "raw underrun counters: \K.*"; }
echo "before: $(count)"; bash "$(dirname "$0")/bench.sh" "$@" | while read -r l; do case "$l" in COUNT) echo "   $(count)";; *battery*|worked*|*rror*|*xception*|the*) echo "$l";; esac; done; echo "after: $(count)"
