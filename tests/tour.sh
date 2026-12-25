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
timeout 1200 adb shell am instrument -w -e class $P.TourTest $P.test/androidx.test.runner.AndroidJUnitRunner | tee tour/result.txt
adb pull /sdcard/Android/data/$P/files/shots tour/
adb logcat -d '*:W' AndroidRuntime:E ActivityTaskManager:I | tail -c 400000 > tour/log.txt
# The release build takes over the documents of the walk and has to read the one page whose words were removed.
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am start -W -n $P/.MainActivity
sleep 6
adb exec-out screencap -p > tour/release.png
adb shell pidof $P > tour/release-pid.txt
# Not longer than it needs, but the page has to be read by then.
sleep 40
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell run-as $P sh -c "'cat files/pages/*.words.json'" > tour/release-words.txt
# Moving to a new key keeps the app and its documents.
keytool -genkeypair -keystore try.p12 -storetype PKCS12 -storepass trying -alias app -keyalg RSA -keysize 2048 -validity 100 -dname CN=try
cp app/build/outputs/apk/release/app-release.apk moved.apk
SIGNING_KEY="trying:$(base64 -w0 try.p12)" bash tests/newkey.sh moved.apk > tour/newkey.txt 2>&1
adb install -r moved.apk >> tour/newkey.txt 2>&1
adb shell am start -W -n $P/.MainActivity
sleep 6
adb exec-out screencap -p > tour/newkey.png
adb shell pidof $P > tour/newkey-pid.txt
adb logcat -d -b crash > tour/crash.txt
# From now on the old key must be refused.
adb install -r app/build/outputs/apk/release/app-release.apk > tour/oldkey.txt 2>&1
grep -q "^OK (" tour/result.txt && [ -s tour/release-pid.txt ] && [ -s tour/newkey-pid.txt ] && [ "$(grep -o "الشركة" tour/release-words.txt | wc -l)" -ge 2 ] && grep -q "^Success" tour/newkey.txt && ! grep -q "^Success" tour/oldkey.txt
