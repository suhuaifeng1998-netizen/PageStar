import { app, net, shell } from 'electron';
import { EventEmitter } from 'node:events';
import { createHash, verify } from 'node:crypto';
import { join } from 'node:path';
import { appendFile, mkdir, readFile, rename, stat, writeFile } from 'node:fs/promises';
import { readFileSync, existsSync, readdirSync } from 'node:fs';
import yauzl from 'yauzl';
import { compareVersions } from './updater';

const repo='suhuaifeng1998-netizen/PageStar';
const key='-----BEGIN PUBLIC KEY-----\nMIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEA1TycWsUcojs3HHkl9Hg8MZVQiyvW+I5LE/Yl6rFbGB3In7OPrEjfHwswp59Qh70afi4jLE+Nvwte1qtVzSslzluS2ngIoRySAgBxg+kpBTDTf/cRYcPV0lde/b6u7qaL5fb1kmr05o8KU3oJB9/S41cYe3ZZB/4/+ay0d0AwjLwVSwBBjJSqWcjwwAIPP+qniK+NM0jZxZgAUldDQh5AsX0c9GEuvqle13RFZrw4vnkaAt1iftvym44goVZgxwfdudrLy5EQplzuyHZQrXUF7at/LgBTnDQ1stJKdf8GetzWfegaZ0onBRdMAKh2cSNxVPtej4YIHKuJ46p+3wvS8PP6fIkIhdLRelCG7AW/Jc8ppYek2CVhqR0BRQFwNloj5zJT8X7riJrd5kgI5Y63M9Wq3+HmUQMxooARqN0g/129v/PLN3v28jREYjXrfUQ4M4vp58kG0VJVg0emjETaLzk8i9rvbtdeIV42OFwMJgk4fuv6Ndtq+i+l43bOp3aNAgMBAAE=\n-----END PUBLIC KEY-----';
const baseRevision=2026121501;
const root=()=>join(app.getPath('userData'),'pagestar-updates');
type Asset={file:string;release:string;size:number;sha256:string;version:string;revision:number;appVersion:string;tree:string};
type Feed={schema:number;serial:number;windows:Asset;windowsBeta?:Asset;resources:{windows:Asset}};
const hash=(data:Buffer)=>createHash('sha256').update(data).digest('hex');
const metaPath=()=>join(root(),'manifest-state.json');
type Signed={json:string;sig:string};
export function checked(s:Signed):Feed {
  if (!verify('RSA-SHA256',Buffer.from(s.json),key,Buffer.from(s.sig,'base64'))) throw Error('更新签名不正确');
  const m=JSON.parse(s.json) as Feed;
  if(m.schema!==1 || !Number.isSafeInteger(m.serial)) throw Error('不支持的更新清单');
  return m;
}
async function small(url:string) {
  const res=await net.fetch(url,{headers:{Accept:'application/vnd.github.raw+json'},cache:'no-store',signal:AbortSignal.timeout(15000)});
  if(!res.ok || !res.body)throw Error('无法检查版本');
  const reader=res.body.getReader(); const parts:Buffer[]=[]; let size=0;
  for(;;){ const {done,value}=await reader.read(); if(done)break;
    size+=value.length;if(size>131072){await reader.cancel();throw Error('清单过大');}
    parts.push(Buffer.from(value)); }
  return Buffer.concat(parts).toString('utf8');
}
async function manifest(){
  await mkdir(root(),{recursive:true});
  for(const url of ['https://raw.githubusercontent.com/'+repo+'/main/update/','https://api.github.com/repos/'+repo+'/contents/update/']){
    try{
      const [json,sig]=await Promise.all([small(url+'manifest.json'),small(url+'manifest.sig')]);
      const signed={json,sig};const feed=checked(signed);
      if(existsSync(metaPath()) && checked(JSON.parse(await readFile(metaPath(),'utf8'))).serial>feed.serial)continue;
      await writeFile(metaPath()+'.tmp',JSON.stringify(signed));await rename(metaPath()+'.tmp',metaPath());
      return {feed,signed};
    }catch{continue}
  }
  throw Error('无法获取有效的 PageStar 更新清单');
}
async function download(a:Asset,name:string,progress?:(n:number)=>void){
  if(a.file!==name || !/^[a-zA-Z0-9.-]+$/.test(a.release) || !/^[a-f0-9]{64}$/.test(a.sha256) ||
    !Number.isSafeInteger(a.size) || a.size<=0 || a.size>400000000) throw Error('安装包信息无效');
  const dest=join(root(),name);const part=join(root(),a.sha256+'.part');
  for(let attempt=0;attempt<3;attempt++){
    try{
      let n=await stat(part).then(x=>x.size,()=>0);
      if(n>=a.size){await writeFile(part,''); n=0}
      const res=await net.fetch('https://github.com/'+repo+'/releases/download/'+a.release+'/'+a.file,
        {headers:n?{Range:'bytes='+n+'-'}:{},signal:AbortSignal.timeout(600000)});
      if(res.status===200){n=0;await writeFile(part,'')}
      else if(res.status!==206 || !res.headers.get('content-range')?.startsWith('bytes '+n+'-'))throw Error('下载失败 HTTP '+res.status);
      const stream=res.body!.getReader();let last=-1;
      for(;;){
        const {done,value}=await stream.read();if(done)break;
        n+=value.length;if(n>a.size){await stream.cancel();throw Error('文件过大');}
        await appendFile(part,value);
        const p=Math.floor(100*n/a.size);if(last!==p){progress?.(p);last=p}
      }
      if(n!==a.size || hash(await readFile(part))!==a.sha256) throw Error('下载校验失败');
      await rename(part,dest);return dest;
    }catch(e){if(attempt===2)throw e}
  }
  throw Error('下载失败');
}
function tree(dir:string){
  const files:string[]=[];
  for(const folder of readdirSync(dir).sort()){
    for(const f of readdirSync(join(dir,folder)).sort()){
      files.push(folder+'/'+f+' '+hash(readFileSync(join(dir,folder,f))));
    }
  }
  return hash(Buffer.from(files.join('\n')));
}
function active(){
  const meta=join(root(),'active-'+app.getVersion()+'.json');
  if(existsSync(meta)){
    const item=checked(JSON.parse(readFileSync(meta,'utf8'))).resources.windows;
    const dir=join(root(),'res-'+item.sha256);
    if(item.appVersion===app.getVersion() && item.revision>baseRevision && tree(dir)===item.tree)
      return {dir,revision:item.revision};
  }
  return undefined;
}
export function resourceDirectory(fallback:string){
  try{return active()?.dir??fallback}catch{return fallback}
}
async function extract(file:string,dest:string){
  await mkdir(dest);
  await new Promise<void>((ok,fail)=>{
    yauzl.open(file,{lazyEntries:true,strictFileNames:true},(err,zip)=>{
      if(err || !zip){fail(err);return}
      let total=0;
      zip.on('error',fail);zip.on('end',ok);
      zip.on('entry',(e:yauzl.Entry)=>{
        if(!/^[a-zA-Z0-9_-]{1,100}\/(?:manifest\.json|index\.js|NOTICE|LICENSE|icon\.png)$/.test(e.fileName) ||
          (total+=e.uncompressedSize)>64000000){zip.close();fail(Error('资源格式无效'));return}
        zip.openReadStream(e,(error,stream)=>{
          if(error || !stream){zip.close();fail(error);return}
          const chunks:Buffer[]=[];stream.on('error',fail);
          stream.on('data',(b:Buffer)=>chunks.push(b));
          stream.on('end',()=>{
            mkdir(join(dest,e.fileName.split('/')[0]!),{recursive:true})
              .then(()=>writeFile(join(dest,e.fileName),Buffer.concat(chunks),{flag:'wx'}))
              .then(()=>zip.readEntry(),fail);
          });
        });
      });
      zip.readEntry();
    });
  });
}
async function updateResources(signed:Signed,asset:Asset){
  if(asset.appVersion!==app.getVersion() || asset.revision<=(active()?.revision??baseRevision))return;
  const archive=await download(asset,'desktop-resources.zip');
  const temp=join(root(),'temp-'+Date.now());
  await extract(archive,temp);
  if(tree(temp)!==asset.tree)throw Error('资源不完整');
  const dir=join(root(),'res-'+asset.sha256);
  if(!existsSync(dir))await rename(temp,dir);
  if(tree(dir)!==asset.tree)throw Error('资源校验失败');
  const path=join(root(),'active-'+app.getVersion()+'.json');
  await writeFile(path+'.tmp',JSON.stringify(signed));await rename(path+'.tmp',path);
}
export class PageStarUpdater extends EventEmitter {
  autoDownload=false;
  autoInstallOnAppQuit=false;
  allowPrerelease=false;
  allowDowngrade=false;
  private item?:Asset;
  private file?:string;
  async checkForUpdates(){
    const {feed,signed}=await manifest();
    await updateResources(signed,feed.resources.windows).catch(()=>undefined);
    const a=this.allowPrerelease && feed.windowsBeta && compareVersions(feed.windowsBeta.version,feed.windows.version)>0 ? feed.windowsBeta : feed.windows;
    if(compareVersions(a.version,app.getVersion())<=0){this.emit('update-not-available');return}
    this.item=a;
    this.emit('update-available',a);
    if(this.autoDownload)await this.downloadUpdate();
  }
  async downloadUpdate(){
    if(!this.item)throw Error('请先检查更新');
    this.file=await download(this.item,'PageStar-Setup.exe',percent=>this.emit('download-progress',{percent}));
    this.emit('update-downloaded',this.item);
  }
  quitAndInstall(){
    const file=this.file, item=this.item;
    if(!file || !item)return;
    void readFile(file).then(async bytes=>{
      if(hash(bytes)!==item.sha256)throw Error('安装包已变化');
      const error=await shell.openPath(file);
      if(error)throw Error(error);
      app.quit();
    }).catch(e=>this.emit('error',e));
  }
}
