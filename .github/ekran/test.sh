#!/usr/bin/env bash
# Kapsamlı gezinme + monkey testi. Kullanım: test.sh cihaz uiMode tabDp
DEV="$1"; MODE="$2"; TABDP="$3"
PKG=com.akay.tv
OUT="shots/$DEV"; mkdir -p "$OUT" tmp
RAW="https://raw.githubusercontent.com/${GITHUB_REPOSITORY}/${GITHUB_REF_NAME}/demo"
LOG="$OUT/rapor.txt"; : > "$LOG"
say() { echo "$*" | tee -a "$LOG"; }
adb install -r -t app/build/outputs/apk/debug/*.apk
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

adb logcat -c
adb shell am start -n $PKG/.MainActivity
sleep 20; shot profil-secimi 1
has_text "Kim izliyor"; has_text "Mobil"; has_text "TV"
# Profil ekranında kullanım türünü değiştir ve geri al
if [ "$MODE" = tv ]; then tap_text "Mobil"; tap_text "TV"; else tap_text "TV"; tap_text "Mobil"; fi
has_text "Devam et"
tap_text "Devam et" || key KEYCODE_DPAD_CENTER
sleep 20; shot ana-sayfa 1; crash_check ana-sayfa
has_text "Ana Ekran"
# Ana sayfa arama
tap_text "Film, dizi veya kanal ara" && { adb shell input text "ornek"; sleep 3; shot ana-arama 1; key KEYCODE_BACK; key KEYCODE_BACK; }
alive arama
for i in 1 2 3; do swipe_up; done; shot ana-kaydir 1
for i in 1 2 3; do adb shell input swipe $((W/2)) $((H/4)) $((W/2)) $((H*3/4)) 300; done
# sekmeler
tab 1; shot canli 2; crash_check canli
swipe_up; shot canli-kaydir 1
tab 2; shot filmler 2; crash_check filmler
tab 3; shot diziler 2; crash_check diziler
tab 4; sleep 12; shot radyo 2; crash_check radyo; has_text "Ulusal Radyolar"
# Filmler: ilk afişe dokun -> detay
tab 2; sleep 2
adb shell input tap $((W/2)) $((H/2)); sleep 5; shot detay-1 1
has_text "Oynat"
tap_text "Listem" ; shot detay-listem 1
key KEYCODE_BACK; sleep 2; shot geri-1 1; alive detay
# Diziler detay
tab 3; adb shell input tap $((W/2)) $((H/2)); sleep 5; shot dizi-detay 1
key KEYCODE_BACK
# Ayarlar
tab 5; shot ayarlar-1 2; crash_check ayarlar
for pg in "Kod ekle" "Hesap yönetimi" "Görünüm ve tema" "Ana sayfa" "Canlı TV"; do
  if tap_text "$pg"; then shot "ayar-$pg" 1; swipe_up; shot "ayar-$pg-2" 1; crash_check "$pg"; key KEYCODE_BACK; sleep 1; fi
done
alive ayar-alt-sayfalar
for i in 1 2 3 4 5 6; do swipe_up; shot ayarlar-k$i 1; done
crash_check ayarlar-kaydir
# Ayarlar: Mobil/TV geçişi
for i in 1 2 3 4 5 6 7 8; do adb shell input swipe $((W/2)) $((H/4)) $((W/2)) $((H*3/4)) 200; done
tap_text "TV" ; shot ayar-tv-modu 3 ; alive tv-modu
tap_text "Mobil"; shot ayar-mobil-modu 3; alive mobil-modu
# Döndürme
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; sleep 4; shot yatay 1; crash_check yatay
tab 0 || true
adb shell settings put system user_rotation 0; sleep 3; shot dikey 1; crash_check dikey
# Uygulamayı kapat/aç
adb shell am force-stop $PKG; sleep 2; adb shell am start -n $PKG/.MainActivity; sleep 15; shot yeniden-acilis 1; alive yeniden
dump; if grep -qi "Nasıl kullanıyorsun" tmp/u.xml; then say "YOK  kullanım türü tekrar soruldu"; else say "OK   kullanım türü tekrar sorulmadı"; fi
tap_text "Mini"; sleep 2; shot pin-dialog 1; has_text "PIN"
adb shell input text 1234; sleep 1; tap_text "Aç"; sleep 15; shot cocuk-profili 1; crash_check cocuk; alive cocuk
tab 1; shot cocuk-canli 2; tab 2; shot cocuk-filmler 2; crash_check cocuk-sekmeler
adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell am start -n $PKG/.MainActivity; sleep 5; alive arka-plan-donus
# Arama tuşu (kumanda)
key KEYCODE_SEARCH; sleep 3; shot arama-tusu 1; alive arama-tusu; key KEYCODE_BACK
# Monkey (rastgele dokunuş) — kras avı
adb logcat -c
adb shell monkey -p $PKG --throttle 400 --pct-syskeys 0 --pct-appswitch 0 -s 7 1200 > tmp/monkey.txt 2>&1
tail -5 tmp/monkey.txt | tee -a "$LOG"
adb shell pidof $PKG >/dev/null && say "OK   monkey sonrası çalışıyor" || say "KRAS monkey sonrası süreç yok"
shot monkey-sonu 2
adb logcat -d | grep -B2 -A14 "FATAL EXCEPTION\|ANR in" | head -80 > "$OUT/monkey-kras.txt"
adb logcat -d | grep -i " E AndroidRuntime\|Exception" | grep -i akay | sort | uniq -c | sort -rn | head -30 > "$OUT/istisnalar.txt"
if command -v convert >/dev/null; then for f in "$OUT"/*.png; do convert "$f" -resize 700x700\> "$f"; done; fi
