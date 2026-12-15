import { createLegacySource } from '../../legacy/source.js';
import rule from './rule.json';

globalThis.__extension = { createSource() {
  const source = createLegacySource({ ...rule, ruleChapterList: 'class.chapter__list clearfix@tag.li' });
  source.getChapters = async manga => {
    // Keep the website's newest-first directory and flag the actual paid entries.
    const response = await http.get(`${source.baseUrl}${manga.url}`);
    const document = html.load(response.body);
    return document.select('.j-chapter-item').map(item => {
      const link = item.selectFirst('a[data-hreflink]');
      const name = link?.text().trim();
      return { url: link?.attr('data-hreflink'), name: item.selectFirst('.vip-tag') ? `🔒 ${name}` : name,
        number: Number(/第\s*(\d+(?:\.\d+)?)话/.exec(name || '')?.[1]) || undefined };
    }).filter(chapter => chapter.url && chapter.name);
  };
  source.getPages = async chapter => {
    const match = /\/(\d+)\/(\d+)\.html/.exec(chapter.url);
    if (!match) throw new Error('漫客栈章节地址格式已变化');
    const url = /^https?:/.test(chapter.url) ? chapter.url : `${source.baseUrl}${chapter.url}`;
    const response = await http.get(`https://comic.mkzcdn.com/chapter/content/v1/?comic_id=${match[1]}&chapter_id=${match[2]}&quality=1&type=1&format=0`, {
      responseType: 'json', headers: { Referer: url, 'Cache-Control': 'no-cache' },
    });
    const data = response.body;
    if (String(data.code) !== '200') throw new Error(`漫客栈：${data.message || '此章节需要登录或购买，请在来源网站确认权限'}`);
    const pages = data.data?.page;
    if (!Array.isArray(pages) || !pages.length) throw new Error('漫客栈未提供可读图片，请在来源网站确认章节权限');
    return pages.map((page, index) => {
      if (typeof page.image !== 'string' || !/^https?:\/\//.test(page.image)) throw new Error('漫客栈返回无效的图片地址');
      return { index, imageUrl: page.image.replace(/^http:/, 'https:'), headers: { Referer: url } };
    });
  };
  return source;
} };
