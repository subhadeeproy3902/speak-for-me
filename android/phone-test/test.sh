#!/usr/bin/env bash
# The whole round: two people talk through the phone, out loud. Then the smaller checks.
D=$(dirname "$0"); source "$D/lib.sh"
echo "== start"; $A shell am start -W -n $P/$N.Main | grep -E "Status|LaunchState|TotalTime" | paste -sd' '; pid=$($A shell pidof $P); sleep 1.5; heat; ask state
echo "== two people talk through the phone"; python3 "$D/talk.py"; python3 "$D/talk-report.py" "$D/talk-log.txt" net; heat
echo "== does it hear itself?"; ask echo "" 40
echo "== phrase"; ask say "Thank you" 25
echo "== the app's own test page"; ask check "" 75
echo "== end"; ask state; heat; echo "   same process as at the start: $([ "$pid" = "$($A shell pidof $P)" ] && echo yes || echo NO)"
