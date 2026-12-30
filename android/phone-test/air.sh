#!/usr/bin/env bash
# air.sh [recordings]: the whole way, as in real life. The computer's loudspeaker plays the people, the phone hears them with its own microphone and answers out loud.
# SINK=<number from "wpctl status"> plays there and nowhere else, so nobody's earbuds are used. LOUD=0.5: how loud. OUT=<folder>: what the microphone heard is put there, and deleted on the phone.
# MIC=<number>: another setting of the microphone. 6: for speech recognition (what the app uses), 7: for calls, 1: the ordinary one.
# Look at "earbuds": when they are connected to the phone, the words of the others go there and not to the loudspeaker. That is meant to be so.
D=$(dirname "$0"); source "$D/lib.sh"; T="${*:-w1 w2 w3 w4}"
$A shell am start -W -n $P/$N.Main </dev/null | grep -oE "TotalTime.*"; sleep 1; s=$(ask state "" 10); read=$(echo "$s" | grep -oP "read=\K\w+" | head -1); theirs=$(echo "$s" | grep -oP "theirs=\K\w+" | head -1); heat
ask prefs "read=${READ:-bn} theirs=${THEIRS:-ml}" 5; ask clear "" 5; [ -n "$MIC" ] && ask tune "mic=$MIC" 5; [ -n "$OUT" ] && ask tape on 5; ask listen on 8; sleep 6; ask state "" 10 | grep -oE "listening=[a-z]+|phase=[A-Za-z]+|waking=[a-z]+|earbuds=[a-z]+" | paste -sd' '
W=$(mktemp -d); n=0; for f in $T; do echo "== $f"; case $f in loud=*) LOUD=${f#loud=}; continue;; esac
  python3 -I "$D/even.py" "$D/say/16k/$f.wav" "$W/$f.wav"; pw-play ${SINK:+--target $SINK} --volume "${LOUD:-0.5}" "$W/$f.wav"
  # until it has said what it heard. A second look, because something may still be coming
  for i2 in 1 2 3 4 5 6; do sleep 1; s=$(ask lines "" 5); k=$(echo "$s" | grep -c "live="); [ "$k" -gt "$n" ] && ! echo "$s" | grep -qE "live=true|voice=(Speaking|Waiting)" && { [ "$k" = "$was" ] && break; was=$k; }; done; n=$k; done
ask lines "" 8; ask listen off 5; [ -n "$OUT" ] && { ask tape off 5; for x in pcm trace; do $A pull "/sdcard/Android/data/$P/files/air.$x" "$OUT/" >/dev/null 2>&1; done; ask clean "" 5; }; ask prefs "read=${read,,} theirs=${theirs,,}" 5; heat; $A logcat -d -b crash -T "$(date -d '-4 min' '+%m-%d %H:%M:%S.000')" 2>/dev/null </dev/null | grep -m3 "$P" || echo "   no crash"
