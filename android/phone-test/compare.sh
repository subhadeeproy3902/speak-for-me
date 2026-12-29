#!/usr/bin/env bash
# compare.sh [recordings]: the same conversation in the real app, OUT LOUD, once for every setting in WAYS, recorded with the phone's microphone.
# WAYS="deep=0 deep=1 deep=0 deep=1" (default) compares the voice without and with its deep sounds; "path=0 path=1" the normal volume slider and the one for assistants.
# It never touches the volume, it only writes down where it stands: a test at 8 of 15 says nothing about 15 of 15 (that mistake cost an afternoon).
D=$(dirname "$0"); source "$D/lib.sh"; F=/sdcard/Android/data/$P/files; T="${*:-w1}"; O=${OUT:-/tmp}; k=0
$A shell pidof "$P" >/dev/null || $A shell pm path "$P" | grep -q package || { echo "$P is not on this phone. Say which one with APP=..."; exit 2; }
sound() { $A shell dumpsys audio 2>/dev/null </dev/null | awk '/^- STREAM_(MUSIC|ASSISTANT)/{n=$2} n&&/streamVolume:/{printf "%s %s  ", n, $1; n=""}'; $A shell dumpsys media.audio_flinger 2>/dev/null </dev/null | grep -m1 -oP "raw underrun counters: \K.*"; }
for f in $T; do $A push "$D/say/16k/$f.wav" "$F/$f.wav" >/dev/null || exit 1; done
$A shell am start -W -n $P/$N.Main | grep -oE "TotalTime.*"; sleep 2; s=$(ask state "" 10); read=$(echo "$s" | grep -oP "read=\K\w+" | head -1); theirs=$(echo "$s" | grep -oP "theirs=\K\w+" | head -1); echo "$s" | grep -oE "read=.*memory=[0-9]+MB"
[ -n "$read" ] || { echo "the app does not answer"; exit 2; }
ask prefs "read=bn theirs=ml" 5; sleep 4; heat
for w in ${WAYS:-deep=0 deep=1 deep=0 deep=1}; do k=$((k+1)); ask tune "$w" 5 >/dev/null; echo "== $k $w | $(sound)"; ask feed "near=1 rec=1 $(echo $T | sed 's/ / wait=1200 /g') wait=1500" 75 | cut -c1-420; echo "   $(sound)"
  ${A/15/60} pull "$F/feed-mic.pcm" "$O/$k-$w-mic.pcm" >/dev/null 2>&1; ${A/15/60} pull "$F/feed.trace" "$O/$k-$w.trace" >/dev/null 2>&1; done
ask tune "deep=0 path=0" 5 >/dev/null; ask prefs "read=${read,,} theirs=${theirs,,}" 5; heat; sleep 24; ask state "" 10 | grep -oE "memory=[0-9]+MB"; $A logcat -d -b crash -T "$(date -d '-10 min' '+%m-%d %H:%M:%S.000')" 2>/dev/null | grep -m3 "$P"
