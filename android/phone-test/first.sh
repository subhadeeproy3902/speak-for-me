#!/usr/bin/env bash
# first.sh: the first start and the downloads on a real phone, over the cable and without a sound. OUT= where the pictures go (only of this app's own screens).
# MODELS=<folder with indic-en and en-indic as downloaded> : the English part is taken away and put back over the cable, so nothing is loaded from the internet.
D=$(dirname "$0"); source "$D/lib.sh"; O=${OUT:-/tmp}; F=/sdcard/Android/data/$P/files
short() { ask state "" 10 | grep -oE "$1"; }
shot() { sleep 1.2; $A shell dumpsys window 2>/dev/null </dev/null | grep -m1 mCurrentFocus | grep -q "$P/" && $A exec-out screencap -p > "$O/$1.png" 2>/dev/null </dev/null && echo "   picture $1"; }
$A shell am start -W -n $P/$N.Main </dev/null | grep -oE "TotalTime.*"; sleep 2; heat; short "key=.*memory=[0-9]+MB"
echo "== the introduction"; for n in 0 1 2 3 4 5 6; do ask go "Hello $n" 5; shot "hello-$n"; done
echo "== other pages"; for x in Type Settings Setup Offline Phrases; do ask go $x 5; shot "$x"; done
echo "== typing"; for x in "evide pokunnu" "njan nale rathri pathu manikku varam" "Where is the bus stop?" "নাল কখন আসবেন" "xyzzy" "नमस्ते, कमरा खाली है?"; do ask type "$x" 20; done
[ -n "$MODELS" ] || exit 0
echo "== the English part goes, and has to wait for Wi-Fi when there is only mobile data"; ask prefs "mobile=false" 5
# only when the app itself knows that this is mobile data: otherwise it would really load
if short "net=[A-Za-z]+" | grep -q "net=Mobile"; then ask pack "english off" 5; sleep 2; ask load "" 5; sleep 4; else echo "   not on mobile data, left out"; exit 0; fi; short "net=[A-Za-z]+|packs=\[[^]]*\]"; $A shell dumpsys notification --noredact 2>/dev/null </dev/null | grep -A40 "pkg=$P" | grep -oE "android.(title|text)=[^)]*\)" | sort -u | head -6; shot waiting
echo "== the app is closed in the middle, and opened again"; $A shell am force-stop $P </dev/null; sleep 1; $A shell am start -W -n $P/$N.Main </dev/null | grep -oE "TotalTime.*"; sleep 4; short "packs=\[[^]]*\]"
echo "== the files come over the cable"; for b in indic-en en-indic; do for f in decoder_shared.onnx.data dict.SRC.json dict.TGT.json encoder_model.onnx encoder_model.onnx.data model.SRC model.TGT; do timeout 90 adb ${PHONE:+-s $PHONE} push "$MODELS/$b/$f" "$F/packs/$b/$f" >/dev/null 2>&1 || echo "push $b/$f failed"; done; done
$A shell "chmod 2777 $F/packs $F/packs/*" </dev/null      # folders that the cable made are closed to a freshly installed app
$A shell am force-stop $P </dev/null; sleep 1; $A shell am start -W -n $P/$N.Main </dev/null | grep -oE "TotalTime.*"; for i in $(seq 1 25); do sleep 3; s=$(short "packs=\[[^]]*\]"); echo "   $s"; echo "$s" | grep -q "english:true\|english:done" && break; done; shot loaded
short "key=.*memory=[0-9]+MB"; heat; $A logcat -d -b crash -T "$(date -d '-6 min' '+%m-%d %H:%M:%S.000')" 2>/dev/null </dev/null | grep -m3 "$P" || echo "   no crash"
