#!/usr/bin/env bash
set -euo pipefail
mkdir -p qa
trap 'adb logcat -d -s HenryAI HenryLlama System.out TestRunner AndroidRuntime > qa/ai-diagnostic-log.txt || true; adb logcat -d -t 3000 > qa/logcat.txt || true' EXIT
pkg=com.henry.assistant
# Test emulator only: match a lower-end phone resolution and dismiss Android's one-time
# full screen tutorial, ensuring the screenshot contains the app, not the system overlay.
timeout 20 adb shell wm size 720x1600
timeout 20 adb shell wm density 280
timeout 20 adb shell settings put secure immersive_mode_confirmations confirmed
timeout 20 adb shell wm dismiss-keyguard
sleep 8
timeout 20 adb shell dumpsys window > qa/initial-window.txt
apk=$(find build/outputs/apk/debug -name '*.apk' -print -quit)
test_apk=$(find build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)
test -s "$apk"; test -s "$test_apk"
timeout 60 adb install -r -t "$apk"
timeout 60 adb install -r -t "$test_apk"
for mode in IDLE LISTEN SPEAK; do
  timeout 30 adb shell am force-stop "$pkg"
  timeout 45 adb shell am start -W -n "$pkg/.MainActivity" --ez qa_preview true --es qa_state "$mode" | tee "qa/start-$mode.txt"
  grep -q 'Status: ok' "qa/start-$mode.txt"
  sleep 4
  timeout 20 adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" > "qa/focus-$mode.txt" || true
  grep -q "mCurrentFocus.*com.henry.assistant" "qa/focus-$mode.txt"
  timeout 20 adb exec-out screencap -p > "qa/${mode,,}.png"
  test -s "qa/${mode,,}.png"
  if [[ "$mode" = IDLE ]]; then
    timeout 20 adb shell input swipe 180 730 540 980 420
    sleep 1
    timeout 20 adb logcat -d -s HenryRender > qa/touch-rotation.txt
    grep -Eq 'HENRY_TOUCH_ROTATION yaw=[^ ]+ pitch=[^ ]+' qa/touch-rotation.txt
    timeout 20 adb exec-out screencap -p > qa/touch-rotated.png
    sleep 1
    timeout 20 adb exec-out screencap -p > qa/idle_motion.png
  fi
done
timeout 20 adb logcat -d -s HenryRender > qa/gpu-render.txt
timeout 20 adb shell am force-stop "$pkg"
# Test the same live renderer on a true 2160x3840 Android display.
# Keep low-resolution speed samples separate from the UHD screenshot.
timeout 20 adb shell wm size 2160x3840
timeout 45 adb shell am start -W -n "$pkg/.MainActivity" --ez qa_preview true --es qa_state SPEAK | tee qa/start-uhd.txt
grep -q 'Status: ok' qa/start-uhd.txt
sleep 5
timeout 30 adb exec-out screencap -p > qa/uhd.png
timeout 20 adb logcat -d -s HenryRender > qa/uhd-render.txt
timeout 20 adb shell am force-stop "$pkg"
timeout 20 adb shell wm size 720x1600
render_ok=true
python3 tools/check-render.py | tee qa/render-metrics.txt || render_ok=false
# Native model load on Android and real PCM decode, without any UI-idle wait.
timeout 150 adb shell am instrument -w -r -e class com.henry.assistant.HologramInstrumentedTest com.henry.assistant.test/androidx.test.runner.AndroidJUnitRunner | tee qa/instrumentation.txt
grep -q 'OK (1 test)' qa/instrumentation.txt
adb logcat -d -s System.out TestRunner > qa/native-test-log.txt
grep -q 'HENRY_NATIVE_ASR_READY silence_no_wake=true' qa/native-test-log.txt
# Verify the actual non-preview launch and microphone startup on the test emulator.
timeout 20 adb shell pm grant "$pkg" android.permission.RECORD_AUDIO
timeout 30 adb shell am start -W -n "$pkg/.MainActivity" | tee qa/start-real.txt
grep -q 'Status: ok' qa/start-real.txt
mic_ok=false
for attempt in $(seq 1 10); do
  sleep 1
  timeout 10 adb logcat -d -s HenryVoice > qa/real-mic-log.txt
  if grep -q 'HENRY_MIC_READY foreground=true rate=16000' qa/real-mic-log.txt; then mic_ok=true; break; fi
done
timeout 20 adb exec-out screencap -p > qa/real-listening.png
timeout 20 adb shell am force-stop "$pkg"
echo "HENRY_REAL_APP_MIC_READY=$mic_ok"
if [[ "$render_ok" != true || "$mic_ok" != true ]]; then exit 1; fi
# Load the exact, digest-verified production model into private app storage for QA only.
timeout 20 adb shell run-as "$pkg" mkdir -p files/henry-ai
# Transfer as a normal ADB file, then copy with the app UID. Check device storage and digest.
timeout 20 adb shell df -h /data
timeout 240 adb push "$RUNNER_TEMP/henry-test.gguf" /data/local/tmp/henry-test.gguf
timeout 20 adb shell chmod 644 /data/local/tmp/henry-test.gguf
timeout 180 adb shell run-as "$pkg" cp /data/local/tmp/henry-test.gguf files/henry-ai/qwen2.5-1.5b-instruct-q4_k_m.gguf
timeout 60 adb shell run-as "$pkg" sha256sum files/henry-ai/qwen2.5-1.5b-instruct-q4_k_m.gguf | tee qa/model-digest.txt
grep -q '6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e' qa/model-digest.txt
timeout 20 adb shell rm /data/local/tmp/henry-test.gguf
timeout 30 adb shell run-as "$pkg" stat -c %s files/henry-ai/qwen2.5-1.5b-instruct-q4_k_m.gguf | tee qa/model-size.txt
grep -q 1117320736 qa/model-size.txt
# No emulator FPS check. Execute actual Qwen inference and a live public web lookup.
timeout 600 adb shell am instrument -w -r -e class com.henry.assistant.LocalAiInstrumentedTest com.henry.assistant.test/androidx.test.runner.AndroidJUnitRunner | tee qa/ai-instrumentation.txt
grep -q 'OK (2 tests)' qa/ai-instrumentation.txt
adb logcat -d -s HenryAI System.out TestRunner > qa/ai-native-log.txt
grep -q HENRY_LLM_REAL_ANSWERS qa/ai-native-log.txt
grep -q HENRY_WEB_SEARCH_READY qa/ai-native-log.txt
grep -q HENRY_WEB_GROUNDED_ANSWER qa/ai-native-log.txt
echo 'HENRY_EMULATOR_QA_PASS'
