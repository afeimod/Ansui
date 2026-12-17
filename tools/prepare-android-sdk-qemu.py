#!/usr/bin/env python3
"""Create an SDK overlay whose Android NDK resolves through the local QEMU wrappers."""
from pathlib import Path
import sys

project = Path(__file__).resolve().parents[1]
source = Path(sys.argv[1]).resolve()
target = Path(sys.argv[2]).absolute()
ndk = Path(sys.argv[3]).absolute()
assert (source / 'platforms/android-36/android.jar').is_file(), 'SDK platform android-36 is required'
assert target == project / 'build/sdk-qemu', 'SDK overlay must stay in this project build directory'
assert ndk == project / 'build/ndk-qemu', 'NDK overlay must stay in this project build directory'
target.mkdir(parents=True, exist_ok=True)
for item in source.iterdir():
    if item.name == 'ndk':
        continue
    dst = target / item.name
    if dst.exists() or dst.is_symlink():
        continue
    dst.symlink_to(item.resolve(), target_is_directory=item.is_dir())
ndk_root = target / 'ndk'
ndk_root.mkdir(exist_ok=True)
ndk_link = ndk_root / '30.0.16248370'
if ndk_link.exists() or ndk_link.is_symlink():
    if ndk_link.resolve() != ndk.resolve():
        raise SystemExit(f'Refusing to replace existing NDK entry: {ndk_link}')
else:
    ndk_link.symlink_to(ndk, target_is_directory=True)
print(target)
