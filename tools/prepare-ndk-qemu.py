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
native_root = os.environ.get('ANSUI_NATIVE_LLVM_ROOT')
native_bin = Path(native_root).resolve() / 'bin' if native_root else None
if native_bin and not all((native_bin / tool).is_file() for tool in ('clang', 'clang++', 'clang-scan-deps', 'ld.lld')):
    raise SystemExit('ANSUI_NATIVE_LLVM_ROOT must contain Clang, clang-scan-deps, and LLD')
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
    preamble = '#!/bin/sh\n'
    is_clang = item.name in ('clang', 'clang++', 'clang-21') or item.name.endswith('-clang') or item.name.endswith('-clang++')
    if native_bin and is_clang:
        compiler = native_bin / ('clang++' if item.name.endswith('++') else 'clang')
        resource = target / 'toolchains/llvm/prebuilt/linux-x86_64/lib/clang/21'
        preamble += 'exec ' + shlex.quote(str(compiler)) + ' -resource-dir=' + shlex.quote(str(resource)) + ' --rtlib=compiler-rt --unwindlib=libunwind --ld-path=' + shlex.quote(str(native_bin / 'ld.lld')) + ' "$@"\n'
    elif native_bin and item.name == 'clang-scan-deps':
        preamble += 'exec ' + shlex.quote(str(native_bin / item.name)) + ' -resource-dir-recipe=invoke-compiler "$@"\n'
    elif native_bin and item.name in ('ld.lld', 'lld'):
        preamble += 'exec ' + shlex.quote(str(native_bin / item.name)) + ' "$@"\n'
    elif is_clang:
        real = bin_target / 'clang-21.real'
        if not real.is_file() or real.stat().st_size != clang_source.stat().st_size:
            import shutil
            shutil.copy2(clang_source, real)
            real.chmod(0o755)
        preamble += 'for arg do\n  case "$arg" in */core/arm/nce/arm_nce.s) exec python3 ' + shlex.quote(str(PROJECT_ROOT / 'tools/compile-arm-nce.py')) + ' "$@" ;; esac\ndone\n'
        preamble += 'case "${1-}" in -cc1|-cc1as) exec /usr/bin/qemu-x86_64 -L /usr/x86_64-linux-gnu -0 "$0" ' + shlex.quote(str(real)) + ' "$@" ;; esac\n'
        preamble += 'ASM=no\nLINK=yes\nfor arg do case \"$arg\" in -c|-E|-S) LINK=no ;; *.s|*.S|*.asm) ASM=yes ;; esac; done\n'
        preamble += 'if [ \"$ASM\" = yes ]; then exec /usr/bin/qemu-x86_64 -L /usr/x86_64-linux-gnu -0 \"$0\" ' + shlex.quote(str(real)) + ' \"$@\"; fi\n'
        preamble += 'EXTRA=; if [ \"$LINK\" = yes ]; then EXTRA=\'--ld-path=' + str(bin_target / 'ld.lld') + '\'; fi\n'
        preamble += 'exec /usr/bin/qemu-x86_64 -L /usr/x86_64-linux-gnu -0 \"$0\" ' + shlex.quote(str(real)) + ' \"$@\" -fintegrated-cc1 $EXTRA\n'
    else:
        command = '/usr/bin/qemu-x86_64 -L /usr/x86_64-linux-gnu -0 "$0" ' + shlex.quote(str(item.resolve()))
        extra = ' --threads=1' if item.name == 'ld.lld' else ''
        preamble += 'exec ' + command + ' "$@"' + extra + '\n'
    dst.write_text(preamble)
    dst.chmod(0o755)
print(target)
