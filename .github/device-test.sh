#!/usr/bin/env bash
# Runs on a started emulator: the full journey, then a launch of the APK people install.
set -uo pipefail
out=results; mkdir -p "$out"; status=0
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
run() { # <class> <number of tests> <seconds>
  timeout "$3" adb shell am instrument -w -e class "com.iton.freemusic.$1" \
    com.iton.freemusic.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/journey-$1.txt"
  grep -q "^OK ($2 test" "$out/journey-$1.txt" || status=1
}
# The journey needs an empty library, so it goes first.
run JourneyTest 1 420
run LinkTest 4 720
adb pull /sdcard/Android/data/com.iton.freemusic/files/. "$out/" || true
[ $status = 0 ] || adb logcat -d -t 4000 > "$out/journey-logcat.txt"

adb uninstall com.iton.freemusic
adb logcat -c
adb install app/build/outputs/apk/release/app-release.apk || status=1
adb shell am start -W -n com.iton.freemusic/.MainActivity
sleep 12
adb exec-out screencap -p > "$out/5-release.png"
if ! adb shell pidof com.iton.freemusic; then
  echo "The release app is not running" | tee "$out/release.txt"
  adb logcat -d -b crash > "$out/release-crash.txt"
  status=1
fi
exit $status
