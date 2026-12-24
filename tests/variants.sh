set -e
G=app/build.gradle.kts
R=app/build/outputs/apk/release/app-release.apk
./gradlew --no-daemon assembleDebug assembleDebugAndroidTest assembleRelease
cp $R arm-omp.apk
sed -i 's/"armeabi-v7a"/"armeabi-v7a", "x86_64"/' $G
./gradlew --no-daemon assembleRelease; cp $R x86-omp.apk
sed -i 's/, "x86_64"//' $G
sed -i 's/tesseract4android-openmp/tesseract4android/' gradle/libs.versions.toml
./gradlew --no-daemon assembleRelease; cp $R arm-plain.apk
