#!/usr/bin/env bash
# capture.sh <folder>: plays recordings into the app on the phone (clear, quiet, and quiet with the microphone boost) and fetches everything with its times, to look at it on the computer.
D=$(dirname "$0"); source "$D/lib.sh"; O=$1; mkdir -p "$O"
$A shell am start -W -n $P/$N.Main | grep -E "Status" ; sleep 1; heat; ask side both 5; ask tune "" 5; F=/sdcard/Android/data/$P/files
get() { $A pull "$F/$1" "$O/$2" 2>&1 | grep -v "1 file pulled"; }
ask feed "them1 wait=3000 me1 wait=5000 them2" 80 > "$O/clear.txt"; get feed.trace clear.trace
ask feed "softer=16 them1 wait=2000 me1" 60 > "$O/soft.txt"; get feed.trace soft.trace
ask feed "softer=16 near=1 them1 wait=2000 me1" 60 > "$O/near.txt"; get feed.trace near.trace
ask check "" 60 > "$O/check.txt"; get check.trace check.trace; heat
grep -hE "first translated|=> |ran dry" "$O"/{clear,soft,near}.txt | cut -c1-330; cat "$O/check.txt" | grep -E "Good|Bad"; ls -la "$O" | awk '{print $5,$9}'
