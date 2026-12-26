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
  python - "$width" <<'PY'
import base64,re,sys
from pathlib import Path
folder=Path("visual")/sys.argv[1]
log=(folder/"instrumentation.txt").read_text()
chunks={}
for name,index,chunk in re.findall(r"INSTRUMENTATION_STATUS: visual_chunk=(appearance-[a-z]+):(\d+):([A-Za-z0-9+/=]+)",log):
    chunks.setdefault(name,{})[int(index)]=chunk
for name in ("appearance-color","appearance-effect","appearance-profiles","appearance-typography"):
    parts=chunks[name]
    assert sorted(parts)==list(range(len(parts))),name
    data=base64.b64decode("".join(parts[i] for i in sorted(parts)),validate=True)
    assert data[:2]==b"\xff\xd8" and data[-2:]==b"\xff\xd9",name
    assert len(data)>1000,name
    (folder/(name+".jpg")).write_bytes(data)
    print(name,len(data))
PY
done
