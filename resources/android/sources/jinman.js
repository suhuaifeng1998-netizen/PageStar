// Public HTML only. Each Android audit binds the source to exactly one origin.
globalThis.__extension = {createSource({route}) {
  const baseUrl='https://'+route;
  const path=(url,type)=>String(url||'').match(new RegExp('/'+type+'/(\\d+)'))?.[1];
  const unique=items=>[...new Map(items.map(item=>[item.url,item])).values()];
  const coverOf=node=>node?.absUrl('data-original') || node?.absUrl('data-src') || node?.absUrl('src');
  async function document(path) {
    const response=await http.get(baseUrl+path,{headers:{Referer:baseUrl+'/'}});
    const root=html.load(response.body,{baseUrl:response.url});
    if(root.selectFirst('#challenge-form, #cf-challenge-running, .g-recaptcha') ||
       /Just a moment|Access denied|安全驗證|年齡確認/i.test(root.selectFirst('title')?.text()||''))
      throw Error('网站要求访问验证');
    return root;
  }
  function album(root,id) {
    // The site's open-graph image is a logo. Use the actual album thumbnail.
    const canonical=root.selectFirst('link[rel=canonical]')?.attr('href') ||
      root.selectFirst('meta[property="og:url"]')?.attr('content');
    const title=root.selectFirst('#book-name, h1[itemprop=name], h1')?.text()?.trim();
    if(!id || (canonical && path(canonical,'album')!==id) || !title ||
        !root.selectFirst('a[href*="/photo/"]')) return null;
    const cover=root.select('.thumb-overlay img, .album-cover img').map(coverOf)
      .find(url=>url && url.includes('/albums/'+id+'.'));
    return {url:'/album/'+id,title,thumbnailUrl:cover||''};
  }
  async function listing(pathname) {
    const root=await document(pathname);
    // Some single-result queries redirect to an album with unrelated recommendations.
    if(root.selectFirst('#book-name')) {
      const detail=album(root,path(root.selectFirst('link[rel=canonical]')?.attr('href') ||
        root.selectFirst('meta[property="og:url"]')?.attr('content'),'album'));
      if(detail) return {items:[detail],hasNextPage:false};
    }
    const items=unique(root.select('.thumb-overlay a[href*="/album/"], .well-sm a[href*="/album/"], .row .p-t-5 a[href*="/album/"], .thumb-overlay-albums a[href*="/album/"]').map(a=>{
      const id=path(a.attr('href'),'album'), img=a.selectFirst('img');
      const title=(a.selectFirst('.title-truncate,.video-title,.title')?.text()||a.attr('title')||img?.attr('title')||img?.attr('alt')||'').trim();
      return id && title && img && {url:'/album/'+id,title,thumbnailUrl:coverOf(img)};
    }).filter(Boolean));
    return {items,hasNextPage:!!root.selectFirst('.pagination .next a')};
  }
  const clean=s=>s.trim().replace(/^[「“"]|[」”"]$/g,'').trim();
  // Author and translation tags are kept for ranking, not sent as search operators.
  const core=s=>s.replace(/^(?:(?:\[[^\]]+\]|【[^】]+】)\s*)+|(?:\s*(?:\[[^\]]+\]|【[^】]+】))+$/g,'').trim()||s;
  const key=s=>s.replace(/\s+/g,'').toLowerCase();
  async function search(input,p) {
    const q=clean(String(input));
    const empty={items:[],hasNextPage:false};
    if(!q) return empty;
    const id=q.match(/^(?:jm[\s-]*)?([1-9]\d{0,9})$/i)?.[1];
    if(id && p>1) return empty;
    if(id && p===1) {
      try {
        const item=album(await document('/album/'+id),id);
        if(item) return {items:[item],hasNextPage:false};
      } catch(e) {
        if(e.status!==404) throw e;
      }
    }
    const body=core(q);
    const fetch=term=>listing('/search/photos?search_query='+encodeURIComponent(term)+'&page='+p);
    const result=await fetch(body);
    if(body===q && result.items.length) return result;
    const exact=items=>items.filter(it=>key(it.title)===key(q));
    const found=exact(result.items);
    if(found.length) return {items:found,hasNextPage:false};
    const matching=items=>items.filter(it=>key(core(it.title))===key(body));
    const same=matching(result.items);
    if(same.length) return {items:same,hasNextPage:result.hasNextPage};
    if(p===1 && [...body].length>12 && (!result.items.length || body!==q)) {
      const shorter=await fetch([...body].slice(0,12).join(''));
      const full=exact(shorter.items);
      const matches=full.length?full:matching(shorter.items);
      if(matches.length) return {items:matches,hasNextPage:false};
    }
    return result;
  }
  return {
    baseUrl,
    search,
    getPopular:p=>listing('/albums?o=mv&page='+p),
    async getMangaDetails(manga) {
      const root=await document(manga.url);
      const title=root.selectFirst('#book-name, h1[itemprop=name], h1')?.text();
      if(!title || !root.selectFirst('a[href*="/photo/"]')) throw Error('未取得可阅读的作品详情');
      return {...manga,title,author:root.select('.author a, [itemprop=author]').map(a=>a.text()).join('、'),
        description:root.selectFirst('[itemprop=description], .p-t-5 .intro')?.text()};
    },
    async getChapters(manga) {
      const root=await document(manga.url);
      let links=root.select('.episode a[href*="/photo/"], .episode-list a[href*="/photo/"]');
      if(!links.length) links=root.select('a[href*="/photo/'+path(manga.url,'album')+'"]').slice(0,1);
      return unique(links.map(a=>{
        const id=path(a.attr('href'),'photo');
        return id && {url:'/photo/'+id,name:a.text().trim()||'全文'};
      }).filter(Boolean)).reverse();
    },
    async getPages(chapter) {
      const root=await document(chapter.url);
      const id=path(chapter.url,'photo');
      const pages=root.select('img[data-original], img[data-src], img[id^=album_photo]').map(coverOf)
        .filter(url=>url && url.includes('/media/photos/'+id+'/') && !url.includes('_3x4.'));
      if(!pages.length) throw Error('未取得原站公开的章节图片');
      return [...new Set(pages)].map((imageUrl,index)=>({index,imageUrl,headers:{Referer:baseUrl+chapter.url}}));
    },
    imageHeaders:()=>({Referer:baseUrl+'/'})
  };
}};
