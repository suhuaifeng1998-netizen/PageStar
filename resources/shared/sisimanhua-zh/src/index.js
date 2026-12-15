import { createLegacySource } from '../../legacy/source.js';
import rule from './rule.json';

globalThis.__extension = { createSource() {
  const source = createLegacySource({ ...rule,
    ruleSearchUrl: '/statics/search.aspx?key=searchKey&page=searchPage',
    ruleSearchList: '@css:#listbody > li',
    ruleChapterList: '@css:ul[id^="mh-chapter-list"] li a[href]:not([href^="javascript:"])',
    ruleSearchCoverUrl: 'tag.img@src',
    ruleChapterName: 'text', ruleContentUrl: 'href',
  });
  source.getPages = async chapter => {
    const url = /^https?:/.test(chapter.url) ? chapter.url : source.baseUrl + chapter.url;
    const response = await http.get(url);
    const encoded = /var\s+qTcms_S_m_murl_e\s*=\s*"([^"]+)"/.exec(response.body)?.[1];
    if (!encoded) throw new Error('思思漫画章节格式已变化，未找到当前图片数据');
    const images = base64.decode(encoded).split('$qingtiandy$').filter(Boolean);
    if (!images.length) throw new Error('思思漫画未提供章节图片');
    return images.map((imageUrl, index) => {
      if (!/^https?:\/\//.test(imageUrl)) throw new Error('思思漫画返回的图片格式需要进一步适配');
      return { index, imageUrl, headers: { Referer: url } };
    });
  };
  return source;
} };
