#!/usr/bin/env bash
# Builds the translation engine for the phone. Run it after a change in this folder:  bash native/build.sh
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}; NDK=$(ls -d "$SDK"/ndk/* | sort -V | tail -1)
CXX="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/clang++ --target=aarch64-linux-android30"
OUT=../app/src/main/jniLibs/arm64-v8a; TMP=$(mktemp -d); mkdir -p "$OUT"
F="-O3 -ffast-math -fPIC -std=c++20 -fvisibility=hidden -Wall -Wno-misleading-indentation"
$CXX $F -march=armv8-a -DDOT=dot_base -c dot.cpp -o "$TMP/base.o" &
$CXX $F -march=armv8.2-a+dotprod -DDOT=dot_fast -c dot.cpp -o "$TMP/fast.o" &
$CXX $F -march=armv8-a -c tiny.cpp -o "$TMP/tiny.o" &
$CXX $F -march=armv8-a -c jni.cpp -o "$TMP/jni.o" &
$CXX $F -march=armv8-a -DMUL=mul_base -c mul.cpp -o "$TMP/mulbase.o" &
$CXX $F -march=armv8.2-a+dotprod -DMUL=mul_fast -c mul.cpp -o "$TMP/mulfast.o" &
$CXX $F -march=armv8-a -c bridge.cpp -o "$TMP/bridge.o" &
$CXX $F -march=armv8-a -c cores.cpp -o "$TMP/cores.o" &
wait
$CXX -shared -static-libstdc++ -Wl,-z,max-page-size=16384 -Wl,--gc-sections -s "$TMP"/*.o -o "$OUT/libtiny.so"
rm -r "$TMP"; ls -l "$OUT/libtiny.so"

# The same engine for the tests on this computer, when KT_LAB names their folder.
if [ -n "${KT_LAB:-}" ]; then
  J=$(dirname "$(find /usr/lib/jvm -name jni.h | head -1)"); mkdir -p "$KT_LAB/bin"; T=$(mktemp -d); G="-O3 -ffast-math -fPIC -std=c++20 -fvisibility=hidden -Wall -Wno-misleading-indentation"
  g++ $G -DDOT=dot_base -c dot.cpp -o "$T/base.o" & g++ $G -mavx2 -DDOT=dot_fast -c dot.cpp -o "$T/fast.o" & g++ $G -c tiny.cpp -o "$T/tiny.o" & g++ $G -c cores.cpp -o "$T/cores.o" & g++ $G -DMUL=mul_base -c mul.cpp -o "$T/mulbase.o" & g++ $G -mavx2 -mavxvnni -DMUL=mul_fast -c mul.cpp -o "$T/mulfast.o" & g++ $G -mavx2 -mfma $(grep -q avx_vnni /proc/cpuinfo && echo -DHAS_VNNI) -c bridge.cpp -o "$T/bridge.o" & g++ $G -I"$J" -I"$J/linux" -c jni.cpp -o "$T/jni.o" & wait
  g++ -shared -s "$T"/*.o -o "$KT_LAB/bin/libtiny.so"; rm -r "$T"; ls -l "$KT_LAB/bin/libtiny.so"
fi
