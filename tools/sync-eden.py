#!/usr/bin/env python3
"""Apply the reviewed Eden patch and sync Ansui sources without deleting target files."""
from pathlib import Path
import argparse
import shutil
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('eden', nargs='?', type=Path, default=Path(__file__).resolve().parents[1] / 'vendor', help='Eden source directory (defaults to project vendor/)')
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
eden = args.eden.resolve()
assert (eden / 'src/android/app/build.gradle.kts').is_file(), 'Not an Eden Android checkout'
assert (eden / 'src/android/app/src/main/java/org/yuzu/yuzu_emu/NativeLibrary.kt').is_file()
patch = root / 'eden-integration/eden.patch'
assert patch.is_file(), 'Missing reviewed integration patch'

def git(*argv):
    return subprocess.run(['git', '-C', str(eden), *argv], capture_output=True, text=True)

if (eden / '.git').exists():
    forward = git('apply', '--check', str(patch))
    if forward.returncode == 0:
        subprocess.run(['git', '-C', str(eden), 'apply', str(patch)], check=True)
    elif git('apply', '--reverse', '--check', str(patch)).returncode == 0:
        print('Integration patch already applied')
    else:
        raise SystemExit('Patch conflicts with this checkout; preserve its edits and reconcile first.\n' + forward.stderr)
else:
    # The redistributable source archive stores patched tracked Eden files directly.
    checks = {
        eden / 'src/android/app/build.gradle.kts': 'create("ansui")',
        eden / 'src/android/app/src/main/AndroidManifest.xml': 'com.ansui.launcher.AnsuiEdenActivity',
        eden / 'src/android/app/src/main/java/org/yuzu/yuzu_emu/fragments/EmulationFragment.kt': 'private val ansuiMode',
        eden / 'src/android/app/src/main/java/org/yuzu/yuzu_emu/overlay/InputOverlay.kt': 'var ansuiController',
    }
    missing = [str(path) for path, marker in checks.items() if not path.is_file() or marker not in path.read_text()]
    if missing:
        raise SystemExit('Non-Git Eden tree is not the integrated source snapshot; missing markers: ' + ', '.join(missing))
    print('Integrated Eden source snapshot detected; patch content is already included')

copied = 0
for source, destination in [
    (root / 'app/src/main/java/com/ansui/launcher', eden / 'src/android/app/src/main/java/com/ansui/launcher'),
    (root / 'app/src/main/java/com/linbox', eden / 'src/android/app/src/main/java/com/linbox'),
    (root / 'app/src/main/java/com/winoid', eden / 'src/android/app/src/main/java/com/winoid'),
    (root / 'app/src/main/java/com/nokia', eden / 'src/android/app/src/main/java/com/nokia'),
    (root / 'eden-integration/java/com/ansui/launcher', eden / 'src/android/app/src/main/java/com/ansui/launcher'),
    (root / 'app/src/main/assets', eden / 'src/android/app/src/main/assets'),
    (root / 'app/src/main/res/raw', eden / 'src/android/app/src/main/res/raw'),
    (root / 'app/src/main/res/drawable', eden / 'src/android/app/src/main/res/drawable'),
    (root / 'app/src/main/res/drawable-nodpi', eden / 'src/android/app/src/main/res/drawable-nodpi'),
]:
    for item in source.rglob('*'):
        if item.is_file():
            target = destination / item.relative_to(source)
            target.parent.mkdir(parents=True, exist_ok=True)
            if not target.is_file() or target.read_bytes() != item.read_bytes():
                shutil.copy2(item, target)
                copied += 1
print(f'Synced {copied} changed files into {eden}')
