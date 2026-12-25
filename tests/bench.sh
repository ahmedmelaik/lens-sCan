#!/bin/bash
# Times the app in the folder $1 (this one if left out) with 200 documents on an emulator. The numbers only mean something next to another run of the same kind.
P=com.lensscan.app
cd "${1:-.}" || exit 1
R=$P.test/androidx.test.runner.AndroidJUnitRunner
mkdir -p tour
adb uninstall $P > /dev/null 2>&1
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class $P.BenchTest#seed $R | tee tour/seed.txt
adb shell am force-stop $P
adb shell am instrument -w -e class $P.BenchTest#measure $R | tee tour/result.txt
adb pull /sdcard/Android/data/$P/files/bench.txt tour/
adb install -r app/build/outputs/apk/release/app-release.apk
adb logcat -c
adb shell am start -W -n $P/.MainActivity > /dev/null; sleep 20
for i in 1 2 3 4 5 6 7; do
  adb shell am force-stop $P; sleep 3
  adb shell am start -W -n $P/.MainActivity | grep TotalTime | tee -a tour/start.txt
  sleep 6
done
# Once more as after a night on the charger, when Android has compiled what the app's profile names.
adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE $P/androidx.profileinstaller.ProfileInstallReceiver
adb shell cmd package compile -f -m speed-profile $P
for i in 1 2 3 4 5 6 7; do
  adb shell am force-stop $P; sleep 3
  adb shell am start -W -n $P/.MainActivity | grep TotalTime | tee -a tour/start-compiled.txt
  sleep 3
done
sleep 5
sleep 10
adb root > /dev/null; sleep 3; adb wait-for-device
# Counts what is in use, not what waits to be thrown away.
adb shell "kill -10 \$(pidof $P)"; sleep 4
adb shell dumpsys meminfo $P | grep -E "TOTAL PSS|Java Heap|Native Heap" | head -4 | tee tour/memory.txt
adb shell dumpsys gfxinfo $P reset > /dev/null
for i in 1 2 3 4 5 6 7 8; do adb shell input swipe 500 1700 500 500 200; sleep 1; done
for i in 1 2 3 4; do adb shell input swipe 500 700 500 1900 200; sleep 1; done
adb shell dumpsys gfxinfo $P | sed -n '/Total frames/,/99th/p' | tee tour/frames.txt
adb exec-out screencap -p > tour/bench.png
adb logcat -d '*:W' Choreographer:I | grep -iE "Choreographer|Davey|AndroidRuntime|lensscan" | tail -60 > tour/log.txt
