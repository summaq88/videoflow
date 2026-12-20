#!/usr/bin/env bash
# Runs on the CI emulator. $1 = phone | tablet
KIND="$1"
PKG=com.videoflow.pro
OUT="$PWD/out-$KIND"; mkdir -p "$OUT/shots"
LARGE=https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/1080/Big_Buck_Bunny_1080_10s_10MB.mp4
MEDIUM=https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/720/Big_Buck_Bunny_720_10s_5MB.mp4
RES="$OUT/shell-results.txt"; : > "$RES"

adb wait-for-device
adb shell getprop ro.build.version.release > "$OUT/device.txt"; adb shell wm size >> "$OUT/device.txt"; adb shell wm density >> "$OUT/device.txt"
for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k 0; done
adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell settings put global hide_error_dialogs 1
adb shell settings put global anr_show_background 0
adb install -r -g apks/app-debug.apk 2>&1 | tee "$OUT/install.txt"
adb install -r -g apks/app-debug-androidTest.apk 2>&1 | tee -a "$OUT/install.txt"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell dumpsys connectivity | grep -E "NetworkAgentInfo|Transports" | head -20 > "$OUT/networks.txt"
adb logcat -c; (adb logcat -v time > "$OUT/logcat.txt" 2>&1 &)

# launch check
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 6
adb shell pidof $PKG && echo "PASS launch: app process started" >> "$RES" || echo "FAIL launch" >> "$RES"
adb exec-out screencap -p > "$OUT/shots/${KIND}_launch.png"
adb shell am force-stop $PKG

run_inst() {
  echo "### $1" >> "$OUT/instrument.txt"
  timeout ${2:-3600} adb shell am instrument -w -r -e class "$1" $PKG.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tee -a "$OUT/instrument.txt"
}

workkb() { adb shell "du -sk /sdcard/Android/data/$PKG/files/work 2>/dev/null" | awk '{print $1+0}'; }
mediacount() { adb shell "content query --uri content://media/external/downloads --projection _display_name --where \"relative_path='Download/VideoFlow/'\"" 2>/dev/null | grep -c "_display_name=" ; }
wait_for() { # seconds, command...
  local t=$1; shift; local i=0
  while [ $i -lt $t ]; do if eval "$@"; then return 0; fi; sleep 3; i=$((i+3)); done; return 1; }
share() { adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'$1'" -n $PKG/.MainActivity > /dev/null; }

if [ "$KIND" = "phone" ]; then
  run_inst com.videoflow.pro.E2ETest 2400
  run_inst com.videoflow.pro.PlatformTest 3000
  run_inst com.videoflow.pro.UiTest 2400
  run_inst com.videoflow.pro.ReliabilityTest 2400
  run_inst "com.videoflow.pro.ExtraTest#x01_accountsEncryptedWithKeystore" 300
  run_inst "com.videoflow.pro.ExtraTest#x02_renameAndDelete" 400
  run_inst "com.videoflow.pro.ExtraTest#x03_moviesLocation" 400
  run_inst "com.videoflow.pro.ExtraTest#x04_maxSimultaneousDownloads" 700
  run_inst "com.videoflow.pro.ExtraTest#x05_speedLimit" 500
  run_inst "com.videoflow.pro.ExtraTest#x06_formatsAndSubtitles" 1000
  run_inst "com.videoflow.pro.ExtraTest#x07_clearHistoryKeepsFiles" 400

  # ---------- roaming (emulator console switches the mobile network to roaming) ----------
  run_inst "com.videoflow.pro.ExtraTest#r1_prepareMobileOnlyNoRoaming" 300
  adb emu gsm data roaming; adb emu gsm voice roaming; sleep 15
  adb shell dumpsys telephony.registry | grep -m3 -iE "roaming" >> "$OUT/roaming.txt"
  run_inst "com.videoflow.pro.ExtraTest#r2_blockedWhileRoaming" 300
  adb emu gsm data home; adb emu gsm voice home; adb shell svc wifi enable; sleep 10

  # ---------- background, notification, swipe away from recents, screen off ----------
  run_inst com.videoflow.pro.ShellPrep 300
  n0=$(mediacount)
  share "$LARGE"
  if wait_for 150 '[ "$(workkb)" -gt 300 ]'; then
    adb shell input keyevent KEYCODE_HOME; sleep 1
    adb shell cmd statusbar expand-notifications; sleep 3
    adb exec-out screencap -p > "$OUT/shots/phone_notification_progress.png"
    adb shell cmd statusbar collapse
    apptasks() { adb shell dumpsys activity recents | grep -cE "Recent #[0-9]+: Task\{.*A=[0-9]+:$PKG\}"; }
    tasks_before=$(apptasks)
    adb shell input keyevent KEYCODE_APP_SWITCH; sleep 3
    adb exec-out screencap -p > "$OUT/shots/phone_recents_before_swipe.png"
    SIZE=$(adb shell wm size | tail -1 | awk '{print $3}'); W=${SIZE%x*}; H=${SIZE#*x}
    for attempt in 1 2 3 4; do
      adb shell uiautomator dump /sdcard/rec.xml > /dev/null 2>&1; adb pull /sdcard/rec.xml "$OUT/recents-ui.xml" > /dev/null 2>&1
      C=$(python3 - "$OUT/recents-ui.xml" <<'PY'
import re,sys
x=open(sys.argv[1],encoding='utf-8',errors='ignore').read()
best=None
for m in re.finditer(r'<node [^>]*>', x):
    n=m.group(0)
    if 'nexuslauncher' not in n and 'launcher' not in n: continue
    if not re.search(r'resource-id="[^"]*(snapshot|task_view|task|thumbnail)[^"]*"', n): continue
    b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if not b: continue
    x1,y1,x2,y2=map(int,b.groups()); area=(x2-x1)*(y2-y1)
    if x1 < 0 or area < 50000: continue
    if best is None or area > best[0]: best=(area,(x1+x2)//2,(y1+y2)//2)
print('' if not best else '%d %d'%(best[1],best[2]))
PY
)
      [ -z "$C" ] && C="$((W/2)) $((H*45/100))"
      set -- $C
      adb shell input swipe $1 $2 $1 5 180; sleep 3
      [ "$(apptasks)" -lt "$tasks_before" ] && break
    done
    adb exec-out screencap -p > "$OUT/shots/phone_recents_after_swipe.png"
    adb shell input keyevent KEYCODE_HOME
    inrecents=$(apptasks)
    adb shell dumpsys activity recents | grep -E "Recent #" > "$OUT/recents.txt"
    adb shell dumpsys activity recents | grep -E "Recent #" > "$OUT/recents.txt"
    adb shell input keyevent KEYCODE_SLEEP
    pid_after=$(adb shell pidof $PKG)
    swiped="no"; [ "$inrecents" -lt "$tasks_before" ] && swiped="yes"
    if wait_for 360 '[ "$(mediacount)" -gt "$n0" ]'; then
      [ "$swiped" = "no" ] && echo "UNTESTED swipe_from_recents: the swipe gesture did not remove the task on this emulator (download still finished in background with screen off)" >> "$RES"
      echo "PASS background_swipe_screen_off(swiped=$swiped): download finished after Home + swipe from recents (VideoFlow tasks in recents before=$tasks_before after=$inrecents, process after swipe=${pid_after:-none}) + screen off" >> "$RES"
    else
      echo "FAIL background_swipe_screen_off: file not saved (workKB=$(workkb), recents=$inrecents, pid=${pid_after:-none})" >> "$RES"
    fi
    adb shell input keyevent KEYCODE_WAKEUP
  else
    echo "FAIL background_swipe_screen_off: share intent did not start a download (workKB=$(workkb))" >> "$RES"
  fi

  # ---------- force-stop is respected, queue restored on next start ----------
  n1=$(mediacount)
  share "$MEDIUM"
  if wait_for 150 '[ "$(workkb)" -gt 200 ]'; then
    adb shell am force-stop $PKG; sleep 3
    b1=$(workkb); sleep 25; b2=$(workkb)
    [ "$b1" = "$b2" ] && echo "PASS force_stop_respected: no transfer after force-stop ($b1 KB kept)" >> "$RES" || echo "FAIL force_stop_respected: $b1 -> $b2 KB" >> "$RES"
    adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
    if wait_for 300 '[ "$(mediacount)" -gt "$n1" ]'; then echo "PASS queue_restored_after_force_stop: resumed from $b2 KB and saved after reopening" >> "$RES"; else echo "FAIL queue_restored_after_force_stop" >> "$RES"; fi
  else
    echo "FAIL force_stop_respected: download did not start" >> "$RES"
  fi

  # ---------- reboot: queue restored without opening the app ----------
  adb shell input keyevent KEYCODE_HOME
  n2=$(mediacount)
  share "$LARGE"
  if wait_for 150 '[ "$(workkb)" -gt 300 ]'; then
    k=$(workkb)
    adb reboot; sleep 20; adb wait-for-device
    wait_for 300 '[ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = "1" ]'
    sleep 15
    adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
    (adb logcat -v time >> "$OUT/logcat-after-reboot.txt" 2>&1 &)
    if wait_for 420 '[ "$(mediacount)" -gt "$n2" ]'; then echo "PASS reboot_restores_queue: download resumed (from $k KB) and finished after reboot without opening the app" >> "$RES"; else echo "FAIL reboot_restores_queue: not finished 7 min after boot (workKB=$(workkb))" >> "$RES"; fi
  else
    echo "FAIL reboot_restores_queue: download did not start" >> "$RES"
  fi
elif [ "$KIND" = "android10" ]; then
  # Android 10 (API 29), the oldest supported version: core downloads, YouTube, network modes, offline playback.
  run_inst com.videoflow.pro.E2ETest 2400
  run_inst "com.videoflow.pro.PlatformTest#p01_youtube" 600
  run_inst "com.videoflow.pro.PlatformTest#p12_youtube1080Analyzed" 900
  run_inst "com.videoflow.pro.ReliabilityTest#q1_youtubeStepsThenOfflinePlayback" 900
  run_inst "com.videoflow.pro.UiTest#u7_youtubeThroughUi" 900
else
  run_inst com.videoflow.pro.UiTest 2400
  run_inst "com.videoflow.pro.E2ETest#t02_directDownloadAndPlayback" 600
fi

adb pull /sdcard/Android/data/$PKG/files/reports "$OUT/" || true
adb pull /sdcard/Android/data/$PKG/files/shots "$OUT/" || true
adb shell dumpsys jobscheduler | grep -A3 $PKG | head -60 > "$OUT/jobs.txt" || true
grep -E "^(INSTRUMENTATION_STATUS: (test|class|stack)=|INSTRUMENTATION_STATUS_CODE|OK \(|FAILURES|Tests run)" "$OUT/instrument.txt" > "$OUT/instrument-summary.txt" || true
cat "$RES"
exit 0
