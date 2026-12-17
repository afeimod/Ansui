#!/usr/bin/env bash
set -euo pipefail
TASK_ROOT="$(cd -- "$(dirname -- "$0")/.." && pwd)"
TASK_SDK="${ANDROID_HOME:-/usr/lib/android-sdk}"
TASK_PLATFORM="${TASK_SDK}/platforms/android-35/android.jar"
TASK_FRAMEWORK="${ANDROID_FRAMEWORK_RES:-${TASK_PLATFORM}}"
if [[ -f /usr/share/android-framework-res/framework-res.apk ]]; then TASK_FRAMEWORK="${ANDROID_FRAMEWORK_RES:-/usr/share/android-framework-res/framework-res.apk}"; fi
TASK_TOOLS="${TASK_SDK}/build-tools/35.0.0"
TASK_BUILD="${TASK_ROOT}/build/manual-1.5"
TASK_VERSION_CODE=6
TASK_VERSION_NAME=1.5.0
TASK_AAPT="${AAPT:-$(command -v aapt)}"
TASK_ZIPALIGN="${ZIPALIGN:-$(command -v zipalign)}"
TASK_APKSIGNER="${APKSIGNER:-$(command -v apksigner)}"
mkdir -p "${TASK_BUILD}/classes" "${TASK_BUILD}/dex" "${TASK_ROOT}/dist" "${TASK_ROOT}/.signing"
# The SDK's aapt binaries can be x86-only; AAPT/ZIPALIGN allow native ARM tools.
python3 - "${TASK_ROOT}/app/src/main/AndroidManifest.xml" "${TASK_BUILD}/AndroidManifest.xml" <<'PY'
import sys
source = open(sys.argv[1], encoding='utf-8').read()
assert '<manifest ' in source
source = source.replace('<manifest ', '<manifest package="com.ansui.launcher" ', 1)
open(sys.argv[2], 'w', encoding='utf-8').write(source)
PY
"${TASK_AAPT}" package -f -M "${TASK_BUILD}/AndroidManifest.xml" -S "${TASK_ROOT}/app/src/main/res" -A "${TASK_ROOT}/app/src/main/assets" -I "${TASK_FRAMEWORK}" --min-sdk-version 26 --target-sdk-version 33 --version-code "${TASK_VERSION_CODE}" --version-name "${TASK_VERSION_NAME}" -F "${TASK_BUILD}/resources.apk"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "${TASK_PLATFORM}:${TASK_TOOLS}/core-lambda-stubs.jar" -d "${TASK_BUILD}/classes" "${TASK_ROOT}"/app/src/main/java/com/ansui/launcher/*.java
jar cf "${TASK_BUILD}/classes.jar" -C "${TASK_BUILD}/classes" .
"${TASK_TOOLS}/d8" --min-api 26 --lib "${TASK_PLATFORM}" --output "${TASK_BUILD}/dex" "${TASK_BUILD}/classes.jar"
cp "${TASK_BUILD}/resources.apk" "${TASK_BUILD}/unsigned.apk"
(cd "${TASK_BUILD}/dex" && zip -q "${TASK_BUILD}/unsigned.apk" classes*.dex)
"${TASK_ZIPALIGN}" -f -p 4 "${TASK_BUILD}/unsigned.apk" "${TASK_BUILD}/aligned.apk"
if [[ ! -f "${TASK_ROOT}/.signing/test.jks" ]]; then
 keytool -genkeypair -keystore "${TASK_ROOT}/.signing/test.jks" -storepass android -keypass android -alias ansui-test -dname 'CN=Ansui Test, O=Local Development, C=CN' -keyalg RSA -keysize 2048 -validity 10000
fi
"${TASK_APKSIGNER}" sign --ks "${TASK_ROOT}/.signing/test.jks" --ks-key-alias ansui-test --ks-pass pass:android --key-pass pass:android --out "${TASK_ROOT}/dist/Ansui-${TASK_VERSION_NAME}-test.apk" "${TASK_BUILD}/aligned.apk"
"${TASK_APKSIGNER}" verify --verbose "${TASK_ROOT}/dist/Ansui-${TASK_VERSION_NAME}-test.apk"
"${TASK_AAPT}" dump badging "${TASK_ROOT}/dist/Ansui-${TASK_VERSION_NAME}-test.apk"
sha256sum "${TASK_ROOT}/dist/Ansui-${TASK_VERSION_NAME}-test.apk"
