#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"

# Load optional .env from repository root (NEVER commit .env!)
if [ -f "../.env" ]; then
  set -a
  source "../.env"
  set +a
fi

WS_URL="${MUSE_WS_URL:-wss://your-relay-domain.example.com/musedive/phone}"
KEY_VAL="${PHONE_KEY:-}"

ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
BUILD_TOOLS="${ANDROID_BUILD_TOOLS:-$(ls -d "$ANDROID_SDK"/build-tools/35.* 2>/dev/null | sort -V | tail -n 1)}"
ANDROID_JAR="${ANDROID_JAR:-$ANDROID_SDK/platforms/android-35/android.jar}"

if [ -z "$BUILD_TOOLS" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "Android SDK 35 not found. Set ANDROID_HOME / ANDROID_SDK_ROOT." >&2
  exit 1
fi

# Fetch OkHttp + Okio + Kotlin-stdlib once into android/libs if not present
mkdir -p libs
fetch_jar() {
  local name="$1" url="$2"
  if [ ! -f "libs/$name" ]; then
    echo "Downloading $name..."
    curl -fsSL "$url" -o "libs/$name"
  fi
}
fetch_jar "okhttp-4.12.0.jar" "https://repo1.maven.org/maven2/com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0.jar"
fetch_jar "okio-jvm-3.6.0.jar" "https://repo1.maven.org/maven2/com/squareup/okio/okio-jvm/3.6.0/okio-jvm-3.6.0.jar"
fetch_jar "kotlin-stdlib-1.9.20.jar" "https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/1.9.20/kotlin-stdlib-1.9.20.jar"

libs=(libs/okhttp-4.12.0.jar libs/okio-jvm-3.6.0.jar libs/kotlin-stdlib-1.9.20.jar)

rm -rf out
mkdir -p out/gen out/gen_cfg/local/muse/bridge out/classes out/dex ../dist

cat > out/gen_cfg/local/muse/bridge/BuiltInConfig.java <<EOF
package local.muse.bridge;
final class BuiltInConfig {
    static final String DEFAULT_WS_URL = "${WS_URL}";
    static final String DEFAULT_PHONE_KEY = "${KEY_VAL}";
}
EOF

"$BUILD_TOOLS/aapt2" compile --dir res -o out/res.zip
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java out/gen -o out/base.apk out/res.zip
javac -encoding UTF-8 --release 8 -cp "$ANDROID_JAR:$(IFS=:; echo "${libs[*]}")" \
  -d out/classes *.java out/gen_cfg/local/muse/bridge/BuiltInConfig.java $(find out/gen -name '*.java')
"$BUILD_TOOLS/d8" --lib "$ANDROID_JAR" --min-api 29 --output out/dex $(find out/classes -name '*.class') "${libs[@]}"
(cd out/dex && zip -q ../base.apk classes*.dex)
"$BUILD_TOOLS/zipalign" -f 4 out/base.apk out/aligned.apk

KEYSTORE="${ANDROID_KEYSTORE:-$HOME/.android/debug.keystore}"
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -v -keystore "$KEYSTORE" -storepass android \
    -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass "${ANDROID_KS_PASS:-pass:android}" \
  --ks-key-alias "${ANDROID_KEY_ALIAS:-androiddebugkey}" \
  --key-pass "${ANDROID_KEY_PASS:-pass:android}" \
  --out ../dist/Muse-Bridge.apk out/aligned.apk

"$BUILD_TOOLS/apksigner" verify --verbose ../dist/Muse-Bridge.apk
rm -rf out/gen_cfg
echo "Built: $(cd .. && pwd)/dist/Muse-Bridge.apk"
