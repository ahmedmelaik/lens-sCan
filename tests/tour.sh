mkdir -p tour
P=com.lensscan.app
sleep 15
for k in arm x86; do
adb logcat -c
adb install -r $k.apk
adb shell am start -W -n $P/.MainActivity
sleep 12
adb exec-out screencap -p > tour/$k.png
adb shell pidof $P > tour/$k-pid.txt
adb logcat -d | grep -vE "GoogleApi|gms" | tail -c 900000 > tour/$k-log.txt
adb logcat -d -b crash > tour/$k-crash.txt
adb uninstall $P
done
true
