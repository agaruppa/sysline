#!/bin/sh
# SysLine — build without Gradle: aapt2 + javac + d8 + zipalign (+ optional apksigner).
#
# Requirements: Android SDK (build-tools + a platform android.jar) and a JDK (11+;
# JDK 17 recommended, javac -source/-target 8 with -bootclasspath android.jar).
#
# Usage:
#   sh build.sh                       # unsigned APK -> ./SysLine-4.7.apk (aligned)
#   KS=/path/key.p12 KS_PASS_FILE=/path/.keypass KS_ALIAS=sysline sh build.sh
#                                     # same, signed (v1+v2+v3)
#
# Env overrides: SDK, BT (build-tools dir), PLATFORM (android.jar), OUT, NAME,
#                KS, KS_ALIAS, KS_PASS_FILE, VERSION_CODE, VERSION_NAME.
set -e

SDK=${SDK:-/opt/android-sdk}
if [ -z "$BT" ]; then
  BT=$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1)
fi
if [ -z "$PLATFORM" ]; then
  PLATFORM=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)
fi
OUT=${OUT:-out}
NAME=${NAME:-SysLine-4.7.apk}
VERSION_CODE=${VERSION_CODE:-11}
VERSION_NAME=${VERSION_NAME:-4.7}
KS_ALIAS=${KS_ALIAS:-sysline}

echo "== SDK: $SDK"
echo "== build-tools: $BT"
echo "== platform: $PLATFORM"
echo "== version: $VERSION_NAME ($VERSION_CODE)"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== aapt2 compile"
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"

echo "== aapt2 link"
"$BT/aapt2" link -I "$PLATFORM" \
  --manifest AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  -o "$OUT/unsigned.apk" \
  "$OUT/res.zip"

echo "== javac"
javac -source 8 -target 8 -encoding UTF-8 -nowarn \
  -bootclasspath "$PLATFORM" -cp "$PLATFORM" \
  -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java')

echo "== d8"
if [ -x "$BT/d8" ]; then
  "$BT/d8" --min-api 26 --lib "$PLATFORM" --output "$OUT/dex" \
    $(find "$OUT/classes" -name '*.class')
else
  # в build-tools 36.0.0 нет скрипта d8 — зовём jar напрямую (JDK 11+)
  java -Xmx1g -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 \
    --lib "$PLATFORM" --output "$OUT/dex" \
    $(find "$OUT/classes" -name '*.class')
fi

echo "== add classes.dex"
cp "$OUT/unsigned.apk" "$OUT/withdex.apk"
if command -v zip >/dev/null 2>&1; then
  (cd "$OUT/dex" && zip -q -j "$(cd ../ && pwd)/withdex.apk" classes.dex)
else
  # на некоторых хостах нет zip — добавляем classes.dex через python3
  python3 -c 'import sys,zipfile; z=zipfile.ZipFile(sys.argv[1],"a",zipfile.ZIP_DEFLATED); z.write(sys.argv[2],"classes.dex"); z.close()' \
    "$OUT/withdex.apk" "$OUT/dex/classes.dex"
fi

echo "== zipalign"
rm -f "$OUT/aligned.apk"
if [ -x "$BT/zipalign" ] && "$BT/zipalign" -p -f 4 "$OUT/withdex.apk" "$OUT/aligned.apk" >/dev/null 2>&1 && [ -s "$OUT/aligned.apk" ]; then
  echo "   zipalign: build-tools"
else
  # бинарник zipalign не запускается на этой платформе — python-версия
  python3 "${ZIPALIGN_PY:-tools/zipalign.py}" "$OUT/withdex.apk" "$OUT/aligned.apk" 4
  echo "   zipalign: python3 ${ZIPALIGN_PY:-tools/zipalign.py}"
fi

if [ -n "$KS" ]; then
  # No password given on the command line: fall back to the Minis env-blob helper
  # (/var/minis/shared/projects/signing/env-keys.sh reads env var SYSLINE).
  # The value goes straight into a shell variable — never echoed, never logged.
  if [ -z "$KS_PASS" ] && [ -z "$KS_PASS_FILE" ]; then
    _envkeys=${ENV_KEYS_SH:-/var/minis/shared/projects/signing/env-keys.sh}
    if [ -f "$_envkeys" ]; then
      KS_PASS=$(sh "$_envkeys" get sysline store_password 2>/dev/null) || KS_PASS=""
      if [ -n "$KS_PASS" ]; then
        echo "== ks password: from env blob SYSLINE (env-keys.sh)"
      fi
    fi
  fi
  if [ -z "$KS_PASS" ] && [ -n "$KS_PASS_FILE" ]; then
    KS_PASS=$(head -1 "$KS_PASS_FILE")
    export KS_PASS
  fi
  if [ -z "$KS_PASS" ]; then
    echo "ERROR: set KS_PASS or KS_PASS_FILE" >&2
    exit 1
  fi
  echo "== apksigner (v1+v2+v3)"
  "$BT/apksigner" sign --ks "$KS" --ks-key-alias "$KS_ALIAS" \
    --ks-pass env:KS_PASS --key-pass env:KS_PASS \
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
    --out "$NAME" "$OUT/aligned.apk"
  echo "== verify"
  "$BT/apksigner" verify --verbose --print-certs "$NAME" | head -14
else
  echo "== unsigned (set KS and KS_PASS_FILE to sign)"
  cp "$OUT/aligned.apk" "$NAME"
fi

ls -la "$NAME"
