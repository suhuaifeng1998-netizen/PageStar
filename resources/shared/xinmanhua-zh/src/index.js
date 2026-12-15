const baseUrl='https://xapi.xinmanhua.net';
const headers={'User-Agent':'okhttp/3.10.0'};
async function api(path,body){const response=body===undefined?await http.get(baseUrl+path,{headers,responseType:'json'}):await http.post(baseUrl+path,body,{headers:{...headers,'Content-Type':'application/x-www-form-urlencoded'},responseType:'json'});if(response.body.errors)throw new Error('新漫画：'+JSON.stringify(response.body.errors));return response.body;}
const summary=row=>({url:`/worksinfos/${row.attributes.wid}?include=chapters.digests`,title:row.attributes.title,thumbnailUrl:row.attributes.logo_detail});
globalThis.__extension={createSource:()=>({
  baseUrl,
  async getPopular(page){const data=await api('/search/catalog?keyword=all&ischarge=2&isfinish=2&order=0&page='+page);return{items:data.data.map(summary),hasNextPage:page<data.meta.pagination.total_pages};},
  async search(query,page){const data=await api('/search/selfdefine',`keyword=${encodeURIComponent(query)}&page=${page}`);return{items:data.data.map(summary),hasNextPage:page<data.meta.pagination.total_pages};},
  async getMangaDetails(manga){const data=await api(manga.url);const book=data.data?.attributes;if(!book?.title)throw new Error('新漫画没有返回作品详情');return{...manga,title:book.title,thumbnailUrl:book.logo_detail,author:book.author,description:book.description||book.intro,status:'unknown'};},
  async getChapters(manga){const data=await api(manga.url);return(data.included||[]).filter(row=>row.type==='chapters'&&(row.attributes.title||row.attributes.intro)).sort((a,b)=>b.attributes.cidx-a.attributes.cidx).map(row=>({url:`/chapters/${row.id}/qualitywebs`,name:(row.attributes.ischarge||row.attributes.isvipchap?'🔒 ':'')+[row.attributes.title,row.attributes.intro].filter(Boolean).join(' '),number:Number(row.attributes.cidx)||undefined,uploadedAt:Number(row.attributes.showtime)*1000||undefined}));},
  async getPages(chapter){const data=await api(chapter.url);const images=(data.data||[]).map(row=>row.attributes?.url).filter(Boolean);if(!images.length)throw new Error('新漫画没有提供此章节的公开图片，请确认访问权限');return images.map((imageUrl,index)=>({index,imageUrl,headers:{Referer:baseUrl+'/'}}));},
  imageHeaders:()=>headers,
})};
