#!/usr/bin/env bash
set -euo pipefail
mkdir -p visual/360 visual/390
./gradlew :features:reader:assembleDebugAndroidTest
apk=$(find features/reader/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)
test -s "$apk"
buildtools=$(find "$ANDROID_HOME/build-tools" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -1)
pkg=$("$buildtools/aapt" dump badging "$apk" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)
test -n "$pkg"
adb install -r -t "$apk"
adb shell pm list instrumentation
for width in 360 390; do
  adb shell wm density 320
  adb shell wm size "$((width * 2))x1600"
  adb shell am force-stop "$pkg"
  adb shell am instrument -w -r -e class my.noveldokusha.features.reader.ui.ReaderAppearanceVisualTest "$pkg/androidx.test.runner.AndroidJUnitRunner" | tee "visual/$width/instrumentation.txt"
  grep -Eq 'OK \(1 test\)' "visual/$width/instrumentation.txt"
  for name in appearance-color appearance-effect appearance-profiles appearance-typography; do
    adb exec-out run-as "$pkg" cat "files/$name.jpg" > "visual/$width/$name.jpg"
    python -c 'from pathlib import Path; import sys; b=Path(sys.argv[1]).read_bytes(); assert b[:2]==bytes.fromhex("ffd8") and b[-2:]==bytes.fromhex("ffd9")' "visual/$width/$name.jpg"
    adb shell run-as "$pkg" rm "files/$name.jpg"
  done
done
