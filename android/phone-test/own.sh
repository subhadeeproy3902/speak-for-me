#!/usr/bin/env bash
# own.sh [names of recordings]: a conversation in the real app with the phone's own engine, OUT LOUD, recorded with the phone's microphone. Then a phrase, typing, memory and heat.
# The recordings (16 kHz, 16 bit) are pushed from phone-test/say/16k. The languages chosen in the app are put back at the end.
D=$(dirname "$0"); source "$D/lib.sh"; F=/sdcard/Android/data/$P/files; T="${*:-w1 w2 w3 w4 m3}"; O=${OUT:-/tmp}
for f in $T; do $A push "$D/say/16k/$f.wav" "$F/$f.wav" >/dev/null || exit 1; done
$A shell am start -W -n $P/$N.Main | grep -E "Status|TotalTime" | paste -sd' '; pid=$($A shell pidof $P); sleep 3; heat
s=$(ask state "" 10); echo "$s" | grep -oE "read=.*memory=[0-9]+MB"; read=$(echo "$s" | grep -oP "read=\K\w+" | head -1); theirs=$(echo "$s" | grep -oP "theirs=\K\w+" | head -1)
for i in $(seq 1 30); do echo "$s" | grep -q "false" && echo "$s" | grep -oE "packs=\[[^]]*\]" | grep -q false || break; sleep 3; s=$(ask state "" 10); done; echo "$s" | grep -oE "packs=\[[^]]*\]"
ask prefs "read=${READ:-bn} theirs=${THEIRS:-ml}" 5; ask listen on 5; sleep 1; ask listen off 5; sleep 4      # with its note, so it keeps the fast cores and the microphone behind another app
echo "== conversation out loud"; ask feed "near=1 rec=1 $(echo $T | sed 's/ / wait=1500 /g')" 110; heat; ${A/15/60} pull "$F/feed-mic.pcm" "$O/own-mic.pcm" 2>&1 | grep -o "[0-9]* bytes"; ${A/15/60} pull "$F/feed.trace" "$O/own.trace" >/dev/null 2>&1
if [ -z "$SHORT" ]; then
echo "== a phrase"; ask say "Thank you" 25; echo "== typing"; ask type "আজ রাতে জল আসবে না?" 20; fi
ask prefs "read=${read,,} theirs=${theirs,,}" 5; ask state "" 10 | grep -oE "read=.*memory=[0-9]+MB"; heat
echo "   same process as at the start: $([ "$pid" = "$($A shell pidof $P)" ] && echo yes || echo NO)"; $A logcat -d -b crash -T "$(date -d '-5 min' '+%m-%d %H:%M:%S.000')" 2>/dev/null | grep -m3 "$P"
