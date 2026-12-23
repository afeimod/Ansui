#!/usr/bin/env python3
"""Create a source-only Ansui + Eden snapshot archive from explicit source roots."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import io
import os
import re
from pathlib import Path, PurePosixPath
import subprocess
import tarfile

ANSUI = Path(__file__).resolve().parents[1]
EDEN = ANSUI / 'vendor'

# Never include credentials, keys, firmware, ROMs, or compiled/runtime artifacts.
SECRET_SUFFIXES = {
    '.jks', '.keystore', '.p12', '.pfx', '.nca', '.xci', '.xcz', '.nsp', '.nsz', '.nro',
    '.apk', '.aab', '.idsig', '.dex', '.class', '.o', '.obj', '.a', '.so', '.dll', '.dylib',
}
SECRET_NAMES = {
    'local.properties', 'prod.keys', 'title.keys', 'key_retail.bin', 'firmware.zip', 'firmware.nca',
}
EXCLUDED_COMPONENTS = {'.git', '.cache', '.cxx', '.gradle', '__pycache__', '.signing'}
# These are output roots relative to each project, not arbitrary path components.
# Eden's tracked dist/ contains build inputs (post shaders, presets, themes, licenses).
EXCLUDED_ROOTS = {
    'eden': ('build/', 'src/android/build/', 'src/android/app/build/', 'externals/generated/'),
    'ansui': ('build/', 'app/build/', 'dist/', 'reference/'),
}


def git(root: Path, *args: str) -> str:
    return subprocess.check_output(['git', '-C', str(root), *args], text=True).strip()


def forbidden(path: PurePosixPath) -> bool:
    lower_parts = [part.lower() for part in path.parts]
    if any(part in EXCLUDED_COMPONENTS for part in lower_parts):
        return True
    if not path.parts:
        return True
    name = path.name.lower()
    if name in SECRET_NAMES:
        return True
    parts = path.parts
    if len(parts) == 7 and parts[:5] == ('ansui','console-core','src','main','jniLibs') and parts[5] in {'arm64-v8a','armeabi-v7a'}:
        if name in {'libc++_shared.so','libnescore.so','libsnescore.so','libgbacore.so','libgenesicore.so','libpcecore.so','libgenesis_plus_gx_libretro_android.so','libgeargrafx_libretro_android.so'}:
            return False
    if name.endswith(tuple(SECRET_SUFFIXES)):
        return True
    if any(part in {'firmware', 'game_data', 'gamedata', 'user_keys', 'private_keys'} for part in lower_parts):
        return True
    # The imported console-core staging binaries are the runtime inputs to the
    # Gradle library module, not disposable build outputs. Permit only its seven
    # named emulator shared libraries for the supported two Android ABIs.
    parts = path.parts
    if len(parts) == 6 and parts[:4] == ('ansui', 'console-core', 'src', 'main') and parts[4] == 'jniLibs' and parts[5] in {'arm64-v8a', 'armeabi-v7a'}:
        if name in {'libnescore.so','libsnescore.so','libgbacore.so','libgenesicore.so','libpcecore.so','libgenesis_plus_gx_libretro_android.so','libgeargrafx_libretro_android.so'}:
            return False
    # Use project-specific roots so tracked Eden dist/ source resources remain included.
    parts = path.parts
    if parts[:2] == ('ansui', 'vendor'):
        rel = PurePosixPath(*parts[2:]).as_posix()
        return rel.startswith(EXCLUDED_ROOTS['eden'])
    if parts[0] == 'ansui':
        rel = PurePosixPath(*parts[1:]).as_posix()
        return rel.startswith(EXCLUDED_ROOTS['ansui'])
    return False


def add_file(entries: dict[str, Path], source: Path, arcname: str) -> None:
    rel = PurePosixPath(arcname)
    if forbidden(rel):
        return
    if not source.exists() and not source.is_symlink():
        return
    if source.is_dir():
        return
    entries[rel.as_posix()] = source


def source_files(source_root: Path, archive_root: str):
    """Prune excluded source directories before visiting their contents."""
    if not source_root.exists():
        return
    for current, directories, filenames in os.walk(source_root, topdown=True, followlinks=False):
        directory = Path(current)
        directories[:] = [
            name for name in directories
            if not (directory / name).is_symlink()
            and not forbidden(PurePosixPath(
                archive_root, (directory / name).relative_to(source_root).as_posix(), '_'))
        ]
        for name in filenames:
            source = directory / name
            rel = source.relative_to(source_root).as_posix()
            if not forbidden(PurePosixPath(archive_root, rel)):
                yield source


def add_tree(entries: dict[str, Path], source_root: Path, archive_root: str) -> None:
    for source in source_files(source_root, archive_root):
        rel = source.relative_to(source_root).as_posix()
        add_file(entries, source, f'{archive_root}/{rel}')


def eden_source_paths() -> list[Path]:
    if (EDEN / '.git').exists():
        raw = subprocess.check_output(['git', '-C', str(EDEN), 'ls-files', '-z', '--cached'])
        return [Path(p.decode()) for p in raw.split(b'\0') if p]
    return [path.relative_to(EDEN) for path in source_files(EDEN, 'ansui/vendor')]


def eden_tracked_entries(entries: dict[str, Path]) -> int:
    paths = eden_source_paths()
    for rel in paths:
        add_file(entries, EDEN / rel, f'ansui/vendor/{rel.as_posix()}')
    # These source paths live in an Eden directory named `out/`, which is broadly
    # ignored by upstream .gitignore rules. Keep the concrete CMake sources explicit
    # so source packages remain complete even before their ignore exceptions are committed.
    for rel in (
        'src/audio_core/out/audio_out.cpp',
        'src/audio_core/out/audio_out.h',
        'src/audio_core/out/audio_out_system.cpp',
        'src/audio_core/out/audio_out_system.h',
    ):
        add_file(entries, EDEN / rel, f'ansui/vendor/{rel}')
    # Eden's post-processing sources are build inputs, not disposable `dist/` output.
    # Include them explicitly even when packaging from a parent Git checkout before the
    # root .gitignore exceptions have been staged.
    for directory in ('dist/post_shaders', 'dist/post_presets'):
        add_tree(entries, EDEN / directory, f'ansui/vendor/{directory}')
    # Preserve non-Git SCM metadata consumed by Eden's CMake version helper.
    for name in ('GIT-COMMIT', 'GIT-REFSPEC', 'GIT-TAG', 'GIT-RELEASE'):
        source = EDEN / name
        if source.is_file():
            add_file(entries, source, f'ansui/vendor/{name}')
    return len(paths)


def ansui_entries(entries: dict[str, Path]) -> None:
    explicit_files = [
        'README.md', 'RUFFLE_PROVENANCE.md', 'THIRD_PARTY_NOTICES.md', '.gitignore', 'build.gradle', 'gradle.properties', 'settings.gradle',
        'gradlew', 'gradlew.bat',
    ]
    for rel in explicit_files:
        add_file(entries, ANSUI / rel, f'ansui/{rel}')
    add_tree(entries, ANSUI / 'gradle', 'ansui/gradle')
    add_tree(entries, ANSUI / '.github/workflows', 'ansui/.github/workflows')
    for rel in ('app', 'console-core', 'eden-integration', 'tests', 'tools'):
        add_tree(entries, ANSUI / rel, f'ansui/{rel}')
    # The Ansui sources are copied into Eden's untracked Android source tree by sync-eden.py.
    for rel in (
        'src/android/app/src/main/java/com/ansui/launcher',
        'src/android/app/src/main/assets',
        'src/android/app/src/main/res/raw',
        'src/android/app/src/main/res/drawable/ic_launcher.xml',
    ):
        source = EDEN / rel
        if source.is_dir():
            add_tree(entries, source, f'ansui/vendor/{rel}')
        else:
            add_file(entries, source, f'ansui/vendor/{rel}')


def snapshot_metadata(tracked_count: int) -> bytes:
    if (EDEN / '.git').exists():
        eden_head = git(EDEN, 'rev-parse', 'HEAD')
        submodules_file = EDEN / '.gitmodules'
        submodules = git(EDEN, 'submodule', 'status') if submodules_file.exists() else '(none declared)'
    else:
        eden_head = (EDEN / 'GIT-COMMIT').read_text().strip()
        submodules = '(source vendored; no submodule checkout)'
    ansui_head = git(ANSUI, 'rev-parse', 'HEAD') if (ANSUI / '.git').exists() else 'not-a-git-checkout'
    base_file = ANSUI / 'eden-integration/eden-base-revision.txt'
    integration_base = base_file.read_text().strip() if base_file.exists() else 'missing'
    patch = ANSUI / 'eden-integration/eden.patch'
    patch_hash = hashlib.sha256(patch.read_bytes()).hexdigest() if patch.exists() else 'missing'
    text = (
        'Ansui + Eden source snapshot\n'
        f'Eden git HEAD: {eden_head}\n'
        f'Eden integration base recorded by Ansui: {integration_base}\n'
        f'Eden source path count at packaging: {tracked_count}\n'
        f'Ansui git HEAD: {ansui_head}\n'
        f'Integration patch SHA256: {patch_hash}\n'
        'Eden submodule status:\n'
        f'{submodules}\n'
        '\n'
        'This package contains source and build configuration only. No APK, signing key, '
        'user keys, firmware, or game data is included. Build dependencies are resolved '
        'from the locked URLs/hashes in Eden cpmfile.json; offline build caches are omitted.\n'
        'Extracted layout: ansui/vendor contains the integrated Eden sources.\n'
        'From ansui/, build with bash tools/build-eden.sh; no Eden repository is fetched.\n'
        'Gradle/Maven artifacts, Android tools and CPM third-party archives still require network or caches.\n'
    )
    return text.encode('utf-8')



def validate_output(requested: Path, ansui: Path) -> Path:
    dist = ansui.resolve() / 'dist'
    if dist.is_symlink():
        raise SystemExit(f'Refusing symlinked output directory: {dist}')
    if requested.is_symlink():
        raise SystemExit(f'Refusing existing output symlink: {requested}')
    output = requested.resolve()
    if output.parent != dist or not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9._-]*\.tar\.gz', output.name):
        raise SystemExit(f'Refusing output outside project dist or unsafe archive name: {output}')
    if output.exists():
        raise SystemExit(f'Refusing to overwrite existing archive: {output}')
    return output


def main() -> None:
    global EDEN, ANSUI
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--eden', type=Path, default=EDEN)
    parser.add_argument('--ansui', type=Path, default=ANSUI)
    parser.add_argument('--output', type=Path, help='New .tar.gz filename directly inside the project dist directory')
    parser.add_argument('--allow-git-eden', action='store_true', help='Allow packaging the configured Eden source tree from a parent checkout')
    args = parser.parse_args()
    EDEN, ANSUI = args.eden.resolve(), args.ansui.resolve()
    output = validate_output(args.output or ANSUI / 'dist/Ansui-Eden-source.tar.gz', ANSUI)
    if (EDEN / '.git').exists() and not args.allow_git_eden:
        raise SystemExit('Refusing to create or distribute the embedded source package from a Git checkout; use the vendor snapshot or pass --allow-git-eden to package its current tracked files.')
    if not (EDEN / 'cpmfile.json').is_file() or not (EDEN / 'LICENSE.txt').is_file():
        raise SystemExit('Eden source/license checkout not found')
    for rel in ('GIT-COMMIT', 'GIT-REFSPEC', 'GIT-TAG'):
        if not (EDEN / rel).is_file():
            raise SystemExit(f'Vendored Eden source metadata missing: {rel}')
    if not (ANSUI / 'eden-integration/README.md').is_file() or not (ANSUI / 'tools/sync-eden.py').is_file():
        raise SystemExit('Read and preserve integration instructions before packaging')

    entries: dict[str, Path] = {}
    tracked_count = eden_tracked_entries(entries)
    ansui_entries(entries)
    metadata_name = 'ansui/SOURCE-SNAPSHOT.txt'
    if metadata_name in entries:
        raise SystemExit('Unexpected SOURCE-SNAPSHOT.txt collision')
    metadata = snapshot_metadata(tracked_count)

    output.parent.mkdir(parents=True, exist_ok=True)
    # Reproducible metadata: sorted paths, normalized uid/gid/mode/mtime, gzip mtime 0.
    with output.open('xb') as raw:
        with gzip.GzipFile(filename='', mode='wb', fileobj=raw, compresslevel=6, mtime=0) as gz:
            with tarfile.open(fileobj=gz, mode='w|', format=tarfile.PAX_FORMAT) as tar:
                for name in sorted(entries):
                    source = entries[name]
                    info = tar.gettarinfo(str(source), arcname=name)
                    info.uid = info.gid = 0
                    info.uname = info.gname = ''
                    info.mtime = 0
                    info.mode &= 0o755
                    with source.open('rb') if source.is_file() and not source.is_symlink() else io.BytesIO(b'') as stream:
                        tar.addfile(info, stream if info.isfile() else None)
                info = tarfile.TarInfo(metadata_name)
                info.size = len(metadata)
                info.uid = info.gid = 0
                info.uname = info.gname = ''
                info.mtime = 0
                info.mode = 0o644
                tar.addfile(info, io.BytesIO(metadata))

    # Re-open and verify essential contents and exclusions before reporting success.
    with tarfile.open(output, 'r:gz') as tar:
        names = set(tar.getnames())
        required = {
            'ansui/vendor/LICENSE.txt', 'ansui/vendor/cpmfile.json',
            'ansui/vendor/GIT-COMMIT', 'ansui/vendor/GIT-REFSPEC', 'ansui/vendor/GIT-TAG',
            'ansui/vendor/src/android/gradlew', 'ansui/vendor/src/core/CMakeLists.txt',
            'ansui/vendor/src/android/app/src/main/java/org/yuzu/yuzu_emu/features/input/NativeInput.kt',
            'ansui/vendor/src/android/app/src/main/java/com/ansui/launcher/AnsuiEdenActivity.kt',
            'ansui/vendor/src/android/app/src/main/java/com/ansui/launcher/EdenControllerView.kt',
            'ansui/vendor/src/audio_core/out/audio_out.cpp',
            'ansui/vendor/src/audio_core/out/audio_out.h',
            'ansui/vendor/src/audio_core/out/audio_out_system.cpp',
            'ansui/THIRD_PARTY_NOTICES.md',
            'ansui/vendor/src/audio_core/out/audio_out_system.h',
            'ansui/console-core/src/main/assets/legal/NOTICE-FCEUX.txt',
            'ansui/console-core/src/main/assets/legal/LICENSE-snes9x-upstream',
            'ansui/app/src/main/java/com/ansui/launcher/ConsoleSession.java',
            'ansui/app/src/main/java/com/ansui/launcher/ConsoleCore.java',
            'ansui/console-core/src/main/jniLibs/arm64-v8a/libnescore.so',
            'ansui/console-core/src/main/jniLibs/arm64-v8a/libsnescore.so',
            'ansui/console-core/src/main/jniLibs/arm64-v8a/libgbacore.so',
            'ansui/console-core/src/main/jniLibs/arm64-v8a/libgenesicore.so',
            'ansui/console-core/src/main/jniLibs/arm64-v8a/libpcecore.so',
            'ansui/console-core/src/main/jniLibs/arm64-v8a/libgenesis_plus_gx_libretro_android.so',
            'ansui/console-core/src/main/jniLibs/arm64-v8a/libgeargrafx_libretro_android.so',
            'ansui/console-core/src/main/jniLibs/arm64-v8a/libc++_shared.so',
            'ansui/eden-integration/eden.patch', 'ansui/eden-integration/README.md',
            'ansui/tools/sync-eden.py', 'ansui/tools/build-eden.sh', 'ansui/SOURCE-SNAPSHOT.txt',
        }
        missing = sorted(required - names)
        if missing:
            raise SystemExit('Archive verification missing required source: ' + ', '.join(missing))
        bad = [n for n in names if forbidden(PurePosixPath(n))]
        if bad:
            raise SystemExit('Archive contains excluded artifact/secret paths: ' + ', '.join(sorted(bad)[:30]))
        tracked = eden_source_paths()
        expected_eden = {
            f'ansui/vendor/{rel.as_posix()}' for rel in tracked
            if (EDEN / rel).exists() or (EDEN / rel).is_symlink()
            if not forbidden(PurePosixPath(f'ansui/vendor/{rel.as_posix()}'))
        }
        missing_tracked = sorted(expected_eden - names)
        if missing_tracked:
            raise SystemExit('Archive omitted tracked Eden source: ' + ', '.join(missing_tracked[:30]))
        if not any(n.startswith('ansui/vendor/dist/post_shaders/') for n in names):
            raise SystemExit('Archive omitted Eden tracked post shader inputs')
        if not any(n.startswith('ansui/vendor/dist/post_presets/') for n in names):
            raise SystemExit('Archive omitted Eden tracked post presets')
        if any(n.endswith(('.jks', '.keystore', '.apk', '.aab', '.nca', '.xci', '.nsp', '.nsz', '.xcz', '.nro')) for n in names):
            raise SystemExit('Archive contains a secret, firmware, game, or APK file')
        count = len(names)
        eden_tracked_included = len(expected_eden)
        eden_tracked_excluded = len(tracked) - eden_tracked_included

    digest = hashlib.sha256(output.read_bytes()).hexdigest()
    print(f'Archive: {output}')
    print(f'Entries: {count}')
    print(f'Eden tracked included: {eden_tracked_included}; deliberately excluded: {eden_tracked_excluded}; missing: 0')
    print(f'Size: {output.stat().st_size} bytes')
    print(f'SHA256: {digest}')


if __name__ == '__main__':
    main()
