#!/usr/bin/env bash
set -euo pipefail
# No production signing material: separate synthetic probe app.
BT="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)"
JAR="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p signed-qa/probe/classes signed-qa/probe/dex
javac -source 8 -target 8 -cp "$JAR" -d signed-qa/probe/classes tools/qa/ProbeActivity.java
"$BT/d8" --lib "$JAR" --min-api 26 --output signed-qa/probe/dex signed-qa/probe/classes/qa/vitrum/probe/ProbeActivity.class
"$BT/aapt" package -f -M tools/qa/AndroidManifest.xml -I "$JAR" -F signed-qa/probe/unsigned.apk
(cd signed-qa/probe/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 signed-qa/probe/unsigned.apk signed-qa/probe/aligned.apk
keytool -genkeypair -noprompt -alias probe -keyalg RSA -keysize 2048 -validity 2 -keystore signed-qa/probe/test.jks -storepass testonly -keypass testonly -dname CN=Vitrum-QA-Probe
"$BT/apksigner" sign --ks signed-qa/probe/test.jks --ks-pass pass:testonly --out signed-qa/probe/probe.apk signed-qa/probe/aligned.apk
adb install signed-qa/probe/probe.apk
python3 tools/qa/http-fixture.py >signed-qa/fixture-http.txt 2>&1 &
HTTP_PID=$!
"$HOME/dl/xl/xray" run -test -config tools/qa/xray-fixture.json
"$HOME/dl/xl/xray" run -config tools/qa/xray-fixture.json >signed-qa/fixture-xray.txt 2>&1 &
XRAY_PID=$!
trap 'kill "$HTTP_PID" "$XRAY_PID" 2>/dev/null || true' EXIT
sleep 1
kill -0 "$HTTP_PID" "$XRAY_PID"
curl --fail --location --retry 2 --max-time 60 "$QA_SUBSCRIPTION_URL" -o signed-qa/probe/subscription.txt
cmp tools/qa/subscription.txt signed-qa/probe/subscription.txt
python3 tools/signed-apk-acceptance.py
