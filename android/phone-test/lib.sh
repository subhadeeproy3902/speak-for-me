# Shared by the phone tests. The phone answers in its log under "Probe". Nothing here presses a button: Xiaomi does not allow that.
N=io.github.subhadeeproy3902.speakforme; P=${APP:-$N}; A="timeout 15 adb${PHONE:+ -s $PHONE}"      # PHONE: which one, when several are connected (adb devices). APP: another application id
answers() { $A logcat -d -T "$1" -s Probe:I 2>/dev/null | grep -oP "Probe\s+: \K.*"; }
# ask <command> <argument> <seconds>
ask() { local from; from=$($A shell "date '+%m-%d %H:%M:%S.000'"); $A shell "am broadcast -f 0x10000000 -n $P/$N.Probe --es do '$1' --es a '$2'" >/dev/null 2>&1
  for i in $(seq 1 $((${3:-10} * 2))); do sleep .5; answers "$from" | grep -q "^END $1" && break; done
  answers "$from" | grep -v "^END" | sed "s/^/   /"; answers "$from" | grep -q "^END $1" || echo "   NO ANSWER to $1 within ${3:-10} s; running: $($A shell pidof $P)"; }
heat() { $A shell dumpsys battery | awk '/^ *level:/{l=$2} /^ *temperature:/{t=$2/10} END{print "   battery " l "%, " t " °C"}'; }
