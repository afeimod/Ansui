#!/usr/bin/env python3
"""Run Clang's two NCE assembly frontend stages as QEMU-wrapped commands."""
from __future__ import annotations

from pathlib import Path
import shlex
import subprocess
import sys

PROJECT = Path(__file__).resolve().parents[1]
NDK_BIN = PROJECT / 'build/ndk-qemu/toolchains/llvm/prebuilt/linux-x86_64/bin'
CLANG_REAL = NDK_BIN / 'clang-21.real'
CLANG_WRAPPER = NDK_BIN / 'clang'
QEMU = '/usr/bin/qemu-x86_64'
QEMU_LD = '/usr/x86_64-linux-gnu'

args = sys.argv[1:]
sources = [Path(arg) for arg in args if not arg.startswith('-')
           and Path(arg).as_posix().endswith('core/arm/nce/arm_nce.s')]
if len(sources) != 1 or not sources[0].is_file():
    raise SystemExit('This helper only handles Eden arm_nce.s')
if not CLANG_REAL.is_file() or not CLANG_WRAPPER.is_file():
    raise SystemExit('QEMU NDK wrappers are not prepared')

cwd = Path.cwd()
driver = [QEMU, '-L', QEMU_LD, str(CLANG_REAL), '-###', *args]
expanded = subprocess.run(driver, cwd=cwd, text=True, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT)
if expanded.returncode:
    sys.stderr.write(expanded.stdout)
    raise SystemExit(expanded.returncode)
frontends: list[list[str]] = []
for line in expanded.stdout.splitlines():
    if '"-cc1"' not in line and '"-cc1as"' not in line:
        continue
    command = shlex.split(line.strip())
    if len(command) > 1 and command[1] in ('-cc1', '-cc1as'):
        command[0] = str(CLANG_WRAPPER)
        frontends.append(command)
if [command[1] for command in frontends] != ['-cc1', '-cc1as']:
    sys.stderr.write(expanded.stdout)
    raise SystemExit(f'Expected cc1 and cc1as commands; got {len(frontends)}')
for command in frontends:
    result = subprocess.run(command, cwd=cwd)
    if result.returncode:
        raise SystemExit(result.returncode)
