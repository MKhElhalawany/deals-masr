#!/usr/bin/env bash
# Runs inside the Android emulator job: install the QA build, sign the test account in, open every screen,
# take a screenshot of each, poke around with random taps, and fail if the app crashed anywhere.
set -u
PKG=com.dealsmasr.app.debug
OUT=qa-shots; mkdir -p "$OUT"
APK=android/app/build/outputs/apk/debug/app-debug.apk
adb install -r -g "$APK" || { echo "install failed"; exit 1; }
adb logcat -c
start() { adb shell am start -W -n $PKG/com.dealsmasr.app.MainActivity "$@" >/dev/null 2>&1; }
DIED=""
shot() { sleep "${2:-7}"; adb exec-out screencap -p > "$OUT/$1.png"; echo "📸 $1"
  [ -z "$(adb shell pidof $PKG 2>/dev/null)" ] && { echo "💀 the app is not running after: $1"; DIED="$DIED $1"; }; }
start --es qa_email "$QA_EMAIL" --es qa_pw "$QA_PW"; shot 00_first_open 20
adb shell am force-stop $PKG; sleep 3; start; shot 01_home 20
for r in "deals?tier=" "deals?tier=new" "deals?tier=mega" "crazy?f=0" "restaurants" "search?q=iphone" "favorites" "orders" "assistant" "settings" "shein_cart"; do
  name=$(echo "$r" | tr '?=&' '___'); start --es route "$r"; shot "r_$name" 9
done
[ -n "${QA_DEAL:-}" ] && { start --es route "product/$QA_DEAL"; shot r_product 12
  adb shell input touchscreen swipe 540 2000 540 700 900; shot r_product_2 4; adb shell input touchscreen swipe 540 2000 540 700 900; shot r_product_3 4; }
start --es route "shein?u="; shot r_shein 25
# random taps / scrolls for 2 minutes inside the app only
adb shell monkey -p $PKG --pct-syskeys 0 --throttle 250 -s 42 400 >/dev/null 2>&1; shot 99_after_monkey 3
adb logcat -d > "$OUT/logcat.txt"
CRASH=$(grep -nE "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" | head -20)
if [ -n "$CRASH" ] || [ -n "$DIED" ]; then
  echo "app gone after:$DIED"
  echo "❌ the app crashed:"; grep -A25 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -60
  echo "crash=yes" >> "$GITHUB_OUTPUT"
else
  echo "✅ no crash on any screen"; echo "crash=no" >> "$GITHUB_OUTPUT"
fi
