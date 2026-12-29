#!/usr/bin/env bash
# install.sh <apk>: offers the app to the phone. A pop-up that nobody touches closes after ~12 s and may be shown once more; a real "Deny" is respected.
A="adb${PHONE:+ -s $PHONE}"
for try in 1 2; do
  from=$($A shell "date '+%m-%d %H:%M:%S.000'"); out=$(timeout 60 $A install --no-incremental -r "$1" 2>&1 | grep -v "^$" | tail -2 | paste -sd" "); echo "try $try at $from: $out"
  echo "$out" | grep -q Success && exit 0
  log=$($A logcat -d -b events -T "$from" 2>/dev/null | grep AdbInstallActivity)
  b=$(echo "$log" | grep -m1 wm_create_activity | awk '{print $2}'); e=$(echo "$log" | grep -m1 wm_finish_activity | awk '{print $2}')
  open=$(python3 -c "import sys;f=lambda t:sum(float(x)*m for x,m in zip(t.split(':'),(3600,60,1)));print(round(f(sys.argv[2])-f(sys.argv[1]),1))" "$b" "$e" 2>/dev/null); echo "   pop-up was open ${open:-?} s"
  # shorter than half a second: the phone closed it itself before anybody could see it
  [ -n "$open" ] && python3 -c "import sys;sys.exit(0 if .5<float(sys.argv[1])<9.5 else 1)" "$open" && { echo "   it was closed by hand: stopping"; exit 2; }
  sleep 14
done
exit 1
