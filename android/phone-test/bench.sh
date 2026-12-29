#!/usr/bin/env bash
# bench.sh <test apk> <arguments>: runs the engine on the phone without the app, see Bench.kt. The files lie in /data/local/tmp/sfm.
. "$(dirname "$0")/lib.sh"; D=/data/local/tmp/sfm; W=$(mktemp -d); heat
unzip -qoj "$1" 'lib/arm64-v8a/*' assets/hear/plan.onnx -d "$W"; ${A/15/60} push "$W"/. $D/lib/ >/dev/null; $A shell mv $D/lib/plan.onnx $D/plan.onnx; ${A/15/60} push "$1" $D/bench.apk >/dev/null; shift
timeout ${LIMIT:-100} adb ${PHONE:+-s $PHONE} shell "cd $D && CLASSPATH=$D/bench.apk LD_LIBRARY_PATH=$D/lib app_process -Djava.library.path=$D/lib:/system/lib64 / $N.Bench $D $*" 2>&1 | cut -c1-600; heat
