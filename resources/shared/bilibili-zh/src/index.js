import { sign, fingerprint } from './sign.js';
import { decryptImage } from './image.js';
import { requestCookies } from './cookies.js';
const baseUrl='https://manga.bilibili.com';
const ua='Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Safari/537.36';
let identityPromise, keyPromise;
function identity(){return identityPromise??=(async()=>{let info=await storage.get('buvid');if(!info){const response=await http.get('https://api.bilibili.com/x/frontend/finger/spi',{responseType:'json',headers:{'User-Agent':ua,Referer:baseUrl+'/','Accept-Language':'zh-CN,zh,en'}});info=response.body.data;if(!info?.b_3)throw new Error('无法获取哔哩漫画设备会话');await storage.set('buvid',info);}return info;})().catch(error=>{identityPromise=undefined;throw error;});}
function keys(){return keyPromise??=(async()=>{let pair=await storage.get('image-key-p256');if(!pair){pair=crypto.p256KeyPair();await storage.set('image-key-p256',pair);}return pair;})();}
async function api(method,data,from='/',id){
  const info=await identity(),body=JSON.stringify(data);
  const cookies=requestCookies(info,prefs.get('cookie'));
  const headers={'User-Agent':ua,'Content-Type':'application/json','Accept-Language':'zh-CN,zh,en',Referer:baseUrl+from,Cookie:cookies.header};
  if(id!==undefined)headers['x-bili-data-sn']='1E74C20E5720FBF3BB351965D7A9DFC1';
  const response=await http.post(`${baseUrl}/twirp/comic.v1.Comic/${method}?device=pc&platform=web${id===undefined?'':'&ultra_sign='+sign(body)}&nov=27&a=810`,body,{responseType:'json',headers});
  const value=response.body;if(value.code!==0)throw new Error(`哔哩漫画：${value.msg||value.message||'错误 '+value.code}`);
  if(!value.bytesData)return value.data;
  const key=[...utf8.encode(cookies.buvid3).filter((_,i)=>i%2===0).slice(0,18),...utf8.encode('web'),...utf8.encode(String(id)).slice(-3)];while(key.length<24)key.push(61);
  return JSON.parse(utf8.decode(crypto.aesDecrypt(base64.decodeBytes(value.bytesData),key,{mode:'cbc',iv:key.slice(0,16)})));
}
const summary=entry=>({url:'/detail/mc'+(entry.id||entry.season_id),title:entry.real_title||html.load(entry.title).text(),thumbnailUrl:entry.vertical_cover+'@450w.webp'});
const comicId=url=>Number(/mc(\d+)/.exec(url)?.[1]);
globalThis.__extension={preferences:()=>[{type:'text',key:'cookie',label:'登录 Cookie（可选）',description:'仅在读取本人已购章节时填写来源网站的登录 Cookie；保存在此扩展的本机设置中。',default:''}],createSource:()=>({
  baseUrl,
  async getPopular(page){const items=await api('ClassPage',{style_id:-1,area_id:-1,is_finish:-1,order:0,special_tag:0,page_num:page,page_size:15,is_free:-1,m2:fingerprint(ua)},'/classify','-1');return{items:items.map(summary),hasNextPage:items.length>0};},
  async search(query,page){const data=await api('Search',{key_word:query,page_num:page,page_size:15},'/search?keyword='+encodeURIComponent(query));return{items:data.list.map(summary),hasNextPage:page*15<data.total_num};},
  async getMangaDetails(manga){const id=comicId(manga.url),data=await api('ComicDetail',{comic_id:id},'/detail/mc'+id,String(id));return{...summary(data),author:data.author_name?.join('、'),description:data.introduction,status:data.is_finish===1?'completed':'ongoing',genres:data.styles};},
  async getChapters(manga){const id=comicId(manga.url),data=await api('ComicDetail',{comic_id:id},'/detail/mc'+id,String(id));return data.ep_list.map(ep=>({url:`/mc${id}/${ep.id}`,name:(ep.is_locked&&!ep.is_in_free?'🔒 ':'')+ep.short_title+' '+ep.title,number:Number(ep.short_title)||undefined,uploadedAt:Date.parse(ep.pub_time.replace(' ','T')+'+08:00')||undefined}));},
  async getPages(chapter){const ep=Number(chapter.url.split('/').at(-1));const data=await api('GetImageIndex',{ep_id:ep,m2:fingerprint(ua)},chapter.url,String(ep));if(!data.images?.length)throw new Error('哔哩漫画没有提供图片，请确认登录和购买权限');return data.images.map((image,index)=>({index,url:chapter.url+'#'+encodeURIComponent(image.path)}));},
  async getImageUrl(page){const [chapter,path]=page.url.split('#');const urls=JSON.stringify([decodeURIComponent(path)+'@1100w.avif']);const pair=await keys();const tokens=await api('ImageToken',{urls,m1:pair.publicKey},chapter,urls);const token=tokens[0];if(!token?.complete_url&&!token?.url)throw new Error('哔哩漫画未提供图片令牌');const url=token.complete_url||token.url+(token.url.includes('?')?'&':'?')+'token='+encodeURIComponent(token.token);return url+(url.includes('?')?'&':'?')+'code=DanmakuInfo';},
  async transformImage(page,bytes){return{bytes:decryptImage(bytes,page.imageUrl||'',(await keys()).privateKey)};},
  imageHeaders:()=>({'User-Agent':ua,Referer:baseUrl+'/'}),
})};
