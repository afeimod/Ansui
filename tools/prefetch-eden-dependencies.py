#!/usr/bin/env python3
"""Fetch Android Eden dependencies without touching the live CPM cache."""
import concurrent.futures
import argparse
import hashlib
import json
import re
from pathlib import Path
import subprocess
import urllib.request

PROJECT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--eden', type=Path, default=PROJECT / 'vendor')
parser.add_argument('--downloads', type=Path, default=PROJECT / 'build/dependency-downloads')
args = parser.parse_args()
EDEN = args.eden.resolve()
OUT = args.downloads.resolve()
CPM = json.loads((EDEN / 'cpmfile.json').read_text())
KEYS = 'boost lz4 zstd zlib opus enet zbic oaknut vulkan-headers vulkan-utility-libraries simpleini cubeb spirv-headers sirit reshade vulkan-memory-allocator tzdb libadrenotools linkernsbypass gamemode jacinth hydrocarbon boost_headers'.split()

def fetch(key):
    obj = CPM[key]
    version = obj['version'].replace('%NUMERIC_VERSION%', obj.get('numeric_version',''))
    artifact = obj.get('artifact','').replace('%VERSION%', version).replace('%NUMERIC_VERSION%', obj.get('numeric_version',''))
    host = obj.get('git_host', 'github.com')
    # GitHub /archive/<short-SHA> redirects to the full commit before codeload.
    # The tar root embeds that full SHA, so requesting codeload's short ref directly
    # yields a different (correctly rejected) digest from Eden's locked archive.
    source_ref = version
    if not artifact and host == 'github.com' and re.fullmatch(r'[0-9a-fA-F]{7,39}', version):
        req = urllib.request.Request(
            f'https://api.github.com/repos/{obj["repo"]}/commits/{version}',
            headers={'User-Agent': 'eden-dependency-prefetch'})
        with urllib.request.urlopen(req, timeout=25) as response:
            source_ref = json.load(response)['sha']
        if not re.fullmatch(r'[0-9a-fA-F]{40}', source_ref):
            raise RuntimeError('GitHub did not resolve a full commit SHA')
    url = (f'https://{host}/{obj["repo"]}/releases/download/{version}/{artifact}' if artifact else f'https://codeload.github.com/{obj["repo"]}/tar.gz/{source_ref}')
    expected = obj['hash']
    dest = OUT / (key + '-' + version + ('.tar.zst' if artifact.endswith('.zst') else '.tar.gz'))
    part = Path(str(dest)+'.part')
    record = {'key':key,'url':url,'archive':str(dest),'expected_sha512':expected,'cache_path':str(EDEN/'.cache/cpm'/obj.get('package',key).lower()/version),'patches':obj.get('patches',[])}
    patches=[EDEN/'.patch'/key/p for p in obj.get('patches',[])]
    record['patch_key'] = hashlib.sha512(b''.join(p.read_bytes() for p in patches)).hexdigest() if patches else 'none'
    if dest.exists() and hashlib.sha512(dest.read_bytes()).hexdigest()==expected:
        record['status']='verified-existing'
        return record
    # GitHub API gives the same official release asset without browser URL TLS trouble.
    download_url=url
    headers=[]
    if artifact and host=='github.com':
        req=urllib.request.Request(f'https://api.github.com/repos/{obj["repo"]}/releases/tags/{version}',headers={'User-Agent':'eden-dependency-prefetch'})
        data=json.load(urllib.request.urlopen(req,timeout=25))
        asset=next((a for a in data['assets'] if a['name']==artifact),None)
        if asset is None: raise RuntimeError('official release asset missing: '+artifact)
        download_url=asset['url']
        headers=['-H','Accept: application/octet-stream','-H','User-Agent: eden-dependency-prefetch']
    for attempt in range(2):
        cmd=['curl','-4','-L','--fail','--silent','--show-error','--connect-timeout','15','--max-time','600']
        if part.exists() and artifact: cmd+=['-C','-']
        cmd+=headers+['-o',str(part),download_url]
        proc=subprocess.run(cmd,text=True,capture_output=True)
        record['curl_exit']=proc.returncode
        record['bytes']=part.stat().st_size if part.exists() else 0
        if proc.returncode==0:
            actual=hashlib.sha512(part.read_bytes()).hexdigest()
            record['actual_sha512']=actual
            if actual!=expected:
                record['status']='hash-mismatch'
                break
            part.replace(dest)
            record['status']='verified'
            break
        record['status']='download-failed'
        record['error']=proc.stderr.strip()
        if not artifact or proc.returncode not in (18,28,56): break
    print(json.dumps(record),flush=True)
    (OUT/(key+'-result.json')).write_text(json.dumps(record,indent=2)+'\n')
    return record

def safe(key):
    try:return fetch(key)
    except Exception as e:
        rec={'key':key,'status':'exception','error':str(e)}
        print(json.dumps(rec),flush=True)
        (OUT/(key+'-result.json')).write_text(json.dumps(rec,indent=2)+'\n')
        return rec

OUT.mkdir(parents=True,exist_ok=True)
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
    results=list(pool.map(safe,KEYS))
(OUT/'source-prefetch-results.json').write_text(json.dumps(results,indent=2)+'\n')
print('FINISHED',sum(r.get('status','').startswith('verified') for r in results),'/',len(results),flush=True)
