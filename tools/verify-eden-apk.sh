#!/usr/bin/env bash
set -euo pipefail
if [[ $# -ne 1 ]]; then
  echo "Usage: $0 /path/to/app-ansui-debug.apk" >&2
  exit 2
fi
APK="$(realpath -- "$1")"
if [[ ! -s "${APK}" ]]; then
  echo "APK missing or empty: ${APK}" >&2
  exit 1
fi
TASK_ROOT="$(cd -- "$(dirname -- "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/lib/android-sdk}}"
TOOLS="${SDK}/build-tools/35.0.0"
export ANDROID_SDK_SOURCE="${ANDROID_SDK_SOURCE:-${SDK}}"
if [[ -z "${AAPT:-}" ]]; then
  if command -v aapt >/dev/null 2>&1; then
    AAPT="$(command -v aapt)"
  elif [[ "$(uname -m)" == "aarch64" ]]; then
    AAPT="${TASK_ROOT}/tools/aapt2"
  else
    AAPT="${TOOLS}/aapt"
  fi
fi
APKSIGNER="${APKSIGNER:-$(command -v apksigner || printf '%s' "${TOOLS}/apksigner")}"
BADGING="$("${AAPT}" dump badging "${APK}")"
printf '%s\n' "${BADGING}"
grep -Fq "package: name='com.ansui.launcher.debug'" <<<"${BADGING}"
grep -Fq "launchable-activity: name='com.ansui.launcher.AnsuiEdenActivity'" <<<"${BADGING}"
"${APKSIGNER}" verify --verbose "${APK}"
python3 - "${APK}" <<'PY'
import sys, zipfile
apk=sys.argv[1]
with zipfile.ZipFile(apk) as z:
    names=set(z.namelist())
    required={
      'lib/arm64-v8a/libyuzu-android.so',
      'classes.dex',
    }
    missing=sorted(required-names)
    if missing:
        raise SystemExit('APK missing required native/core payload: '+', '.join(missing))
    if any(p.startswith('lib/') and '/libyuzu-android.so' in p and not p.startswith('lib/arm64-v8a/') for p in names):
        raise SystemExit('Unexpected non-arm64 Eden native core in APK')
print('PASS: Ansui launcher activity, signed APK, and ARM64 Eden JNI library are present.')
PY
sha256sum "${APK}"
