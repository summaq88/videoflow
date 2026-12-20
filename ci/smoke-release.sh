#!/usr/bin/env bash
# Installs the signed release APK and downloads a real video through the app's own UI.
APK="$1"; PKG=com.videoflow.pro; OUT=smoke; mkdir -p $OUT
URL=https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/Big_Buck_Bunny_360_10s_1MB.mp4
R=$OUT/results.txt; : > $R
adb wait-for-device
adb shell getprop ro.product.cpu.abilist > $OUT/abilist.txt
adb install -r "$APK" > $OUT/install.txt 2>&1 && echo "PASS install_signed_release" >> $R || echo "FAIL install_signed_release: $(cat $OUT/install.txt)" >> $R
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell dumpsys package $PKG | grep -E "versionName|signatures|pkgFlags" > $OUT/package.txt
adb logcat -c; (adb logcat -v time > $OUT/logcat.txt 2>&1 &)
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 8
adb shell pidof $PKG > /dev/null && echo "PASS launch_release" >> $R || echo "FAIL launch_release" >> $R
adb exec-out screencap -p > $OUT/release_home.png
count() { adb shell "content query --uri content://media/external/downloads --projection _display_name --where \"relative_path='Download/VideoFlow/'\"" 2>/dev/null | grep -c "_display_name=" ; }
n0=$(count)
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'$URL'" -n $PKG/.MainActivity > /dev/null
tapped=0
for i in $(seq 1 60); do
  sleep 3
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb pull /sdcard/ui.xml $OUT/ui.xml > /dev/null 2>&1
  B=$(python3 -c "
import re,sys
x=open('$OUT/ui.xml',encoding='utf-8',errors='ignore').read()
m=re.search(r'resource-id=\"sheetDownload\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',x)
print('' if not m else '%d %d'%((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2))" 2>/dev/null)
  if [ -n "$B" ]; then adb exec-out screencap -p > $OUT/release_quality_sheet.png; adb shell input tap $B; tapped=1; break; fi
  if grep -q 'resource-id="errorCard"' $OUT/ui.xml 2>/dev/null; then break; fi
done
[ $tapped = 1 ] && echo "PASS release_analyze_and_quality_sheet" >> $R || echo "FAIL release_analyze: $(grep -o 'text=\"[^\"]*\"' $OUT/ui.xml | head -20 | tr '\n' ' ')" >> $R
ok=0; for i in $(seq 1 80); do sleep 3; [ "$(count)" -gt "$n0" ] && ok=1 && break; done
adb exec-out screencap -p > $OUT/release_after_download.png
[ $ok = 1 ] && echo "PASS release_real_download_saved_to_Download/VideoFlow" >> $R || echo "FAIL release_real_download" >> $R
grep -E "VFEngine|VFWorker|AndroidRuntime|FATAL" $OUT/logcat.txt | tail -60 > $OUT/logcat-app.txt
cat $R
exit 0
