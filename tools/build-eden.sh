#!/usr/bin/env bash
set -euo pipefail
TASK_ROOT="$(cd -- "$(dirname -- "$0")/.." && pwd)"
EDEN_ROOT="${1:-${EDEN_ROOT:-${TASK_ROOT}/vendor}}"
if [[ ! -f "${EDEN_ROOT}/src/android/gradlew" ]]; then
  echo "Vendored Eden source not found: ${EDEN_ROOT}" >&2
  exit 2
fi
EDEN_ROOT="$(cd -- "${EDEN_ROOT}" && pwd)"
python3 "${TASK_ROOT}/tools/sync-eden.py" "${EDEN_ROOT}"
SDK_SOURCE="${ANDROID_SDK_SOURCE:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/lib/android-sdk}}}"
if [[ "$(basename "${SDK_SOURCE}")" == "sdk-qemu" ]]; then SDK_SOURCE="/usr/lib/android-sdk"; fi
if [[ "$(uname -m)" == "aarch64" ]]; then
  NDK_SOURCE="${ANDROID_NDK_SOURCE:-${SDK_SOURCE}/ndk/30.0.16248370}"
  python3 "${TASK_ROOT}/tools/prepare-ndk-qemu.py" "${NDK_SOURCE}" "${TASK_ROOT}/build/ndk-qemu"
  python3 "${TASK_ROOT}/tools/prepare-android-sdk-qemu.py" "${SDK_SOURCE}" "${TASK_ROOT}/build/sdk-qemu" "${TASK_ROOT}/build/ndk-qemu"
  SDK="${TASK_ROOT}/build/sdk-qemu"
else
  SDK="${SDK_SOURCE}"
fi
export ANDROID_SDK_SOURCE="${SDK_SOURCE}"
export ANDROID_HOME="${SDK}"
export ANDROID_SDK_ROOT="${SDK}"
export CMAKE_BUILD_PARALLEL_LEVEL="${CMAKE_BUILD_PARALLEL_LEVEL:-6}"
KEYSTORE="${EDEN_ROOT}/src/android/app/debug.keystore"
if [[ ! -f "${KEYSTORE}" ]]; then
  keytool -genkeypair -keystore "${KEYSTORE}" -storepass android -keypass android \
    -alias androiddebugkey -dname 'CN=Ansui Eden Debug, O=Local Development, C=CN' \
    -keyalg RSA -keysize 2048 -validity 10000
fi
ARGS=()
if [[ -n "${EDEN_CPM_SOURCE_CACHE:-}" ]]; then
  ARGS+=("-PedenCpmSourceCache=${EDEN_CPM_SOURCE_CACHE}")
fi
if [[ "${EDEN_DISABLE_NCE:-false}" == "true" ]]; then
  ARGS+=("-PedenDisableNce=true")
fi
if [[ "$(uname -m)" == "aarch64" && -x "${TASK_ROOT}/tools/aapt2" ]]; then
  ARGS+=("-Pandroid.aapt2FromMavenOverride=${TASK_ROOT}/tools/aapt2")
elif [[ -x "${TASK_ROOT}/build/aapt2/aapt2" ]]; then
  ARGS+=("-Pandroid.aapt2FromMavenOverride=${TASK_ROOT}/build/aapt2/aapt2")
fi
cd "${EDEN_ROOT}/src/android"
bash ./gradlew :app:assembleAnsuiDebug "${ARGS[@]}" --no-daemon --console=plain
APK="${EDEN_ROOT}/src/android/app/build/outputs/apk/ansui/debug/app-ansui-debug.apk"
if [[ ! -s "${APK}" ]]; then
  echo "Gradle reported success, but expected APK is missing: ${APK}" >&2
  exit 1
fi
bash "${TASK_ROOT}/tools/verify-eden-apk.sh" "${APK}"
printf 'APK: %s\n' "${APK}"
