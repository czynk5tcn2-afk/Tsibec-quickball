#!/usr/bin/env bash
# Zero-Gradle pure Java Android build pipeline: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# ./build.sh --check runs compile, zero-permission gate, and unit tests without signing.
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
BT="$SDK/build-tools/37.0.0"
JAR="$SDK/platforms/android-34/android.jar"
[ -x "$BT/aapt2" ] && [ -f "$JAR" ] || { echo "Missing build-tools 37.0.0 or android-34 platform in $SDK" >&2; exit 1; }

VERSION="$(tr -d '[:space:]' < VERSION)"
IFS=. read -r MA MI PA <<< "$VERSION"
CODE=$((MA * 10000 + MI * 100 + PA))
PKG=com.tsibec.quickball

OUT=build
rm -rf "$OUT"
mkdir -p "$OUT/gen/com/tsibec/quickball" "$OUT/classes" "$OUT/dex"

cat > "$OUT/gen/com/tsibec/quickball/BuildConfigLite.java" <<EOF
package $PKG;
final class BuildConfigLite { static final String VERSION = "$VERSION"; }
EOF

"$BT/aapt2" compile --dir app/res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$JAR" \
  --manifest app/AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 30 --target-sdk-version 34 \
  --version-code "$CODE" --version-name "$VERSION" \
  "$OUT/res.zip"

if grep -q 'uses-permission' app/AndroidManifest.xml; then
  echo "Zero-permission gate failed: app/AndroidManifest.xml must not declare uses-permission" >&2
  exit 1
fi

javac -encoding UTF-8 --release 8 -Xlint:-options -nowarn \
  -classpath "$JAR" \
  -d "$OUT/classes" $(find app/src "$OUT/gen" -name '*.java') tools/UnitTest.java

java -cp "$OUT/classes:$JAR" com.tsibec.quickball.UnitTest

"$BT/d8" --release --min-api 30 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class' ! -name 'UnitTest.class')

if [ "${1:-}" = "--check" ]; then echo "Build, zero-permission gate, and unit tests passed"; exit 0; fi

KS="${KEYSTORE_PATH:-keystore/quickball.p12}"
KS_PASS_FILE="${KEYSTORE_PASS_FILE:-keystore/password.txt}"
KS_ALIAS="${KEY_ALIAS:-quickball}"

if [ -z "${KS_PASS:-}" ] && [ -f "$KS_PASS_FILE" ]; then
  export KS_PASS="$(cat "$KS_PASS_FILE")"
fi

[ -f "$KS" ] && [ -n "${KS_PASS:-}" ] || { echo "Missing signing keystore ($KS) or password (KEYSTORE_PASS_FILE / KS_PASS)" >&2; exit 1; }

cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q -j ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
"$BT/apksigner" sign --ks "$KS" --ks-type PKCS12 --ks-pass env:KS_PASS --ks-key-alias "$KS_ALIAS" \
  --out "$OUT/quickball-$VERSION.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify "$OUT/quickball-$VERSION.apk"
echo "Built $OUT/quickball-$VERSION.apk ($(du -h "$OUT/quickball-$VERSION.apk" | cut -f1))"
