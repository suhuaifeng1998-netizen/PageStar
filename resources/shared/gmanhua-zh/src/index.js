import { createLegacySource } from '../../legacy/source.js';
import { unpack } from '../../shared/html-source.js';
import { readJsData, imageUrlsData } from '../../shared/js-data.js';
import rule from './rule.json';
globalThis.__extension={createSource(){
  const baseUrl='https://www.gmanhua.com';
  const source=createLegacySource({...rule,bookSourceUrl:baseUrl,ruleBookName:'class.csly1z@tag.a.0@text',ruleBookAuthor:'',ruleBookKind:''});
  const chapters=source.getChapters;
  source.getChapters=async manga=>{
    const items=(await chapters(manga)).map(chapter=>({...chapter,number:Number(/第\s*(\d+)\s*[本话話卷]/.exec(chapter.name)?.[1])||chapter.number}));
    return items.every(chapter=>chapter.number!==undefined)?items.sort((a,b)=>b.number-a.number):items;
  };
  source.getPages=async chapter=>{
    const url=/^https?:/.test(chapter.url)?chapter.url:baseUrl+chapter.url;
    const body=(await http.get(url,{headers:{Referer:baseUrl+'/'}})).body;
    const id=/\bDM5_CID\s*=\s*['"]?(\d+)/.exec(body)?.[1];
    const count=/\bDM5_IMAGE_COUNT\s*=\s*['"]?(\d+)/.exec(body)?.[1];
    const packed=html.load(body).select('script').map(script=>script.html()).find(script=>script?.includes('eval(function(p,a,c,k,e'));
    if(!packed||!id||!count)throw new Error('G漫画未提供章节参数，请确认章节权限或登录状态');
    const decoded=unpack(packed);
    const expression=/\bguidkey\s*=\s*([^;]+);/.exec(decoded)?.[1];
    const key=expression?readJsData(expression):undefined;
    if(!key)throw new Error('G漫画图片密钥格式已变化');
    const response=await http.post(baseUrl+'/chapterimagefun.ashx?d='+Date.now(),`cid=${id}&page=1&key=${encodeURIComponent(key)}&showcount=${count}`,{headers:{Referer:url,'X-Requested-With':'XMLHttpRequest','Content-Type':'application/x-www-form-urlencoded'}});
    const code=unpack(response.body);
    const images=imageUrlsData(code);
    if(!Array.isArray(images)||!images.length)throw new Error('G漫画未返回此章节的公开图片');
    if(images.length!==Number(count))throw new Error(`G漫画图片数量不完整：${images.length}/${count}，请刷新章节重试`);
    return images.map((imageUrl,index)=>({index,imageUrl,headers:{Referer:url}}));
  };
  return source;
}};
