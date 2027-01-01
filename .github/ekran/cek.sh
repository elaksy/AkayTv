#!/usr/bin/env bash
# Emülatörde AkayTV'yi açar, ekran görüntüsü alır. Kullanım: cek.sh cihaz uiMode tabYukseklikDp
set -x
DEV="$1"; MODE="$2"; TABDP="$3"
PKG=com.akay.tv
OUT="shots/$DEV"; mkdir -p "$OUT"
RAW="https://raw.githubusercontent.com/${GITHUB_REPOSITORY}/${GITHUB_REF_NAME}/demo"
adb install -r -t app/build/outputs/apk/debug/*.apk
adb shell pm grant com.akay.tv android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -n $PKG/.MainActivity; sleep 5; adb shell am force-stop $PKG
cat > akay.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
<string name="accounts">[{&quot;id&quot;:&quot;d1&quot;,&quot;name&quot;:&quot;Canlı&quot;,&quot;type&quot;:&quot;m3u&quot;,&quot;url&quot;:&quot;$RAW/canli.m3u&quot;,&quot;target&quot;:&quot;live&quot;},{&quot;id&quot;:&quot;d2&quot;,&quot;name&quot;:&quot;Filmler&quot;,&quot;type&quot;:&quot;m3u&quot;,&quot;url&quot;:&quot;$RAW/film.m3u&quot;,&quot;target&quot;:&quot;movie&quot;},{&quot;id&quot;:&quot;d3&quot;,&quot;name&quot;:&quot;Diziler&quot;,&quot;type&quot;:&quot;m3u&quot;,&quot;url&quot;:&quot;$RAW/dizi.m3u&quot;,&quot;target&quot;:&quot;series&quot;}]</string>
<string name="profiles">[{&quot;id&quot;:&quot;default&quot;,&quot;name&quot;:&quot;Deneme&quot;,&quot;pin&quot;:&quot;&quot;,&quot;kids&quot;:false,&quot;avatar&quot;:3}]</string>
<string name="activeAccount">d1</string>
<boolean name="skipSetup" value="true" />
</map>
X
cat > akay_prefs.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
<string name="profileDone">true</string>
<string name="uiMode">$MODE</string>
<string name="splashAnim">false</string>
<string name="autoUpdate">false</string>
<string name="tvNew">true</string>
</map>
X
adb push akay.xml /data/local/tmp/akay.xml; adb push akay_prefs.xml /data/local/tmp/akay_prefs.xml
adb shell chmod 644 /data/local/tmp/akay.xml /data/local/tmp/akay_prefs.xml
adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/akay.xml shared_prefs/akay.xml && cp /data/local/tmp/akay_prefs.xml shared_prefs/akay_prefs.xml'"

SZ=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SZ%x*}; H=${SZ#*x}
DPI=$(adb shell wm density | grep -o '[0-9]*' | tail -1)
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "$OUT/$1.png"; }
key() { adb shell input keyevent "$1"; sleep 2; }
tab() { adb shell input tap $(( W * (2*$1+1) / 12 )) $(( H - TABDP * DPI / 160 )); sleep 6; }

adb shell am start -n $PKG/.MainActivity
shot 01-profil-secimi 20
key KEYCODE_DPAD_CENTER
shot 02-ana-sayfa 25
if [ "$MODE" = tv ]; then
key KEYCODE_DPAD_DOWN; shot 03-odak-1 1
key KEYCODE_DPAD_DOWN; shot 04-odak-2 1
key KEYCODE_DPAD_DOWN; shot 05-odak-raf 1
for i in 1 2 3 4 5; do key KEYCODE_DPAD_UP; done
for i in 1 2 3 4 5; do key KEYCODE_DPAD_LEFT; done; shot 06-sol-menu 1
key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_CENTER; shot 07-menuden-secim 6
key KEYCODE_DPAD_RIGHT; shot 08-icerige-gecis 2
for i in 1 2 3 4 5; do key KEYCODE_DPAD_LEFT; done
for i in 1 2 3 4 5 6; do key KEYCODE_DPAD_DOWN; done; key KEYCODE_DPAD_CENTER; shot 09-ayarlar 5
else
tab 1; shot 03-canli-tv 3
tab 2; shot 04-filmler 3
tab 3; shot 05-diziler 3
tab 5; shot 06-ayarlar 3
# Kumanda taraması: Filmler'de gez, detaya gir, Geri
tab 2; sleep 3
for i in 1 2 3 4 5 6; do key KEYCODE_DPAD_DOWN; done
shot 07-filmler-odak 1
key KEYCODE_DPAD_CENTER
shot 08-secim-sonrasi 3
key KEYCODE_DPAD_CENTER
shot 09-detay 4
key KEYCODE_DPAD_UP
shot 10-detay-yukari 1
key KEYCODE_DPAD_DOWN
shot 11-detay-asagi 1
key KEYCODE_BACK
shot 12-geri 2
key KEYCODE_BACK
shot 13-geri-2 2
fi
adb shell dumpsys activity activities | grep -i "mResumedActivity\|topResumedActivity" > "$OUT/on-plan.txt" || true
adb logcat -d | grep -i "akay\|FATAL\|AndroidRuntime" | tail -150 > "$OUT/krasalar.txt" || true
if command -v convert >/dev/null; then for f in "$OUT"/*.png; do convert "$f" -resize 900x900\> "$f"; done; fi
