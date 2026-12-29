#!/usr/bin/env bash
# make-stories.sh: makes the voices for stories.txt, silently, once. What is there already is skipped. Google's free voices have a daily limit.
cd "$(dirname "$0")"; . ./lib.sh
while IFS='|' read -r n who words en; do
  [ -s "say/$n.raw.wav" ] && continue; v=Puck; [ "$who" = a ] && v=Charon
  sleep 16          # the free voices allow only a few a minute
  ask make "$n|$v|$words" 45 </dev/null | grep -v "try" ; $A pull "/sdcard/Android/data/$P/files/$n.wav" "say/$n.raw.wav" </dev/null >/dev/null 2>&1
done < stories.txt
ls say/*.raw.wav | wc -l
