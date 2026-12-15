import { createHtmlSource } from '../../shared/html-source.js';
const baseUrl='https://www.dongman.la';
globalThis.__extension={createSource:()=>createHtmlSource({baseUrl,list:'main ul.divide-y > li',link:'h2 a[href*="/manhua/detail/"]',popular:p=>'/manhua/serial/'+(p>1?p+'.html':''),latest:p=>'/manhua/serial/'+(p>1?p+'.html':''),search:(q,p)=>`/manhua/so/${encodeURIComponent(q)}/${p}.html`,next:'a:contains(下一页)',title:'h1[itemprop="name"]',detailCover:'.detail-cover img',author:'.detail-author',description:'.detail-description p',chapters:'#chapters .grid a[href*="/manhua/chapter/"]',pages:async(_body,url,root)=>{
  const all=root.selectFirst('a[href$="/all.html"]')?.absUrl('href');
  if(all){const response=await http.get(all,{headers:{Referer:url}});root=html.load(response.body,{baseUrl:all});url=all;}
  const images=root.select('img.reader-img').map(image=>image.absUrl('data-src')||image.absUrl('src')).filter(Boolean);
  if(!images.length)throw new Error('动漫啦未提供本章图片，请确认来源访问状态');
  return images.map((imageUrl,index)=>({index,imageUrl,headers:{Referer:url}}));
}})};
