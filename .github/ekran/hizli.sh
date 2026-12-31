#!/usr/bin/env bash
# Kapsamlı gezinme + monkey testi. Kullanım: test.sh cihaz uiMode tabDp
DEV="$1"; MODE="$2"; TABDP="$3"
PKG=com.akay.tv
OUT="shots/$DEV"; mkdir -p "$OUT" tmp
RAW="https://raw.githubusercontent.com/${GITHUB_REPOSITORY}/${GITHUB_REF_NAME}/demo"
LOG="$OUT/rapor.txt"; : > "$LOG"
say() { echo "$*" | tee -a "$LOG"; }
date +%s > tmp/t0; adb install -r -t app/build/outputs/apk/debug/*.apk
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell am start -n $PKG/.MainActivity; sleep 5; adb shell am force-stop $PKG
cat > tmp/akay.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
<string name="accounts">[{&quot;id&quot;:&quot;d1&quot;,&quot;name&quot;:&quot;Canlı&quot;,&quot;type&quot;:&quot;m3u&quot;,&quot;url&quot;:&quot;$RAW/canli.m3u&quot;,&quot;target&quot;:&quot;live&quot;},{&quot;id&quot;:&quot;d2&quot;,&quot;name&quot;:&quot;Filmler&quot;,&quot;type&quot;:&quot;m3u&quot;,&quot;url&quot;:&quot;$RAW/film.m3u&quot;,&quot;target&quot;:&quot;movie&quot;},{&quot;id&quot;:&quot;d3&quot;,&quot;name&quot;:&quot;Diziler&quot;,&quot;type&quot;:&quot;m3u&quot;,&quot;url&quot;:&quot;$RAW/dizi.m3u&quot;,&quot;target&quot;:&quot;series&quot;}]</string>
<string name="profiles">[{&quot;id&quot;:&quot;default&quot;,&quot;name&quot;:&quot;Deneme&quot;,&quot;pin&quot;:&quot;&quot;,&quot;kids&quot;:false,&quot;avatar&quot;:3},{&quot;id&quot;:&quot;kid&quot;,&quot;name&quot;:&quot;Mini&quot;,&quot;pin&quot;:&quot;1234&quot;,&quot;kids&quot;:true,&quot;avatar&quot;:5}]</string>
<string name="activeAccount">d1</string>
<boolean name="skipSetup" value="true" />
</map>
X
cat > tmp/akay_prefs.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
<string name="profileDone">true</string>
<string name="uiMode">$MODE</string>
<string name="splashAnim">false</string>
<string name="autoUpdate">false</string>
</map>
X
adb push tmp/akay.xml /data/local/tmp/akay.xml; adb push tmp/akay_prefs.xml /data/local/tmp/akay_prefs.xml
adb shell chmod 644 /data/local/tmp/akay.xml /data/local/tmp/akay_prefs.xml
adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/akay.xml shared_prefs/akay.xml && cp /data/local/tmp/akay_prefs.xml shared_prefs/akay_prefs.xml'"
SZ=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SZ%x*}; H=${SZ#*x}
DPI=$(adb shell wm density | grep -o '[0-9]*' | tail -1)
N=0
shot() { sleep "${2:-2}"; N=$((N+1)); adb exec-out screencap -p > "$OUT/$(printf %02d $N)-$1.png"; }
key() { adb shell input keyevent "$1"; sleep 1.5; }
tab() { adb shell input tap $(( W * (2*$1+1) / 12 )) $(( H - TABDP * DPI / 160 )); sleep 5; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml tmp/u.xml >/dev/null 2>&1; }
# metne göre dokun: tap_text "Ayarlar"; çıktı: bulundu/yok
tap_text() {
  dump
  XY=$(python3 - "$1" <<'PY'
import sys,re,xml.etree.ElementTree as ET
t=sys.argv[1].lower()
try: r=ET.parse('tmp/u.xml').getroot()
except Exception: print(''); sys.exit()
for n in r.iter('node'):
    s=(n.get('text') or n.get('content-desc') or '').lower()
    if t in s:
        m=re.findall(r'\d+',n.get('bounds'))
        if len(m)==4:
            print((int(m[0])+int(m[2]))//2,(int(m[1])+int(m[3]))//2); break
PY
)
  if [ -n "$XY" ]; then adb shell input tap $XY; sleep 3; say "OK   dokun: $1"; return 0; else say "YOK  bulunamadı: $1"; return 1; fi
}
has_text() { dump; if grep -qi "$1" tmp/u.xml; then say "OK   ekranda var: $1"; else say "YOK  ekranda yok: $1"; fi; }
crash_check() { if adb logcat -d | grep -q "FATAL EXCEPTION"; then say "KRAS sonrası: $1"; adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -40 >> "$LOG"; adb logcat -c; fi; }
alive() { adb shell pidof $PKG >/dev/null && say "OK   çalışıyor ($1)" || { say "KRAS süreç yok ($1)"; adb shell am start -n $PKG/.MainActivity; sleep 8; }; }
swipe_up() { adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/4)) 400; sleep 1.5; }


udump() { dump; cp tmp/u.xml "$OUT/ui-$1.xml"; python3 - "$OUT/ui-$1.xml" >> "$OUT/ui-$1.txt" <<'PY'
import sys,re,xml.etree.ElementTree as ET
r=ET.parse(sys.argv[1]).getroot()
for n in r.iter('node'):
    t=(n.get('text') or '')+'|'+(n.get('content-desc') or '')
    if t!='|' or n.get('clickable')=='true': print(n.get('class','').split('.')[-1],t,n.get('clickable'),n.get('bounds'))
PY
}
bekle() { n=$(( ${2:-40} / 2 )); for i in $(seq 1 $n); do dump; if grep -qi "$1" tmp/u.xml; then say "OK   göründü: $1 (${i}. deneme)"; return 0; fi; sleep 1; done; say "YOK  görünmedi: $1"; return 1; }
adb logcat -c
adb shell am start -n $PKG/.MainActivity
# --- 1) İlk karşılama: Devam et
bekle "Kim izliyor" 70; shot karsilama 0
has_text "Nasıl kullanıyorsun"; has_text "Devam et"
tap_text "Devam et" || key KEYCODE_DPAD_CENTER
bekle "Merhaba" 70; shot ana 0
# --- 2) Bir kez seçildi: tekrar sorulmamalı
adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity
bekle "Kim izliyor" 40
dump; if grep -qi "Nasıl kullanıyorsun\|Devam et" tmp/u.xml; then say "YOK  seçim tekrar soruldu"; else say "OK   seçim tekrar sorulmadı"; fi
shot karsilama-2 0
tap_text "Deneme" || key KEYCODE_DPAD_CENTER
bekle "Merhaba" 70
# --- 3) Diziler: geçici "Sonuç bulunamadı" var mı? (sık örnekleme)
tab 3
flash=0; got=0
for i in $(seq 1 16); do dump; if grep -qi "Sonuç bulunamadı" tmp/u.xml; then flash=$((flash+1)); fi; if grep -qi "kart\|sonuç" tmp/u.xml && ! grep -qi "Sonuç bulunamadı" tmp/u.xml; then got=1; fi; sleep 0.5; done
say "Diziler: 'Sonuç bulunamadı' görülme sayısı=$flash, içerik geldi=$got"
shot diziler 0
# --- 4) Ayarlar: TMDB alanı yazılamaz
tab 5; sleep 2; tap_text "Hesap yönetimi" >/dev/null; for k in 1 2 3 4 5 6 7 8; do swipe_up; done; shot hesap-alt 0
dump; if grep -qi "TMDB API anahtarı" tmp/u.xml; then say "YOK  TMDB giriş alanı hâlâ var"; else say "OK   TMDB giriş alanı yok"; fi
crash_check hizli
# --- 5) Logo kaynağı: önce (eski APK) / sonra
logo() {
  adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity
  bekle "Kim izliyor" 60; tap_text "Deneme"; bekle "Merhaba" 70
  tab 5; tap_text "Sıralama, EPG"; shot $1-satir
  tap_text "Önce listenin logosu"; shot $1-pencere
  key KEYCODE_BACK
}
adb install -r -t /tmp/once.apk; logo once
adb install -r -t app/build/outputs/apk/debug/*.apk; logo sonra
crash_check logo
say "Süre: $(( $(date +%s) - $(cat tmp/t0) )) sn (betik)"
if command -v convert >/dev/null; then for f in "$OUT"/*.png; do convert "$f" -resize 700x700\> "$f"; done; fi
