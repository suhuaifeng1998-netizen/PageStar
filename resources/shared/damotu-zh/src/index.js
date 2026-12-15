import { createHtmlSource } from '../../shared/html-source.js';
const baseUrl='http://www.damotu.com';
let catalogPromise;
async function catalog(){return catalogPromise??=(async()=>{const response=await http.get(baseUrl+'/js/book.htm');const match=/\bvar\s+bookData\s*=\s*(\[[\s\S]*\])\s*;?\s*$/.exec(response.body);if(!match)throw new Error('大魔兔目录格式已变化');return JSON.parse(match[1]);})().catch(error=>{catalogPromise=undefined;throw error;});}
async function listing(query,page){const books=(await catalog()).filter(book=>!query||book.name.includes(query));return{items:books.slice((page-1)*30,page*30).map(book=>({url:`/manhua/${book.id}.htm`,title:book.name})),hasNextPage:page*30<books.length};}
globalThis.__extension={createSource(){const source=createHtmlSource({baseUrl,list:'.unused',link:'a',popular:()=>'/manhua/',search:()=>'/manhua/',title:'.nav-box h1',detailCover:'.book-detail-icon img',description:'.book-detail-content',chapters:'.book-fold-list-box a[href]',pages:async(_body,url,root)=>{
  const box=root.selectFirst('[name="preview-box"][node][count][did]');
  const count=Number(box?.attr('count')),node=box?.attr('node'),id=box?.attr('did');
  if(!Number.isSafeInteger(count)||count<1||count>2000||!node||!id)throw new Error('大魔兔没有提供有效的章节页数和图片参数');
  return Array.from({length:count},(_,index)=>({index,imageUrl:`${baseUrl}/image/${index+1}-${id}-${node}.htm`,headers:{Referer:url}}));
}});source.search=listing;source.getPopular=page=>listing('',page);source.getLatest=undefined;return source;}};
