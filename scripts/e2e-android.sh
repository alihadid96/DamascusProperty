#!/usr/bin/env bash
# Installs the APK on the CI emulator, opens every main screen, saves screenshots
# and fails if the app crashed.
set -u
APK=dist/DamascusProperty.apk
PKG=com.damascusproperty.app
OUT=e2e
mkdir -p $OUT
adb install -r "$APK"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb logcat -c
shot() { sleep "$2"; adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1"; }
go() { adb shell am start -n $PKG/.MainActivity --es route "$1" > /dev/null; }

adb shell am start -n $PKG/.MainActivity > /dev/null; shot 01-home 50
go search;                  shot 02-search 6
go filters;                 shot 03-filters 4
adb shell input keyevent 4; sleep 1
go "property/FIRST";        shot 04-detail 10
SIZE=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
sw() { adb shell input swipe $((W/2)) $((H*85/100)) $((W/2)) $((H*20/100)) 500; }
sw; sw; shot 05-detail-scroll 2
sw; sw; shot 06-detail-scroll2 2
sw; sw; sw; shot 06b-detail-scroll3 2
go "dups/FIRST_MULTI";      shot 07-duplicates 8
go map;                     shot 08-map 20
go "map?focus=jaramana";    shot 09-map-jaramana 12
go compare;                 shot 10-compare 5
go "market/gov:rural";      shot 11-market-rural 5
sw; sw; shot 11b-market-charts 2
go "region/rural";          shot 12-region-rural 4
go more;                    shot 13-more 3
go admin;                   shot 14-admin 3
go "settings";              shot 15-settings 3
# English UI
go "settings"; sleep 2
adb shell input keyevent 4
adb shell am force-stop $PKG
adb logcat -d > $OUT/logcat.txt
if grep -E "FATAL EXCEPTION|AndroidRuntime: Process: $PKG" $OUT/logcat.txt; then
  echo "APP CRASHED"; grep -A40 "FATAL EXCEPTION" $OUT/logcat.txt | head -80; exit 1
fi
echo "no crash"
