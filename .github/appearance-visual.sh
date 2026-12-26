#!/usr/bin/env bash
set -euo pipefail
mkdir -p visual/360 visual/390
for width in 360 390; do
  adb shell wm density 320
  adb shell wm size "$((width * 2))x1600"
  ./gradlew :features:reader:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=my.noveldokusha.features.reader.ui.ReaderAppearanceVisualTest
  for name in appearance-color appearance-effect appearance-collapsed; do
    path=$(adb shell find /sdcard/Android/data -name "$name.jpg" 2>/dev/null | tr -d '\r' | head -1 || true)
    test -n "$path"
    adb pull "$path" "visual/$width/$name.jpg"
    adb shell rm "$path"
    test -s "visual/$width/$name.jpg"
  done
done
