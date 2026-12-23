#!/usr/bin/env bash
# Ставить на емулятор Android TV версію з релізу з її старими налаштуваннями, оновлює до цієї збірки
# й проходить екрани пультом. Кінотеатр — підставний (kino.py), ПК для емулятора — 10.0.2.2.
set -x
OUT="${GITHUB_WORKSPACE:-$PWD}/ci-out"
mkdir -p "$OUT"
PKG=ua.vidbox.tv
n=0
shot() { n=$((n+1)); timeout 30 adb exec-out screencap -p > "$OUT/$(printf %02d $n)-$1.png"; }
key() { for k in "$@"; do adb shell input keyevent "KEYCODE_$k"; sleep 0.7; done; }
bad() { echo "✗ $*" | tee -a "$OUT/FAIL"; }
# на екрані має бути (see) або не бути (hide) цей текст
dump() { timeout 40 adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb exec-out cat /sdcard/ui.xml; }
see() { local ui; ui=$(dump); for t in "$@"; do grep -qF "$t" <<<"$ui" || bad "немає на екрані: $t"; done; }
hide() { grep -qi "text=\"[^\"]*$1" <<<"$(dump)" && bad "зайве на екрані: $1"; }
# запит до підставного кінотеатру: вираз Python над d = {requests, pings, seen}
log() { curl -s http://127.0.0.1:8810/test/log | python3 -c "import json,sys; d=json.load(sys.stdin); sys.exit(0 if ($1) else 1)" || bad "$2"; }

for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 5
adb shell getprop ro.build.version.release
adb shell wm size; adb shell wm density
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true

# ── оновлення поверх встановленого ──
curl -sSfL --retry 3 -o old.apk "https://github.com/${GITHUB_REPOSITORY:-AfricaEE112/tv-hdmi-test}/releases/download/latest/vidbox-tv.apk" || bad "немає APK з релізу"
adb install old.apk || bad "версія з релізу не встановилась"
adb shell dumpsys package $PKG | grep versionName
cat > prefs.xml <<'X'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="server">http://10.0.2.2:8800</string><boolean name="auth" value="true" /><int name="seek_step" value="15" /></map>
X
adb push prefs.xml /data/local/tmp/prefs.xml; adb shell chmod 644 /data/local/tmp/prefs.xml
adb shell run-as $PKG mkdir -p shared_prefs
adb shell run-as $PKG cp /data/local/tmp/prefs.xml shared_prefs/vidbox.xml
sleep 6                                    # «що нового» показуємо, якщо між встановленнями минуло понад 5 с
adb install -r vidbox-tv.apk || { bad "оновлення не стало поверх"; exit 0; }
adb shell dumpsys package $PKG | grep versionName
adb logcat -c

adb shell am start -W -n $PKG/.MainActivity
sleep 9; shot whats-new
see "оновлено до версії"
key BACK; sleep 1
P=$(adb shell run-as $PKG cat shared_prefs/kino.xml)
grep -q '10.0.2.2:8810' <<<"$P" && grep -q 'seek_step" value="15"' <<<"$P" || bad "старі налаштування не перенеслись: $P"
adb shell run-as $PKG cat shared_prefs/vidbox.xml | grep -q server && bad "старі налаштування не стерто"

# ── головна ──
shot home
see "Головна" "Фільми" "Нещодавно додане" "Місто ліхтарів"
hide "vidbox"
key DPAD_RIGHT DPAD_RIGHT; sleep 1; shot home-right
key DPAD_DOWN; sleep 1; shot home-row2
key DPAD_DOWN DPAD_DOWN; sleep 1; shot home-lower

# ── серіал: сторінка, другий сезон, перегляд, «продовжити» ──
key BACK; sleep 1
key DPAD_RIGHT DPAD_RIGHT; sleep 1; shot shows
see "Станція «Обрій»" "Вулиця Паперова"
key DPAD_DOWN DPAD_DOWN DPAD_CENTER; sleep 3; shot show
see "Дивитися" "Сезон 2" "Horizon Station" "1. Назва 1-1"
key DPAD_DOWN DPAD_RIGHT DPAD_CENTER; sleep 1; shot show-season2
see "1. Назва 2-1"
key DPAD_DOWN DPAD_RIGHT; sleep 1; shot show-episode
see "Про що серія 2 сезону 2"
key DPAD_CENTER; sleep 12; shot player
key DPAD_UP; sleep 1; shot player-info
key DPAD_RIGHT; sleep 1; key DPAD_RIGHT; sleep 3; shot player-seek
key DPAD_DOWN; sleep 2; shot player-menu
key BACK; sleep 5
key DPAD_CENTER; sleep 1; shot player-pause
key BACK; sleep 4; shot show-after
see "Продовжити: С2, серія 2"
log "any(p['pos'] > 25 for p in d['pings'])" "позиція не дійшла до кінотеатру"
key MENU; sleep 1
key BACK; sleep 2
key BACK; sleep 1; key BACK; sleep 1; shot home-continue
see "Продовжити перегляд" "С2, серія 2"

# ── фільм: кілька версій, позначка «переглянуто» ──
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity; sleep 7; shot home-again
key BACK; key DPAD_RIGHT; sleep 1
key DPAD_DOWN DPAD_CENTER; sleep 1; shot sort
key DPAD_DOWN DPAD_CENTER; sleep 1; shot films
key DPAD_DOWN DPAD_CENTER; sleep 3; shot film
see "Дивитися" "Позначити переглянутим" "Режисер"
key DPAD_RIGHT DPAD_CENTER; sleep 3; shot film-seen
log "len(d['seen']) >= 1" "позначка «переглянуто» не дійшла"
key BACK; sleep 2; shot films-back

# ── пошук ── AC3 емулятор не грає: має піти потік із Хати
key BACK; key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; sleep 1
key DPAD_DOWN; sleep 1
adb shell input text "loud"; sleep 2; key ENTER; sleep 2; shot search
see "Гучний зал" "Знайдено: 1"
key DPAD_CENTER; sleep 3; key DPAD_CENTER; sleep 14; shot player-live
log "any('/live/' in r for r in d['requests'])" "звук, якого телевізор не грає, не пішов через Хату"

# ── налаштування ──
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity; sleep 7
key BACK DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; sleep 1; shot settings
see "Адреса Хати" "10.0.2.2:8810" "15 с"

# ── кінотеатр не відповідає, а тоді вмикається ──
adb shell am force-stop $PKG
pkill -f e2e/kino.py; sleep 1
adb shell am start -W -n $PKG/.MainActivity; sleep 9; shot offline
see "Кінотеатр не відповідає" "Спробувати ще"
nohup python3 vidbox-tv/e2e/kino.py 8810 /tmp/kino > "$OUT/kino.log" 2>&1 &
sleep 5
key DPAD_CENTER; sleep 6; shot online
see "Нещодавно додане"

timeout 60 adb logcat -d > "$OUT/logcat.txt"
grep -n "$PKG" "$OUT/logcat.txt" | tail -80 > "$OUT/logcat-app.txt" || true
if grep -A 30 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "Process: $PKG"; then
  grep -A 40 "FATAL EXCEPTION" "$OUT/logcat.txt" > "$OUT/CRASH.txt"
  bad "застосунок упав"
fi
[ -f "$OUT/FAIL" ] || touch "$OUT/OK"
exit 0
