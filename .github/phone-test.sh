#!/usr/bin/env bash
# Runs the phone tests, and keeps screenshots and logs in out/.
mkdir -p out
adb root; sleep 3; adb wait-for-device
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell svc power stayon false
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w -e notClass com.sa7eny.app.RebootPrep com.sa7eny.app.test/androidx.test.runner.AndroidJUnitRunner | tee out/result.txt
adb pull /sdcard/Android/data/com.sa7eny.app/files out/screens || true
adb logcat -d > out/logcat.txt || true
grep -E "Sa7eny|AndroidRuntime" out/logcat.txt | tail -60
grep -q "^OK (" out/result.txt || exit 1

# The phone restarts at night with a PIN set: the alarm must ring before anyone unlocks it.
adb shell am instrument -w -e class com.sa7eny.app.RebootPrep com.sa7eny.app.test/androidx.test.runner.AndroidJUnitRunner
adb shell locksettings set-pin 1234
echo "BEFORE RESTART $(adb shell date), zone $(adb shell getprop persist.sys.timezone)"
adb shell sync
adb reboot
sleep 20; adb wait-for-device
for i in $(seq 90); do
  if adb shell dumpsys activity services com.sa7eny.app/.RingService 2>/dev/null | grep -q "isForeground=true"; then
    sleep 6
    echo "RANG AFTER RESTART at $(adb shell date), user state: $(adb shell dumpsys user | grep -m1 -oE 'RUNNING_[A-Z]+')"
    adb exec-out screencap -p > out/screens/40-after-restart.png
    adb shell dumpsys audio | grep -m3 -E "usage=USAGE_ALARM.*state:started|state:started.*USAGE_ALARM"
    exit 0
  fi
  sleep 5
done
echo "DID NOT RING AFTER RESTART at $(adb shell date), zone $(adb shell getprop persist.sys.timezone)"; adb shell dumpsys alarm | grep -A6 "com.sa7eny.app" | head -40; adb logcat -d | grep -E "Sa7eny|sa7eny" | tail -40
adb exec-out screencap -p > out/screens/40-after-restart.png
exit 1
