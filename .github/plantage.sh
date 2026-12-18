#!/bin/bash
# Provoque un plantage et vérifie que le tableau de bord se rouvre tout seul (relance auto).
mkdir -p shots
R=shots/resultats.txt
PKG=com.samoth.dash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell wm size 1280x800
adb shell wm density 240
B=$(printf '%s' '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="url">http://10.0.2.2:9/lovelace</string><string name="refresh">test</string><boolean name="askedExempt" value="true" /></map>' | base64 -w0)
adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs; echo $B | base64 -d > shared_prefs/dash.xml'"
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell am start -n $PKG/.MainActivity
sleep 15
echo "== avant plantage" >> $R; adb shell dumpsys window | grep -m1 mCurrentFocus >> $R
# Plantage natif du processus principal, comme sur la tablette (signal SIGSEGV)
P=$(adb shell pidof $PKG | tr -d '\r' | cut -d' ' -f1)
echo "pid avant : $P" >> $R
adb shell run-as $PKG kill -11 $P
sleep 4
echo "== juste après plantage" >> $R; adb shell dumpsys window | grep -m1 mCurrentFocus >> $R
sleep 40
echo "== 40 s après" >> $R; adb shell dumpsys window | grep -m1 mCurrentFocus >> $R
echo "pid après : $(adb shell pidof $PKG | tr -d '\r')" >> $R
adb shell input swipe 5 400 600 400 300
sleep 4
adb exec-out screencap -p > shots/reglages.png
adb shell dumpsys window | grep -m1 mCurrentFocus >> $R
adb logcat -d -b crash | grep -m3 -E 'pid:|signal' >> $R
adb logcat -d -s SamothDash:I | tail -5 >> $R
