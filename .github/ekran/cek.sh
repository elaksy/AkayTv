#!/usr/bin/env bash
set -x
DEV="$1"; PKG=com.akay.tv; OUT="shots/$DEV"; mkdir -p "$OUT"
adb install -r -t app/build/outputs/apk/debug/*.apk
adb logcat -c
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "$OUT/$1.png"; }
key() { adb shell input keyevent "$1"; sleep 1.5; }
adb shell am start -n $PKG/.PreviewActivity
shot 01-ana 25
key KEYCODE_DPAD_RIGHT; shot 02-sag 2
key KEYCODE_DPAD_UP; shot 03-yukari 2
key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; shot 04-panel 2
key KEYCODE_DPAD_DOWN; shot 05-alt 2
for i in 1 2 3 4 5 6; do key KEYCODE_DPAD_LEFT; done; shot 06-sol 2
for p in ara gecmis favori; do adb shell am force-stop $PKG; adb shell am start -n $PKG/.PreviewActivity --es page $p; shot 07-$p 8; key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; shot 08-$p-odak 2; done
adb shell am force-stop $PKG; adb shell am start -n $PKG/.PreviewActivity --es page tani; shot 09-tani 15
adb logcat -d | grep -A15 "FATAL EXCEPTION" | head -60 > "$OUT/krasalar.txt" || true
