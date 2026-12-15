import { unpack } from '../../shared/html-source.js';
import { imageUrlsData } from '../../shared/js-data.js';
const imageCache=new Map();
globalThis.__extension={createSource(info){
  const website=info.key==='xm'?'https://www.xmanhua.com':'https://www.mangabz.com';
  const headers={Cookie:(info.key==='xm'?'xmanhua':'mangabz')+'_lang=2'};
  const relative=url=>url.replace(/^https?:\/\/[^/]+/,'');
  async function document(path){const url=website+relative(path);return html.load((await http.get(url,{headers})).body,{baseUrl:url});}
  async function list(path){const root=await document(path);const items=root.select('.mh-list > li').map(row=>({url:row.selectFirst('a')?.attr('href'),title:row.selectFirst('h2')?.text().trim(),thumbnailUrl:row.selectFirst('img')?.absUrl('src')})).filter(item=>item.url&&item.title);return{items,hasNextPage:root.select('.page-pagination a').at(-1)?.text().trim()==='>'};}
  return{
    baseUrl:website,
    getPopular:page=>list(`/manga-list-p${page}/`),
    getLatest:page=>list(`/manga-list-0-0-2-p${page}/`),
    search:(query,page)=>list(`/search?title=${encodeURIComponent(query)}&page=${page}`),
    async getMangaDetails(manga){const root=await document(manga.url);const title=root.selectFirst('.detail-info-title')?.ownText().trim();if(!title)throw new Error('来源没有返回作品详情');const text=root.selectFirst('.detail-info-tip')?.text()||'';return{...manga,title,thumbnailUrl:root.selectFirst('.detail-info-cover')?.absUrl('src'),author:root.selectFirst('.detail-info-tip > span > a')?.text(),description:root.selectFirst('.detail-info-content')?.text(),status:/完[结結]/.test(text)?'completed':/[连連][载載]/.test(text)?'ongoing':'unknown'};},
    async getChapters(manga){const root=await document(manga.url);return root.select('#chapterlistload > a').map(link=>({url:link.attr('href'),name:link.text().trim(),number:Number(/\d+(?:\.\d+)?/.exec(link.ownText())?.[0])||undefined})).filter(chapter=>/^\/m\d+\//.test(chapter.url||''));},
    async getPages(chapter){const id=/\/m(\d+)/.exec(chapter.url)?.[1];if(!id)throw new Error('来源章节地址无效');let count=Number(/[（(]\s*(\d+)\s*P[）)]/.exec(chapter.name)?.[1]);if(!count){const response=await http.get(website+relative(chapter.url),{headers});count=Number(/(?:MANGABZ|XMANHUA)_IMAGE_COUNT\s*=\s*(\d+)/.exec(response.body)?.[1]);}if(!Number.isSafeInteger(count)||count<1||count>5000)throw new Error('来源未提供有效的章节页数');return Array.from({length:count},(_,index)=>({index,url:`${website}/m${id}/chapterimage.ashx?cid=${id}&page=${index+1}`}));},
    async getImageUrl(page){const id=/[?&]cid=(\d+)/.exec(page.url)?.[1];const key=website+'/'+id;let cache=imageCache.get(key);if(cache?.has(page.index))return cache.get(page.index);const response=await http.get(page.url,{headers:{...headers,Referer:`${website}/m${id}/`}});const script=unpack(response.body);const urls=imageUrlsData(script);if(!urls.length)throw new Error('来源没有返回图片地址');if(!cache){if(imageCache.size>=20)imageCache.delete(imageCache.keys().next().value);cache=new Map();imageCache.set(key,cache);}urls.forEach((url,offset)=>cache.set(page.index+offset,url));return cache.get(page.index);},
    imageHeaders:()=>({Referer:website+'/'}),
  };
}};
