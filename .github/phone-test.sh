#!/usr/bin/env bash
# Runs the phone tests, and keeps screenshots and logs in out/.
mkdir -p out
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell svc power stayon false
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w com.sa7eny.app.test/androidx.test.runner.AndroidJUnitRunner | tee out/result.txt
adb pull /sdcard/Android/data/com.sa7eny.app/files out/screens || true
adb logcat -d > out/logcat.txt || true
grep -E "Sa7eny|AndroidRuntime" out/logcat.txt | tail -60
grep -q "^OK (" out/result.txt
