#!/bin/bash
# Runs the walk through the app on the emulator, then opens the small release build to see that it starts.
mkdir -p tour
P=com.lensscan.app
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put secure immersive_mode_confirmations confirmed
# On this slow machine the emulator's own launcher often hangs, and its message would cover our app.
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
sleep 20
adb logcat -c
timeout 600 adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee tour/result.txt
adb pull /sdcard/Android/data/$P/files/shots tour/
adb logcat -d '*:W' AndroidRuntime:E ActivityTaskManager:I | tail -c 400000 > tour/log.txt
adb uninstall $P
adb install app/build/outputs/apk/release/app-release.apk
adb shell am start -W -n $P/.MainActivity
sleep 6
adb exec-out screencap -p > tour/release.png
adb shell pidof $P > tour/release-pid.txt
grep -q "^OK (" tour/result.txt && [ -s tour/release-pid.txt ]
