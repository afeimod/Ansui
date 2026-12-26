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
    if item.name != 'cmake':
        if dst.exists() or dst.is_symlink():
            continue
        dst.symlink_to(item.resolve(), target_is_directory=item.is_dir())
        continue
    if dst.is_symlink():
        dst.unlink()
    dst.mkdir(exist_ok=True)
    for version in item.iterdir():
        version_dst = dst / version.name
        if version_dst.is_symlink():
            version_dst.unlink()
        version_dst.mkdir(exist_ok=True)
        for child in version.iterdir():
            child_dst = version_dst / child.name
            if child.name != 'bin' or not child.is_dir():
                if not child_dst.exists() and not child_dst.is_symlink():
                    child_dst.symlink_to(child.resolve(), target_is_directory=child.is_dir())
                continue
            if child_dst.is_symlink():
                child_dst.unlink()
            child_dst.mkdir(exist_ok=True)
            for binary in child.iterdir():
                binary_dst = child_dst / binary.name
                if binary_dst.is_symlink() or binary_dst.is_file():
                    binary_dst.unlink()
                if binary.name in ('cmake', 'ninja', 'ninja-build') and binary.is_file():
                    native_cmake = project / 'build/native-cmake/cmake/data/bin/cmake'
                    command = str(native_cmake) if binary.name == 'cmake' and native_cmake.is_file() else ('/usr/bin/cmake' if binary.name == 'cmake' else '/usr/bin/ninja')
                    binary_dst.write_text('#!/bin/sh\nexec ' + command + ' "$@"\n')
                    binary_dst.chmod(0o755)
                else:
                    binary_dst.symlink_to(binary.resolve(), target_is_directory=binary.is_dir())
ndk_root = target / 'ndk'
ndk_root.mkdir(exist_ok=True)
ndk_link = ndk_root / '30.0.16248370'
if ndk_link.exists() or ndk_link.is_symlink():
    if ndk_link.resolve() != ndk.resolve():
        raise SystemExit(f'Refusing to replace existing NDK entry: {ndk_link}')
else:
    ndk_link.symlink_to(ndk, target_is_directory=True)
print(target)
