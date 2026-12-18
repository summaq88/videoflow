#!/usr/bin/env bash
PKG=com.videoflow.pro; OUT="$PWD/out-phone"; mkdir -p "$OUT"
adb wait-for-device
adb install -r -g apks/app-debug.apk; adb install -r -g apks/app-debug-androidTest.apk
adb logcat -c; (adb logcat -v time > "$OUT/logcat.txt" 2>&1 &)
timeout 1800 adb shell am instrument -w -r -e class com.videoflow.pro.YoutubeProbeTest $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee "$OUT/instrument.txt"
adb pull /sdcard/Android/data/$PKG/files/reports "$OUT/" || true
exit 0
