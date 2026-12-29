#!/usr/bin/env bash
# behind.sh: how fast is the engine when the app is in front, and when it listens behind another app? Without a sound. Shows the home screen for half a minute.
# Android's "background" group has only the slow cores; an app with its listening note belongs into "foreground".
D=$(dirname "$0"); source "$D/lib.sh"; F=/sdcard/Android/data/$P/files; T="${*:-w1}"
for f in $T; do $A push "$D/say/16k/$f.wav" "$F/$f.wav" >/dev/null || exit 1; done
front() { $A shell dumpsys window 2>/dev/null </dev/null | grep -m1 -o "mCurrentFocus=.*" | grep -oE "[a-z.0-9A-Z]+/[A-Za-z.0-9]+"; }
group() { $A shell "cat /proc/\$(pidof $P)/cgroup" </dev/null | grep cpuset | cut -d/ -f2; }
f=$(front); case "$f" in $P/*|*launcher*|*Launcher*) ;; *) echo "somebody is using the phone, not now"; exit 3;; esac
$A shell am start -W -n $P/$N.Main >/dev/null; sleep 1; ask listen on 5; sleep 1; ask listen off 5; heat
echo "== in front: $(front), group $(group)"; ask engine "ear=3 times=3 $T" 40 | grep -E "heard after|FAILED" | cut -c1-90
$A shell am start -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null; sleep 4
echo "== behind the home screen: group $(group)"; (sleep 4; echo "   while it works: group $(group)") & ask engine "ear=3 times=3 $T" 40 | grep -E "heard after|FAILED" | cut -c1-90; wait
$A shell am start -W -n $P/$N.Main >/dev/null; echo "== back: $(front)"; heat
