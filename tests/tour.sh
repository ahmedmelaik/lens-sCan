mkdir -p tour
P=com.lensscan.app
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
sleep 10
adb shell am instrument -w -e class $P.SeedTest $P.test/androidx.test.runner.AndroidJUnitRunner > tour/seed.txt
adb logcat -c
go() {
adb shell am start -W -n $P/.MainActivity > tour/$1-start.txt
sleep $2
adb exec-out screencap -p > tour/$1.png
adb shell pidof $P > tour/$1-pid.txt
adb logcat -d | grep -vE "gms|GoogleApi|ActivityManager" | tail -c 600000 > tour/$1-log.txt
adb logcat -d -b crash > tour/$1-crash.txt
adb logcat -c -b all
}
for k in x86-omp arm-plain arm-omp; do
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell run-as $P sh -c "'rm files/pages/*.words.json'"
adb install -r $k.apk
go $k 40
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell run-as $P sh -c "'cat files/pages/*.words.json'" > tour/$k-words.txt
done
true
