"""Prepare assets for one platform or a resource-only release; run from a clean checkout."""
from pathlib import Path
import hashlib, zipfile, json, sys, re, time, os
root=Path(__file__).resolve().parents[1]
dest=Path(sys.argv[2]).resolve()
module=sys.argv[1]
assert module in ('all','android','windows','resources')
dest.mkdir(exist_ok=True,parents=True)
def digest(data):return hashlib.sha256(data).hexdigest()
def info(file,tag):
    content=(dest/file).read_bytes()
    return dict(file=file,size=len(content),sha256=digest(content),release=tag)
meta=root/'update/manifest.json'
m=json.loads(meta.read_text(encoding='utf8')) if meta.exists() else dict(schema=1,resources={})
old=m.get('serial',0)
m['serial']=max(int(time.time()),old+1)
android=(root/'android/app/build.gradle.kts').read_text(encoding='utf8')
av=re.search(r'versionName\s*=\s*"([\d.]+)"',android)[1]
ac=int(re.search(r'versionCode\s*=\s*(\d+)',android)[1])
wv=json.loads((root/'desktop/apps/desktop/package.json').read_text(encoding='utf8'))['version']
if module in ('all','android'):
    assert ac>m.get('android',{}).get('versionCode',0)
    m['android']=dict(**info('PageStar.apk','android-v'+av),version=av,versionCode=ac,notes=os.getenv('PAGESTAR_NOTES','支持在线检查更新和签名校验。'))
if module in ('all','windows'):
    assert tuple(map(int,wv.split('.')))>tuple(map(int,m.get('windows',{}).get('version','0').split('.')))
    m['windows']=dict(**info('PageStar-Setup.exe','windows-v'+wv),version=wv,notes=os.getenv('PAGESTAR_NOTES','支持在线检查更新和签名校验。'))
if module in ('all','resources') or (module=='android' and len(sys.argv)>3 and int(sys.argv[3])>0):
    revision=int(sys.argv[3])
    assert revision>m['resources'].get('android',{}).get('revision',0)
    tag='resources-'+str(revision)
    for system in (['android'] if module=='android' else ['android','desktop']):
        base=root/'resources'/system
        if system=='android':base=base/'sources'
        file=system+'-resources.zip'
        tree=[]
        with zipfile.ZipFile(dest/file,'w',zipfile.ZIP_DEFLATED,compresslevel=7) as z:
            for f in sorted(base.rglob('*'),key=lambda f:f.relative_to(base).parts):
                if not f.is_file():continue
                assert not f.is_symlink()
                rel=f.relative_to(base).as_posix()
                assert re.fullmatch(r'[a-zA-Z0-9_.-]+',rel) if system=='android' else re.fullmatch(r'[a-zA-Z0-9_-]+/(manifest\.json|NOTICE|LICENSE|icon\.png|index\.js)',rel)
                tree.append(rel+' '+digest(f.read_bytes()))
                z.write(f,rel)
        item=info(file,tag)
        item.update(revision=revision,tree=digest('\n'.join(tree).encode()))
        if system=='android':item['versionCode']=m['android']['versionCode']
        else:item['appVersion']=m['windows']['version']
        m['resources'][system]=item
if not all(k in m for k in ('windows','android','resources')):raise ValueError('Initial publication requires all')
history=root/'update/history.json'
records=json.loads(history.read_text(encoding='utf8')) if history.exists() else []
records.append({k:m[k] for k in ('serial','android','windows','resources')})
history.write_text(json.dumps(records,indent=2,ensure_ascii=False)+'\n',encoding='utf8',newline='\n')
meta.write_text(json.dumps(m,indent=2,ensure_ascii=False)+'\n',encoding='utf8',newline='\n')
print(module,m['serial'])
