#!/usr/bin/env bash
set -euo pipefail
if [[ $# -lt 1 || $# -gt 2 || ! -s "$1" ]]; then
  echo "Usage: $0 /path/to/app-ansui-release.apk [--signed]" >&2
  exit 2
fi
APK="$(realpath -- "$1")"
SIGNED=false
if [[ "${2:-}" == "--signed" ]]; then SIGNED=true; elif [[ $# -eq 2 ]]; then echo 'Unknown verification option' >&2; exit 2; fi
TOOLS="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/lib/android-sdk}}/build-tools/35.0.0"
TASK_ROOT="$(cd -- "$(dirname -- "$0")/.." && pwd)"
if [[ -z "${AAPT:-}" ]]; then
  if [[ -x "${TASK_ROOT}/tools/aapt2" && ( "$(uname -m)" == "aarch64" || "$(basename -- "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}")" == "sdk-qemu" ) ]]; then
    AAPT="${TASK_ROOT}/tools/aapt2"
  elif command -v aapt >/dev/null 2>&1; then
    AAPT="$(command -v aapt)"
  else
    AAPT="${TOOLS}/aapt"
  fi
fi
APKSIGNER="${APKSIGNER:-${TOOLS}/apksigner}"
BADGING="$("${AAPT}" dump badging "${APK}")"
printf '%s\n' "${BADGING}"
grep -Fq "package: name='com.ansui.launcher'" <<<"${BADGING}"
grep -Fq "launchable-activity: name='com.ansui.launcher.AnsuiEdenActivity'" <<<"${BADGING}"
if [[ "${SIGNED}" == true ]]; then
  "${APKSIGNER}" verify --verbose "${APK}"
else
  if "${APKSIGNER}" verify "${APK}" >/dev/null 2>&1; then
    echo 'Expected an unsigned release APK, but apksigner verifies a signature.' >&2
    exit 1
  fi
fi
python3 - "${APK}" "${SIGNED}" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as apk:
    names = set(apk.namelist())
    required = {'classes.dex', 'lib/arm64-v8a/libyuzu-android.so'}
    missing = sorted(required - names)
    if missing:
        raise SystemExit('Release APK missing required payload: ' + ', '.join(missing))
print('PASS: Ansui release APK has launcher entry and ARM64 Eden JNI payload (' + ('signed' if sys.argv[2] == 'true' else 'unsigned') + ').')
PY
sha256sum "${APK}"
