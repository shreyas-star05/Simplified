#!/usr/bin/env bash
# Runs Simplified's on-device tests on the CI emulator: a tour of every screen (light, dark and
# other looks) with screenshots, the phone-calendar link in both directions, and a real reminder.
set -uo pipefail
mkdir -p ../ci-out/screens
status=0
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true
./gradlew :app:connectedDebugAndroidTest --no-daemon --stacktrace 2>&1 | tee ../ci-out/emulator-log.txt
[ "${PIPESTATUS[0]}" -eq 0 ] || status=1
find app/build/outputs/connected_android_test_additional_output -name '*.png' -exec cp {} ../ci-out/screens/ \; 2>/dev/null || true
find app/build/outputs/androidTest-results -name '*.xml' -exec cp {} ../ci-out/ \; 2>/dev/null || true
adb logcat -d | grep -E "Simplified|SimplifiedTest|AndroidRuntime|FATAL|TestRunner" | tail -300 > ../ci-out/logcat.txt || true
exit $status
