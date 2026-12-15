import { readJsData, assignedData } from "./js-data.js";
import { absolute, pcUA } from "./html-source.js";

function failure(message, name = "ParseError") {
  return Object.assign(new Error(message), { name });
}

export function publicChapterImages(body, base) {
  let configuration;
  try {
    const encrypted = assignedData(body, "params");
    if (typeof encrypted === "string") {
      const bytes = base64.decodeBytes(encrypted);
      if (bytes.length < 32) throw failure("阅读配置长度不正确");
      configuration = JSON.parse(
        utf8.decode(
          crypto.aesDecrypt(bytes.subarray(16), "5V&RoR%Jf@pJPydF", {
            mode: "cbc",
            iv: bytes.subarray(0, 16),
          }),
        ),
      );
      const host = /^https?:\/\/([^/]+)/.exec(base)?.[1];
      if (configuration.host && configuration.host !== host)
        throw failure("阅读配置绑定了其它站点");
    }
  } catch (error) {
    if (typeof configuration === "object") throw error;
    if (/\bparams\s*=\s*["']/.test(body))
      throw failure("无法解码当前站点的公开阅读配置");
  }
  const data = (name) => {
    if (configuration) return configuration[name];
    const pattern = new RegExp(
      "(?:[\"\\']?" + name + "[\"\\']?\\s*[:=]\\s*)",
      "g",
    );
    for (const match of body.matchAll(pattern)) {
      const rest = body.slice(match.index + match[0].length);
      if (/^true\b/.test(rest)) return true;
      if (/^false\b/.test(rest)) return false;
      try {
        return readJsData(rest, true).value;
      } catch {}
    }
  };
  const images = data("chapter_images");
  if (
    !Array.isArray(images) ||
    !images.length ||
    !images.every((value) => typeof value === "string")
  ) {
    throw failure("当前阅读页结构暂不支持，请更新来源或选择其他来源");
  }
  const host =
    data("images_domain") || data("images_hosts")?.[0] || data("cdnurl") || "";
  if (host && typeof host !== "string") throw failure("图片主机格式不正确");
  return images.map((value, index) => {
    if (/^(?:javascript|data|file):/i.test(value))
      throw failure("图片字段包含不支持的地址协议");
    const path =
      host && data("images_base64") && !/^https?:/.test(value)
        ? base64.encode(value)
        : value;
    const url = /^(?:https?:)?\/\//.test(path)
      ? absolute(path, base)
      : absolute(host ? host + path : path, base);
    if (!/^https?:\/\//.test(url)) throw failure("图片地址不是 HTTP 地址");
    return {
      index,
      imageUrl: url,
      headers: { Referer: data("no_referrer") ? "" : base },
    };
  });
}

/** A conservative DOM adapter. A source with no accessible DOM remains unverified. */
export function createManwaPublicSource(baseUrl) {
  const headers = { "User-Agent": pcUA, Referer: baseUrl + "/" };
  async function document(path, formBody) {
    const requested = absolute(path, baseUrl + "/");
    const domain = (value) =>
      /^https?:\/\/([^/]+)/.exec(value)?.[1].replace(/^www\./, "");
    if (domain(requested) !== domain(baseUrl))
      throw failure("链接指向其它网站，需先核实站点身份");
    const response =
      formBody === undefined
        ? await http.get(requested, { headers })
        : await http.request({
            url: requested,
            method: "POST",
            headers: {
              ...headers,
              Origin: baseUrl,
              "Content-Type": "application/x-www-form-urlencoded",
            },
            body: formBody,
          });
    const body = response.body;
    if (
      /Sorry, you have been blocked|Attention Required!.*Cloudflare/i.test(body)
    )
      throw failure(
        "Cloudflare 已阻止当前网络访问；无法在此网络验证来源",
        "AccessDeniedError",
      );
    if (/Just a moment|cf-chl-|Verify you are human/i.test(body))
      throw failure(
        "网站要求正常浏览器验证后重试",
        "VerificationRequiredError",
      );
    if (response.status < 200 || response.status >= 300)
      throw Object.assign(
        failure("来源返回 HTTP " + response.status, "HttpError"),
        { status: response.status },
      );
    const url = response.url || requested;
    if (domain(url) !== domain(baseUrl))
      throw failure("入口跳转到其它网站，需先核实站点身份");
    return { body, url, root: html.load(body, { baseUrl: url }) };
  }
  const stable = (url) =>
    url.startsWith(baseUrl) ? url.slice(baseUrl.length) : url;
  function listing(context) {
    const items = new Map();
    for (const link of context.root.select(
      'a[href^="/comic/"], a[href*="/comic/"], a[href^="/book/"]',
    )) {
      const image = link.selectFirst("img, [data-original], [data-src]");
      const url = link.absUrl("href");
      const title =
        link.attr("title") ||
        image?.attr("alt") ||
        link.selectFirst(".comics-card__title, h3")?.text().trim() ||
        link.text().trim();
      if (!title || !url || !/\/(?:comic|book)\/[^/?#]+\/?$/.test(url))
        continue;
      const thumbnailUrl =
        image?.absUrl("data-src") ||
        image?.absUrl("data-original") ||
        image?.absUrl("src");
      const old = items.get(url);
      items.set(url, {
        url: stable(url),
        title: old?.title || title,
        thumbnailUrl: thumbnailUrl || old?.thumbnailUrl,
      });
    }
    return {
      items: [...items.values()],
      hasNextPage: Boolean(
        context.root.selectFirst(
          'a[rel="next"], .pagination a.next, .pagination2 a:contains(下一页)',
        ),
      ),
    };
  }
  return {
    baseUrl,
    getPopular: async (page) =>
      page === 1
        ? listing(await document("/"))
        : { items: [], hasNextPage: false },
    async search(query, page) {
      const home = await document("/");
      for (const form of home.root.select("form")) {
        const field = form.selectFirst(
          'input[name][type="search"], input[name][placeholder*="关键词"], input[name][placeholder*="关键字"], input[name="keyword"], input[name="q"]',
        );
        const action = form.attr("action");
        if (!field || !action) continue;
        const params = form
          .select('input[type="hidden"][name]')
          .map(
            (input) =>
              `${encodeURIComponent(input.attr("name"))}=${encodeURIComponent(input.attr("value") || "")}`,
          );
        params.push(
          `${encodeURIComponent(field.attr("name"))}=${encodeURIComponent(query)}`,
        );
        if (page > 1) params.push("page=" + page);
        const method = (form.attr("method") || "get").toLowerCase();
        if (method === "post")
          return listing(await document(action, params.join("&")));
        if (method !== "get")
          throw failure("网站搜索方式暂不支持，请更新来源或在原站搜索");
        return listing(
          await document(
            action + (action.includes("?") ? "&" : "?") + params.join("&"),
          ),
        );
      }
      throw failure("网站当前搜索结构未识别，请更新来源或在原站搜索");
    },
    async getMangaDetails(manga) {
      const { root } = await document(manga.url);
      const title = root
        .selectFirst(
          ".comics-detail__title, .comic-main .comic-name, .comic-metas > .metas-title, .comic-detail > .title > span, .detail-main-info-title",
        )
        ?.text()
        .trim();
      if (!title) throw failure("没有识别到作品标题，当前页面结构尚未验证");
      const image = root.selectFirst(
        '.comics-detail img, .comic-main .comic-thumb, .comic-cover img, .detail-main-cover img, meta[property="og:image"]',
      );
      return {
        ...manga,
        title,
        thumbnailUrl:
          image?.absUrl("data-original") ||
          image?.absUrl("src") ||
          image?.absUrl("content") ||
          manga.thumbnailUrl,
        status: "unknown",
      };
    },
    async getChapters(manga) {
      const { root } = await document(manga.url);
      const links = root.select(
        "#chapter-items a[href], #chapters_other_list a[href], .section-title + .pure-g a[href], #detail-list-select a[href]",
      );
      const chapters = links
        .map((link) => ({
          url: stable(link.absUrl("href")),
          name: link.text().trim(),
        }))
        .filter(
          (item) =>
            item.name &&
            item.url &&
            /\/(?:chapter\/|[^/]+\/\d+)/.test(item.url),
        );
      if (!chapters.length)
        throw failure("没有识别到公开章节目录；未证明此站当前可读");
      return [
        ...new Map(chapters.map((item) => [item.url, item])).values(),
      ].reverse();
    },
    async getPages(chapter) {
      const context = await document(chapter.url);
      return publicChapterImages(context.body, context.url);
    },
    imageHeaders: () => ({ "User-Agent": pcUA }),
  };
}
