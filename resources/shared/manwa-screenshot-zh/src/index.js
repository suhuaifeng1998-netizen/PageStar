import { absolute, pcUA } from '../../shared/html-source.js';
import { assertDocumentAvailable } from '../../shared/availability.js';

const entries = { main: 'https://manwauc.cc', backup: 'https://manwaue.cc', ai: 'https://manwa.me' };
export function createManwaSource(baseUrl) {
  let activeBase = baseUrl;
  const headers = { 'User-Agent': pcUA };
  async function document(path) {
    // Only the three requested, identity-checked family entries are eligible. Login/challenge
    // errors propagate; a reachable but unrelated Google landing page is not an empty catalog.
    for (const mirror of [activeBase, ...Object.values(entries).filter(value => value !== activeBase)]) {
      const url = absolute(local(path), `${mirror}/`);
      const response = await http.get(url, { headers: { ...headers, Referer: `${mirror}/` } });
      const root = html.load(response.body, { baseUrl: response.url || url });
      assertDocumentAvailable(root, response.body);
      const title = root.selectFirst('title')?.text().trim() || '';
      const canonical = root.selectFirst('link[rel="canonical"]')?.attr('href') || '';
      const identity = /^https:\/\/manwa\.me(?:\/|$)/i.test(canonical)
        && (title.includes('漫蛙') || root.selectFirst('#cp_img'));
      if (!identity || /^Google$/i.test(title)) continue;
      activeBase = mirror;
      return { root, body: response.body, url: response.url || url };
    }
    throw Object.assign(new Error('已确认的漫蛙镜像入口当前均未返回漫画页面，请稍后重试或查看官方走失页'), { name: 'NotFoundError' });
  }
  const image = element => element?.attr('data-original') || element?.attr('data-src') || element?.attr('src');
  const local = value => String(value || '').replace(/^https?:\/\/[^/]+/, '');
  function cards(root, selector, titleSelector) {
    return [...new Map(root.select(selector).map(row => {
      const link = row.attr('href') ? row : row.selectFirst('a[href^="/book/"]');
      const title = (titleSelector ? row.selectFirst(titleSelector)?.text() : link?.attr('title'))?.trim();
      const cover = image(row.selectFirst('img'));
      return { url: local(link?.attr('href')), title, thumbnailUrl: cover ? absolute(cover, `${activeBase}/`) : undefined };
    }).filter(item => item.title && /^\/book\/\d+/.test(item.url)).map(item => [item.url, item])).values()];
  }
  return {
    baseUrl,
    async getPopular(page) {
      if (page > 1) return { items: [], hasNextPage: false };
      const { root, body } = await document('/rank');
      const items = cards(root, '#rankList_2 > a');
      if (!items.length) { assertDocumentAvailable(root, body, { fallback: true }); throw new Error('漫蛙排行榜结构发生变化，未取得作品'); }
      return { items, hasNextPage: false };
    },
    async search(query, page) {
      const { root, body } = await document(`/search?keyword=${encodeURIComponent(query)}${page > 1 ? `&page=${page}` : ''}`);
      const items = cards(root, 'ul.book-list > li', '.book-list-info-title');
      if (!items.length) assertDocumentAvailable(root, body, { fallback: true });
      return { items, hasNextPage: Boolean(root.select('ul.pagination2 > li').some(item => item.text().trim() === '下一页')) };
    },
    async getMangaDetails(manga) {
      const { root, body } = await document(manga.url);
      const title = root.selectFirst('.detail-main-info-title')?.text().trim();
      if (!title) { assertDocumentAvailable(root, body, { fallback: true }); throw new Error('漫蛙未返回作品详情'); }
      const cover = image(root.selectFirst('.detail-main-cover img'));
      const state = root.select('p.detail-main-info-author').map(item => item.text()).join(' ');
      return { url: manga.url, title, thumbnailUrl: cover ? absolute(cover, activeBase + '/') : manga.thumbnailUrl,
        author: root.select('p.detail-main-info-author span.detail-main-info-value a').map(item => item.text()).join('、'),
        description: root.selectFirst('#detail .detail-desc')?.text().trim(),
        genres: root.select('.detail-main-info-class .info-tag').map(item => item.text().trim()),
        status: /已完结/.test(state) ? 'completed' : /连载中/.test(state) ? 'ongoing' : 'unknown' };
    },
    async getChapters(manga) {
      const { root, body } = await document(manga.url);
      const chapters = root.select('ul#detail-list-select > li > a').map(link => {
        const name = link.text().trim();
        return { url: local(link.attr('href')), name, number: Number(/(?:第\s*)?(\d+(?:\.\d+)?)\s*[话話回章卷]/.exec(name)?.[1]) || undefined };
      }).filter(chapter => /^\/chapter\/\d+/.test(chapter.url) && chapter.name).reverse();
      if (!chapters.length) { assertDocumentAvailable(root, body, { fallback: true }); throw new Error('漫蛙没有提供可读取的章节目录'); }
      return [...new Map(chapters.map(chapter => [chapter.url, chapter])).values()];
    },
    async getPages(chapter) {
      const { root, body, url } = await document(chapter.url);
      const pages = root.select('#cp_img .img-content img[data-r-src]').map((img, index) => ({ index, imageUrl: absolute(img.attr('data-r-src'), url), headers: { Referer: url } }));
      if (!pages.length) { assertDocumentAvailable(root, body, { fallback: true }); throw new Error('漫蛙未提供当前章节图片，请确认登录或章节权限'); }
      return pages;
    },
    imageHeaders: () => ({ ...headers, Referer: `${activeBase}/` }),
    getWebUrl: manga => absolute(manga?.url || '/', `${activeBase}/`),
    transformImage(page, bytes) {
      if (!/[?&]v=20220724(?:&|$)/.test(page.imageUrl || '')) return {};
      const key = 'my2ecret782ecret';
      return { bytes: crypto.aesDecrypt(bytes, key, { mode: 'cbc', iv: key, padding: false }) };
    },
  };
}
globalThis.__extension = { createSource(info) { if (!entries[info.key]) throw new Error('未知漫蛙入口'); return createManwaSource(entries[info.key]); } };
