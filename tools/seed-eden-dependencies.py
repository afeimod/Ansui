#!/usr/bin/env python3
"""Seed only hash-verified Eden downloads; run only while CMake is stopped."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

PROJECT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--eden', type=Path, default=PROJECT / 'vendor')
parser.add_argument('--downloads', type=Path, default=PROJECT / 'build/dependency-downloads')
args = parser.parse_args()
EDEN = args.eden.resolve()
OUT = args.downloads.resolve()
CPM = json.loads((EDEN/'cpmfile.json').read_text())
CACHE = EDEN/'.cache/cpm'


def seed(key, obj, archive, digest, version, patches):
    actual = hashlib.sha512(archive.read_bytes()).hexdigest()
    if actual != digest:
        raise RuntimeError(f'{key}: SHA512 mismatch; refusing to seed')
    patchkey = hashlib.sha512(b''.join(p.read_bytes() for p in patches)).hexdigest() if patches else 'none'
    target = CACHE/obj.get('package', key).lower()/version
    if not target.resolve().is_relative_to(CACHE.resolve()):
        raise RuntimeError('invalid cache target')
    if target.exists():
        marker=target/'.cpm_patch_key'
        if marker.exists() and marker.read_text()==patchkey:
            print('EXISTING',key,target,flush=True)
            return
        raise RuntimeError(f'{key}: existing cache has missing/mismatched patch key; do not overwrite {target}')
    staging=OUT/('seed-stage-'+key)
    if staging.exists():
        raise RuntimeError(f'{key}: staging directory already exists {staging}')
    staging.mkdir()
    subprocess.run(['cmake','-E','tar','xf',str(archive)],cwd=staging,check=True)
    children=list(staging.iterdir())
    unpack=children[0] if len(children)==1 and children[0].is_dir() else staging
    for patch in patches:
        subprocess.run(['patch','-p1','-i',str(patch)],cwd=unpack,check=True)
    (unpack/'.cpm_patch_key').write_text(patchkey)
    target.parent.mkdir(parents=True,exist_ok=True)
    if not unpack.resolve().is_relative_to(staging.resolve()) or not target.resolve().is_relative_to(CACHE.resolve()):
        raise RuntimeError('refusing move outside verified staging/cache directories')
    unpack.rename(target)
    if unpack!=staging:
        staging.rmdir()
    print('SEEDED',key,target,'patchkey',patchkey,flush=True)

for report in sorted(OUT.glob('*-result.json')):
    rec=json.loads(report.read_text())
    if not rec.get('status','').startswith('verified'):continue
    key=rec['key'];obj=CPM[key]
    patches=[EDEN/'.patch'/key/p for p in obj.get('patches',[])]
    seed(key,obj,Path(rec['archive']),obj['hash'],obj['version'].replace('%NUMERIC_VERSION%', obj.get('numeric_version', '')),patches)
for key in ['openssl-ci','sdl3-ci','ffmpeg-ci','sirit-ci']:
    obj=CPM[key];archive=OUT/(key+'-android-aarch64.tar.zst')
    if archive.exists():seed(key,obj,archive,obj['hashes']['android-aarch64'],obj['version']+'-android-aarch64',[])
