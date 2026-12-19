#!/usr/bin/env bash
# Ставить VidBox на емулятор Android TV, підключає до тестового сервера (ПК для емулятора — 10.0.2.2)
# і проходить екрани пультом, знімаючи скріншоти.
set -x
OUT="${GITHUB_WORKSPACE:-$PWD}/ci-out"
mkdir -p "$OUT"
PKG=ua.vidbox.tv
n=0
shot() { n=$((n+1)); timeout 30 adb exec-out screencap -p > "$OUT/$(printf %02d $n)-$1.png"; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.7; done; }
focus() { timeout 20 adb shell dumpsys window windows | grep -E "mCurrentFocus" | head -1; }

for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 5
adb shell getprop ro.build.version.release
adb shell wm size; adb shell wm density
adb install -r vidbox-tv.apk || { echo "install failed" > "$OUT/FAIL"; exit 0; }
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
adb logcat -c

# перший запуск з адресою сервера
adb shell am start -W -n $PKG/.MainActivity --es server 10.0.2.2:8800
sleep 10
shot home
key KEYCODE_DPAD_DOWN; sleep 1; shot home-row2
key KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT; sleep 1; shot home-row2-right
key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; sleep 1; shot home-lower

# вкладка «Аніме»
key KEYCODE_BACK; sleep 1; shot tabs
key KEYCODE_DPAD_RIGHT; sleep 3; shot anime
key KEYCODE_DPAD_DOWN; sleep 1; shot anime-focus
key KEYCODE_DPAD_CENTER; sleep 5; shot anime-title
# перша кнопка — «Дивитися»
key KEYCODE_DPAD_CENTER; sleep 9; shot player-anime
key KEYCODE_DPAD_UP; sleep 1; shot player-controls
key KEYCODE_DPAD_RIGHT; sleep 2; shot player-seek
key KEYCODE_DPAD_DOWN; sleep 2; shot player-menu
key KEYCODE_BACK; sleep 1
key KEYCODE_BACK KEYCODE_BACK; sleep 3; shot back-to-title
key KEYCODE_BACK; sleep 3

# «Бібліотека»
key KEYCODE_BACK; sleep 1
key KEYCODE_DPAD_RIGHT; sleep 3; shot library
key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; sleep 1; shot library-grid
key KEYCODE_MENU; sleep 2; shot card-menu
key KEYCODE_BACK; sleep 1

# «Пошук»: AC3-звук емулятор не грає — має спрацювати перекодування на Хаті
key KEYCODE_BACK; sleep 1
key KEYCODE_DPAD_RIGHT; sleep 2
key KEYCODE_DPAD_DOWN; sleep 1
adb shell input text "AC3"; sleep 2
shot search
key KEYCODE_ENTER; sleep 2; shot search-results
key KEYCODE_DPAD_CENTER; sleep 14; shot player-ac3
key KEYCODE_DPAD_UP; sleep 1; shot player-ac3-controls
key KEYCODE_BACK KEYCODE_BACK; sleep 3

# «Налаштування»
key KEYCODE_BACK; sleep 1
key KEYCODE_DPAD_RIGHT; sleep 2; shot settings

# HEVC — програмний декодер емулятора: «Авто» має піти через Хату
key KEYCODE_DPAD_LEFT; sleep 2
key KEYCODE_DPAD_DOWN; sleep 1
key KEYCODE_MOVE_END KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL
adb shell input text "HEVC"; sleep 2
key KEYCODE_ENTER; sleep 2
key KEYCODE_DPAD_CENTER; sleep 14; shot player-hevc
key KEYCODE_BACK KEYCODE_BACK; sleep 2

# пароль: вмикаємо на сервері, згортаємо апку й відкриваємо знову — має спитати
curl -s -X POST -H 'Content-Type: application/json' -d '{"password":"1234"}' http://127.0.0.1:8800/api/password; echo
key KEYCODE_HOME; sleep 2
adb shell am start -n $PKG/.MainActivity; sleep 6; shot lock
adb shell input text "0000"; key KEYCODE_ENTER; sleep 3; shot lock-wrong
adb shell input text "1234"; key KEYCODE_ENTER; sleep 8; shot unlocked
key KEYCODE_HOME; sleep 2
adb shell am start -n $PKG/.MainActivity; sleep 5; shot lock-again
adb shell input text "1234"; key KEYCODE_ENTER; sleep 8; shot unlocked-again

timeout 60 adb logcat -d > "$OUT/logcat.txt"
grep -n "VidBox\|ua.vidbox.tv" "$OUT/logcat.txt" | tail -80 > "$OUT/logcat-app.txt" || true
cp /tmp/vidbox-server.log "$OUT/" 2>/dev/null || true
if grep -A 30 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "Process: $PKG"; then
  grep -A 40 "FATAL EXCEPTION" "$OUT/logcat.txt" > "$OUT/CRASH.txt"
  echo "crash" > "$OUT/FAIL"
else
  touch "$OUT/OK"
fi
exit 0
