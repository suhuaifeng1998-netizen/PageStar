import { assertDocumentAvailable } from './availability.js';
import { unpackData, readJsData, imageUrlsData } from './js-data.js';
// Adapted from Keiyoushi lib-multisrc/dm5 under Apache-2.0.
// Reference commit 5244cf4934b6e6ef3e6213440c3e1e12d8c94c1e.
export function createDm5Source(website) {
  const headers = { "Accept-Language": "zh-TW", Referer: `${website}/` };

  async function document(path) {
    const url = `${website}${path}`;
    const { body } = await http.get(url, { headers });
    const root = html.load(body, { baseUrl: url });
    assertDocumentAvailable(root, body);
    return { root, body };
  }

  async function list(path, selector) {
    const { root } = await document(path);
    const items = [];
    for (const tile of root.select(selector)) {
      const link = tile.selectFirst(".title > a");
      const url = link?.attr("href")?.replace(/^https?:\/\/[^/]+/, "");
      const title = link?.text().trim();
      if (!url || !title) continue;
      const style = tile.selectFirst("p.mh-cover")?.attr("style");
      const cover = style?.match(/url\(['"]?([^'"\)]+)/)?.[1];
      items.push({
        url,
        title,
        thumbnailUrl: tile.selectFirst("img")?.absUrl("src") ?? cover,
      });
    }
    return {
      items,
      hasNextPage: root.selectFirst(".page-pagination a:contains(>)") !== null,
    };
  }

  function literal(script, variable) {
    const value = script.match(
      new RegExp(
        `\\b${variable}\\s*=\\s*("(?:\\\\.|[^"\\\\])*"|'(?:\\\\.|[^'\\\\])*'|-?\\d+)`,
      ),
    )?.[1];
    if (value === undefined)
      throw new Error(`章节缺少 ${variable}，请在网站确认访问权限后重试`);
    return readJsData(value);
  }

  async function getMangaDetails(manga) {
    const { root, body } = await document(manga.url);
    const details = root.selectFirst(".banner_detail_form");
    if (!details) { assertDocumentAvailable(root, body, { fallback: true }); throw new Error("网站的作品详情结构已变化"); }
    return {
      url: manga.url,
      title:
        details
          .selectFirst("p.title")
          ?.text()
          .trim()
          .replace(/\s*\d+(?:\.\d+)?分\s*$/, "") || manga.title,
      thumbnailUrl: details.selectFirst("img")?.absUrl("src"),
      author: details.selectFirst("p.subtitle > a")?.text(),
      description: details.selectFirst("p.content")?.text(),
      genres: details
        .select("p.tip a")
        .map((link) => link.text())
        .filter(Boolean),
      status: details.text().includes("已完结")
        ? "completed"
        : details.text().includes("连载中")
          ? "ongoing"
          : "unknown",
    };
  }

  async function getChapters(manga) {
    const { root, body } = await document(manga.url);
    const warning = root.selectFirst(".warning-bar")?.text().trim();
    if (warning) throw new Error(warning);
    const container = root.selectFirst("#chapterlistload");
    if (!container) {
      assertDocumentAvailable(root, body, { fallback: true });
      throw new Error("未返回章节目录，请打开原网站确认登录状态或验证要求");
    }
    const titles = root
      .select(".detail-list-title > a.block")
      .map((link) => link.text().split("（")[0]);
    const chapters = [];
    const groups = container.select("ul");
    for (let group = 0; group < groups.length; group++) {
      for (const link of groups[group].select("li > a")) {
        const url = link.attr("href")?.replace(/^https?:\/\/[^/]+/, "");
        const name =
          link.selectFirst("p.title")?.text().trim() || link.text().trim();
        if (!url || !name) continue;
        const number = name.match(
          /(?:第\s*)?(\d+(?:\.\d+)?)\s*[话話回卷]/,
        )?.[1];
        const locked = link.selectFirst(".detail-lock, .view-lock") !== null;
        chapters.push({
          url,
          name: locked ? `🔒 ${name}` : name,
          number: number ? Number(number) : undefined,
          scanlator: titles[group],
        });
      }
    }
    if (root.selectFirst(".detail-list-title a.order")?.text() === "正序")
      chapters.reverse();
    return [
      ...new Map(chapters.map((chapter) => [chapter.url, chapter])).values(),
    ];
  }

  async function getPages(chapter) {
    const { root, body } = await document(chapter.url);
    const chapterUrl = `${website}${chapter.url}`;
    const pageHeaders = { ...headers, Referer: chapterUrl };
    const direct = root
      .select("#barChapter > img.load-src")
      .map((image) => image.absUrl("data-src"))
      .filter(Boolean);
    if (direct.length)
      return direct.map((imageUrl, index) => ({
        index,
        imageUrl,
        headers: pageHeaders,
      }));

    const count = Number(literal(body, "DM5_IMAGE_COUNT"));
    const cid = literal(body, "DM5_CID");
    const mid = literal(body, "DM5_MID");
    const date = literal(body, "DM5_VIEWSIGN_DT");
    const signature = literal(body, "DM5_VIEWSIGN");
    if (!Number.isInteger(count) || count < 1 || count > 1000)
      throw new Error("网站返回的章节图片数量无效");
    return Array.from({ length: count }, (_, index) => {
      const pairs = {
        cid,
        page: index + 1,
        key: "",
        language: 1,
        gtk: 6,
        _cid: cid,
        _mid: mid,
        _dt: date,
        _sign: signature,
      };
      const query = Object.entries(pairs)
        .map(([key, value]) => `${key}=${encodeURIComponent(value)}`)
        .join("&");
      return {
        index,
        url: `${chapterUrl.replace(/\/$/, "")}/chapterfun.ashx?${query}`,
        headers: pageHeaders,
      };
    });
  }

  async function getImageUrl(page) {
    const { body } = await http.get(page.url, {
      headers: page.headers ?? headers,
    });
    const urls = imageUrlsData(unpackData(body));
    if (!urls[0]) throw new Error('网站返回的图片列表为空');
    return urls[0];
  }

  return {
    baseUrl: website,
    getPopular: (page) =>
      list(`/manhua-list-p${page}/`, "ul.mh-list > li > .mh-item"),
    search: (query, page) =>
      list(
        `/search?title=${encodeURIComponent(query)}&language=1&page=${page}`,
        "ul.mh-list > li, .banner_detail_form",
      ),
    getMangaDetails,
    getChapters,
    getPages,
    getImageUrl,
    imageHeaders: () => headers,
  };
}
