#!/bin/sh
set -e
SDK=${SDK:-$HOME/tools/android-sdk}
PLATFORM=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)
OUT=out/test-classes
rm -rf "$OUT"
mkdir -p "$OUT"
javac -source 8 -target 8 -encoding UTF-8 -cp "$PLATFORM" -d "$OUT" \
  src/com/minis/sysline/AutoBrightnessCurve.java \
  tools/AutoBrightnessCurveTest.java
java -cp "$OUT:$PLATFORM" com.minis.sysline.AutoBrightnessCurveTest
