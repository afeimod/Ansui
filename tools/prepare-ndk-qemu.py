#!/usr/bin/env python3
"""Create a local NDK host-tool overlay; the installed SDK stays unchanged."""
from pathlib import Path
import os
import shlex
import sys

PROJECT_ROOT = Path(__file__).resolve().parents[1]
source = Path(sys.argv[1]).resolve()
target = Path(sys.argv[2]).absolute()
assert source.name == '30.0.16248370' and (source / 'source.properties').is_file()
assert target == PROJECT_ROOT / 'build/ndk-qemu'
target.mkdir(parents=True, exist_ok=True)

def link_except(src, dest, nested):
    dest.mkdir(parents=True, exist_ok=True)
    for item in src.iterdir():
        if item.name in nested:
            link_except(item, dest / item.name, nested[item.name])
        elif not (dest / item.name).exists():
            (dest / item.name).symlink_to(item)

link_except(source, target, {'toolchains': {'llvm': {'prebuilt': {'linux-x86_64': {'bin': {}}}}}})
bin_source = source / 'toolchains/llvm/prebuilt/linux-x86_64/bin'
bin_target = target / 'toolchains/llvm/prebuilt/linux-x86_64/bin'
# Keep Clang's real executable in the overlay. Clang derives its internal
# cc1as executable path from /proc/self/exe; if it sees the SDK source path,
# its child process bypasses QEMU and fails with ENOENT on ARM64.
clang_source = bin_source / 'clang-21'
clang_real = bin_target / 'clang-21.real'
if not clang_real.is_file() or clang_real.stat().st_size != clang_source.stat().st_size:
    import shutil
    shutil.copy2(clang_source, clang_real)
clang_real.chmod(0o755)
# Replace only wrappers inside this validated project-local NDK overlay.
for item in bin_source.iterdir():
    dst = bin_target / item.name
    if not item.is_file():
        continue
    with item.open('rb') as stream:
        elf = stream.read(20)
    if not (elf[:4] == b'\x7fELF' and int.from_bytes(elf[18:20], 'little') == 62):
        continue
    assert dst.parent == bin_target and str(dst.absolute()).startswith(str(target) + '/')
    if dst.is_symlink():
        dst.unlink()
    # Clang re-enters this wrapper for -cc1/-cc1as. Those internal tools
    # do not understand driver-only flags; preserve their argument list.
    extra = ''
    preamble = '#!/bin/sh\n'
    is_clang = item.name in ('clang', 'clang++', 'clang-21') or item.name.endswith('-clang') or item.name.endswith('-clang++')
    if is_clang:
        compiler = shlex.quote(str(clang_real))
        command = '/usr/bin/qemu-x86_64 -L /usr/x86_64-linux-gnu -0 "$0" ' + compiler
        preamble += 'case "${1-}" in\n  -cc1|-cc1as) exec ' + command + ' "$@" ;;\nesac\n'
        preamble += 'for arg do\n  case "$arg" in */core/arm/nce/arm_nce.s) exec python3 ' + shlex.quote(str(PROJECT_ROOT / 'tools/compile-arm-nce.py')) + ' "$@" ;; esac\ndone\n'
        extra = ' --ld-path=' + shlex.quote(str(bin_target / 'ld.lld')) + ' -fintegrated-cc1'
    else:
        command = '/usr/bin/qemu-x86_64 -L /usr/x86_64-linux-gnu -0 "$0" ' + shlex.quote(str(item.resolve()))
        # LLD's default multithreaded linking can crash under QEMU on ARM64.
        if item.name == 'ld.lld':
            extra = ' --threads=1'
    dst.write_text(preamble + 'exec ' + command + ' "$@"' + extra + '\n')
    dst.chmod(0o755)
print(target)
