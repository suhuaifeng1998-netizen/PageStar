import { evaluateRule, responseContext, templateValue } from "./selectors.js";
import { availabilityError, assertDocumentAvailable } from '../shared/availability.js';

function assertUnavailable(context) {
  if (context.value?.selectFirst) return assertDocumentAvailable(context.value, context.body, { fallback: true });
  const text = String(context.body ?? '').replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, ' ').replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, ' ').replace(/<[^>]+>/g, ' ');
  const error = availabilityError(text);
  if (error) throw error;
}

function origin(url) {
  return /^https?:\/\/[^/]+/i.exec(url)?.[0];
}

function absolute(value, base) {
  const url = String(value).trim();
  if (/^https?:\/\//i.test(url)) return url;
  if (url.startsWith("//")) return `${base.split(":")[0]}:${url}`;
  const host = origin(base);
  if (!host) throw new Error("来源地址缺少有效域名");
  if (url.startsWith("/")) return host + url;
  if (url.startsWith("?")) return base.split(/[?#]/)[0] + url;
  return base.split(/[?#]/)[0].replace(/[^/]*$/, "") + url;
}

function text(value) {
  return value && typeof value.text === "function"
    ? value.text().trim()
    : value == null
      ? ""
      : String(value).trim();
}

function value(rule, context) {
  return text(evaluateRule(rule, context)[0]);
}

/** Shared host adaptation for archived selector rules. Live validation decides which sites can ship. */
export function createLegacySource(rule) {
  const website = rule.bookSourceUrl.replace(/\/$/, "");
  const baseOrigin = origin(website);
  const pagination = new Map();
  const entityStates = new Map();
  function remember(url, state) {
    if (entityStates.size >= 500) entityStates.delete(entityStates.keys().next().value);
    entityStates.set(absolute(url, `${website}/`), { ...state });
  }
  function stateFor(url) { return { ...(entityStates.get(absolute(url, `${website}/`)) ?? {}) }; }
  const defaultHeaders = rule.httpUserAgent
    ? { "User-Agent": rule.httpUserAgent }
    : {};
  if (rule.header && typeof rule.header === 'object') Object.assign(defaultHeaders, rule.header);
  else if (typeof rule.header === 'string') {
    try { Object.assign(defaultHeaders, JSON.parse(rule.header)); } catch {}
  }
  // Archived cookies are intentionally not replayed: use the host's current cookie session.
  const imageHeaders = { ...defaultHeaders, ...(rule.noPicReffer ? {} : { Referer: `${baseOrigin}/` }) };

  function prepare(template, page, query, context) {
    let source = String(template);
    const charset = /\|char=([a-z0-9_-]+)/i.exec(source)?.[1] ?? "utf-8";
    source = source.replace(/\|char=[a-z0-9_-]+/gi, "");
    const scope = { ...context, page, query, origin: baseOrigin, library: rule.bookSourceLib ?? '' };
    source = source.replace(/@get:\{([^}]+)\}/gi, (_, key) => String(scope.state?.[key.trim()] ?? ''));
    source = source.replace(/\{\{([\s\S]*?)\}\}/g, (_, expression) =>
      String(templateValue(expression, scope) ?? ""),
    );
    source = source
      .replace(/\{,([^{}]*)\}|<,([^<>]*)>/g, (_, braces, angles) => page === 1 ? '' : (braces ?? angles))
      .replace(/searchKey/g, encoding.uriComponent(query, charset))
      .replace(/searchPage/g, String(page));
    const [address, headerText] = source.split(/@Header:/i);
    const requestHeaders = headerText
      ? new Function("host", "thisPage", `return (${headerText})`)(
          baseOrigin,
          scope.url,
        )
      : {};
    const [path, form] = address.split("@");
    const url = absolute(path, `${website}/`);
    const headers = { ...defaultHeaders, ...requestHeaders };
    if (form) {
      if (!form.includes("=")) throw new Error("此来源的请求格式需要单站适配");
      return {
        url,
        charset,
        method: "POST",
        body: form,
        headers: {
          ...headers,
          "Content-Type": "application/x-www-form-urlencoded",
        },
      };
    }
    return { url, headers, charset };
  }

  async function request(template, page = 1, query = "", parent) {
    const context = parent ?? { body: "", url: website, origin: baseOrigin };
    const { charset, ...input } = prepare(template, page, query, context);
    const response = await http.request({ ...input, responseType: "bytes" });
    if (response.status < 200 || response.status >= 300)
      throw Object.assign(new Error(`来源请求返回 HTTP ${response.status}`), {
        name: "HttpError",
        status: response.status,
      });
    const requestedHost = origin(input.url)?.replace(
      /^https?:\/\/(?:www\.|m\.)?/,
      "",
    );
    const finalHost = origin(response.url)?.replace(
      /^https?:\/\/(?:www\.|m\.)?/,
      "",
    );
    if (requestedHost !== finalHost)
      throw new Error("来源跳转到其他域名，需要先核实站点身份");
    const prefix = encoding.decode(
      response.body.slice(0, 4096),
      "windows-1252",
    );
    const label =
      /charset\s*=\s*["']?([a-z0-9_-]+)/i.exec(
        response.headers["content-type"] ?? "",
      )?.[1] ??
      /charset\s*=\s*["']?([a-z0-9_-]+)/i.exec(prefix)?.[1] ??
      charset;
    const result = responseContext(
      encoding.decode(response.body, label),
      response.url,
      baseOrigin,
    );
    result.page = page;
    result.query = query;
    result.state = parent?.state ?? stateFor(input.url);
    result.library = rule.bookSourceLib ?? '';
    if (result.value?.selectFirst) assertDocumentAvailable(result.value, result.body);
    return result;
  }

  function stable(url) {
    return url.startsWith(baseOrigin) ? url.slice(baseOrigin.length) : url;
  }

  function rows(expression, context) {
    return evaluateRule(expression, context, true).flatMap((item) =>
      Array.isArray(item) ? item : [item],
    );
  }

  function nextPage(context, entries, state) {
    if (!entries.length) return { more: false };
    if (context.value?.selectFirst) {
      const link = context.value.selectFirst('a[rel="next"], .page-next a, .next a, a.next, span.current + a');
      const href = link?.attr('href');
      if (!href || href === '#' || href.startsWith('javascript:')) return { more: false };
      return { more: true, url: absolute(href, context.url) };
    }
    const data = context.value?.data ?? context.value;
    const pages = context.value?.meta?.pagination ?? data?.pagination;
    if (Number.isFinite(Number(pages?.total_pages))) return { more: context.page < Number(pages.total_pages) };
    const flag = data?.has_more ?? data?.hasMore ?? data?.more ?? context.value?.has_more;
    if (typeof flag === 'boolean' || flag === 0 || flag === 1) return { more: Boolean(flag) };
    const next = data?.next ?? context.value?.next;
    if (typeof next === 'string' && /^(?:https?:\/\/|\/)/.test(next)) return { more: true, url: absolute(next, context.url) };
    const total = data?.total ?? data?.total_count ?? data?.totalCount ?? context.value?.total;
    return { more: typeof total === 'number' && context.page * state.pageSize < total };
  }

  async function listing(template, query, page, discover = false) {
    const key = JSON.stringify([discover, template, query]);
    let state = pagination.get(key);
    if (!state) {
      if (pagination.size >= 20) pagination.delete(pagination.keys().next().value);
      state = { pageSize: 0, urls: new Map(), lastPage: 0, previousIds: new Set() };
      pagination.set(key, state);
    }
    const numbered = /searchPage|\{\{\s*page\s*\}\}/.test(template);
    const address = page === 1 || numbered ? template : state.urls.get(page);
    if (!address) throw new Error('请先加载此来源的前一页检索结果');
    const context = await request(address, page, query);
    const items = [];
    for (const row of rows(
      (discover && rule.ruleFindList) || rule.ruleSearchList,
      context,
    )) {
      const scope = { ...context, value: row, state: {} };
      const title = value(
        (discover && rule.ruleFindName) || rule.ruleSearchName,
        scope,
      ).replace(/\s+/g, ' ');
      const link = value(
        (discover && rule.ruleFindNoteUrl) || rule.ruleSearchNoteUrl,
        scope,
      );
      if (!title || !link) continue;
      const cover = value(
        (discover && rule.ruleFindCoverUrl) || rule.ruleSearchCoverUrl,
        scope,
      );
      remember(absolute(link, context.url), scope.state);
      items.push({
        url: stable(absolute(link, context.url)),
        title,
        thumbnailUrl: cover ? absolute(cover, context.url) : undefined,
      });
    }
    if (!items.length) assertUnavailable(context);
    state.pageSize = Math.max(state.pageSize, items.length);
    const next = nextPage(context, items, state);
    const repeated = state.lastPage === page - 1 && items.length > 0 && items.every(item => state.previousIds.has(item.url));
    const more = next.more && !repeated && (numbered || Boolean(next.url));
    if (more && next.url) state.urls.set(page + 1, next.url);
    state.lastPage = page;
    state.previousIds = new Set(items.map(item => item.url));
    return { items, hasNextPage: more };
  }

  async function getMangaDetails(manga) {
    let context = await request(manga.url);
    if (rule.ruleBookInit) {
      const initialized = evaluateRule(rule.ruleBookInit, context)[0];
      if (typeof initialized === 'string') context = { ...context, ...responseContext(initialized, context.url, baseOrigin) };
    }
    const title = value(rule.ruleBookName, context);
    if (!title) assertUnavailable(context);
    const details = {
      url: manga.url,
      title: title.replace(/\s+/g, ' ') || manga.title,
      thumbnailUrl: value(rule.ruleCoverUrl, context)
        ? absolute(value(rule.ruleCoverUrl, context), context.url)
        : manga.thumbnailUrl,
      author: value(rule.ruleBookAuthor, context),
      description: value(rule.ruleIntroduce, context),
      status: "unknown",
    };
    remember(manga.url, context.state);
    return details;
  }

  async function getChapters(manga) {
    let context = await request(manga.url);
    if (rule.ruleChapterInit) {
      const initialized = evaluateRule(rule.ruleChapterInit, context)[0];
      if (typeof initialized === 'string') context = { ...context, ...responseContext(initialized, context.url, baseOrigin) };
    }
    const chapterUrl = value(rule.ruleChapterUrl, context);
    if (chapterUrl) context = await request(chapterUrl, 1, '', context);
    const chapters = [];
    const visited = new Set();
    const reverse = String(rule.ruleChapterList).startsWith("-");
    const chapterRule = reverse
      ? rule.ruleChapterList.slice(1)
      : rule.ruleChapterList;
    while (true) {
      if (visited.has(context.url))
        throw new Error("目录下一页重复，无法完整读取章节");
      visited.add(context.url);
      for (const row of rows(chapterRule, context)) {
        const scope = { ...context, value: row, state: { ...context.state } };
        const name = value(rule.ruleChapterName, scope);
        const link = value(rule.ruleContentUrl, scope);
        if (!name || !link) continue;
        remember(absolute(link, context.url), scope.state);
        const number = /(?:第\s*)?(\d+(?:\.\d+)?)\s*[话話回卷]/.exec(name)?.[1];
        chapters.push({
          url: stable(absolute(link, context.url)),
          name,
          number: number ? Number(number) : undefined,
        });
      }
      const next = value(rule.ruleChapterUrlNext, context);
      if (!next) break;
      context = await request(absolute(next, context.url), context.page + 1, context.query, context);
    }
    if (reverse) chapters.reverse();
    if (!chapters.length) assertUnavailable(context);
    return [
      ...new Map(chapters.map((chapter) => [chapter.url, chapter])).values(),
    ];
  }

  async function getPages(chapter) {
    let context = await request(chapter.url);
    if (rule.ruleContentInit) {
      const initialized = evaluateRule(rule.ruleContentInit, context)[0];
      if (typeof initialized === 'string') context = { ...context, ...responseContext(initialized, context.url, baseOrigin) };
    }
    const visited = new Set();
    const pages = [];
    while (true) {
      if (visited.has(context.url))
        throw new Error("章节下一页重复，无法完整读取图片");
      visited.add(context.url);
      const images = evaluateRule(rule.ruleBookContent, context)
        .flatMap((item) => (Array.isArray(item) ? item : [item]))
        .map(text)
        .filter(Boolean);
      if (!images.length) { assertUnavailable(context); throw new Error("来源未返回章节图片"); }
      for (let image of images) {
        let imageBase = context.url;
        let pageContext = context;
        if (rule.ruleBookPageContent) {
          const intermediate = await request(absolute(image, context.url), 1, '', context);
          imageBase = intermediate.url;
          pageContext = intermediate;
          image = value(rule.ruleBookPageContent, intermediate);
          if (!image) throw new Error('图片中转页未返回图片地址');
        }
        const declaration = /@header:([\s\S]*)$/i.exec(rule.ruleBookContent ?? '')?.[1];
        const headers = { ...defaultHeaders, ...(rule.noPicReffer ? {} : { Referer: pageContext.url }) };
        if (declaration) Object.assign(headers, new Function('host', 'thisPage', `return (${declaration})`)(baseOrigin, pageContext.url));
        pages.push({
          index: pages.length,
          imageUrl: absolute(image, imageBase),
          headers,
        });
      }
      const next = value(rule.ruleContentUrlNext, context);
      if (!next) break;
      context = await request(absolute(next, context.url), context.page + 1, context.query, context);
    }
    return pages;
  }

  return {
    baseUrl: website,
    getPopular(page) {
      const first = String(rule.ruleFindUrl ?? "").split(/\n|\\n/)[0];
      const template = first.includes("::")
        ? first.slice(first.indexOf("::") + 2)
        : rule.ruleSearchUrl;
      return listing(template, "", page, true);
    },
    search: (query, page) => listing(rule.ruleSearchUrl, query, page),
    getMangaDetails,
    getChapters,
    getPages,
    imageHeaders: () => imageHeaders,
  };
}
