import { createHtmlSource, absolute } from '../../shared/html-source.js';
const baseUrl='https://m.krmanhua.com';
globalThis.__extension={createSource(){
  const source=createHtmlSource({baseUrl,list:'a.night-card[href^="/manhua/"]',rowIsLink:true,listTitle:'strong',popular:p=>`/comic_list/?w=new&p=${p}`,latest:p=>`/comic_list/update/?p=${p}`,search:(q,p)=>`/search/?k=${encodeURIComponent(q)}&t=1&p=${p}`,next:'a:contains(下一页)',title:'.book-info h1',detailCover:'.book-cover img',author:'.book-info p.muted',description:'.book-desc',chapters:'.chapter-list a',reverse:true,pages:async(_body,url,root)=>{
    const first=root.selectFirst('img.chapter-image')?.absUrl('src');
    if(!first)throw new Error('狂人漫画未提供图片，请确认登录或章节权限');
    const count=Number(root.selectFirst('[data-image-total]')?.attr('data-image-total')||1);
    const next=root.selectFirst('.comic-image-pagination a:contains(下一页)')?.absUrl('href');
    if(count>1&&!next)throw new Error('狂人漫画缺少图片分页地址');
    return Array.from({length:count},(_,index)=>index===0?{index,imageUrl:first,headers:{Referer:url}}:{index,url:next.replace(/([?&]image_page=)\d+/,'$1'+(index+1)),headers:{Referer:next.replace(/([?&]image_page=)\d+/,'$1'+(index+1))}});
  }});
  source.getImageUrl=async page=>{const response=await http.get(page.url,{headers:{Referer:baseUrl+'/'}});const image=html.load(response.body,{baseUrl:page.url}).selectFirst('img.chapter-image')?.absUrl('src');if(!image)throw new Error('狂人漫画未提供此页图片');return image;};
  return source;
}};
