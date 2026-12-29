#!/usr/bin/env bash
# when-ready.sh <apk> <test script>: waits (reading only) until the phone is connected and unlocked, then offers the app and runs the test.
A="timeout 10 adb${PHONE:+ -s $PHONE}"; D=$(dirname "$0"); ok=0
for i in $(seq 1 2800); do
  if $A shell dumpsys power 2>/dev/null | grep -q "mWakefulness=Awake" && $A shell dumpsys window 2>/dev/null | grep -q "mDreamingLockscreen=false"; then ok=$((ok+1)); else ok=0; fi
  [ $ok -ge 2 ] && break; sleep 3
done
[ $ok -ge 2 ] || { echo "the phone was not unlocked"; exit 3; }
date +%T; bash "$D/install.sh" "$1" && { [ -z "$2" ] || bash "$2"; }; echo "done at $(date +%T)"
