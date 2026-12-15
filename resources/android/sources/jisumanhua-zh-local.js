(() => {
  // shared/availability.js
  function availabilityError(message) {
    const value = String(message || "").replace(/\s+/g, " ").trim();
    const commentOnly = /评论|評論|留言|弹幕|彈幕/.test(value) && !/阅读|閱讀|章节|章節|正文/.test(value);
    const name = /(?:停止|终止|不再提供).{0,12}(?:在线|線上|在线漫画|線上漫畫)?阅读|停止.{0,12}閱[讀览]|(?:作品|漫画|漫畫|章节|章節)(?:已经|已經|已)(?:下架|移除)|(?:因|由于|由於).{0,10}(?:版权|版權).{0,20}(?:下架|删除|刪除|停止|移除)/.test(value) ? "ContentRemovedError" : !commentOnly && /(?:请先|請先|必须|必須|需要|请|請).{0,5}(?:登录|登陆|登入).{0,12}(?:阅读|閱讀|查看|继续|繼續|访问|訪問)/.test(value) ? "LoginRequiredError" : /(?:请|請|需要|完成).{0,10}(?:验证码|驗證碼|人机验证|人機驗證)|(?:captcha|human verification) required/i.test(value) ? "VerificationRequiredError" : null;
    return name ? Object.assign(new Error(value.slice(0, 300)), { name }) : null;
  }
  function assertDocumentAvailable(root, body, { fallback = false } = {}) {
    const notice = root.selectFirst(".warning-bar, .error-message, #error-message, .reader-error, .chapter-warning, .content-removed");
    const error = availabilityError(notice?.text());
    if (error) throw error;
    if (root.selectFirst("#code-div")) throw Object.assign(new Error("\u7F51\u7AD9\u8981\u6C42\u5B8C\u6210\u9A8C\u8BC1\u7801\u540E\u91CD\u8BD5"), { name: "VerificationRequiredError" });
    if (!fallback) return;
    const text = String(body || "").replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, " ").replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, " ").replace(/<[^>]+>/g, " ").replace(/\s+/g, " ").trim();
    if (text.length > 500) return;
    const gate = availabilityError(text);
    if (gate) throw gate;
  }

  // shared/js-data.js
  function readJsData(input, prefixOnly = false, variables = /* @__PURE__ */ Object.create(null)) {
    let index = 0;
    const skip = () => {
      while (/\s/.test(input[index] || "") && index < input.length) index++;
    };
    function value() {
      skip();
      const token = input[index];
      if (token === '"' || token === "'") {
        index++;
        let result2 = "";
        while (index < input.length) {
          let character = input[index++];
          if (character === token) return result2;
          if (character !== "\\") {
            result2 += character;
            continue;
          }
          character = input[index++];
          const escape = { n: "\n", r: "\r", t: "	", b: "\b", f: "\f", v: "\v", "0": "\0" };
          if (character === "x" || character === "u") {
            const size = character === "x" ? 2 : 4;
            const digits = input.slice(index, index + size);
            if (!new RegExp("^[0-9a-fA-F]{" + size + "}$").test(digits)) throw new Error("\u65E0\u6548\u7684\u5B57\u7B26\u4E32\u8F6C\u4E49");
            result2 += String.fromCharCode(parseInt(digits, 16));
            index += size;
          } else if (character === "\n") {
          } else if (character === "\r") {
            if (input[index] === "\n") index++;
          } else result2 += escape[character] ?? character;
        }
        throw new Error("\u5B57\u7B26\u4E32\u672A\u7ED3\u675F");
      }
      if (token === "[") {
        index++;
        const array = [];
        skip();
        while (input[index] !== "]") {
          if (array.length >= 1e4) throw new Error("\u6570\u636E\u6570\u7EC4\u8FC7\u5927");
          array.push(expression());
          skip();
          if (input[index] === ",") {
            index++;
            skip();
          } else if (input[index] !== "]") throw new Error("\u6570\u7EC4\u6570\u636E\u683C\u5F0F\u4E0D\u6B63\u786E");
        }
        index++;
        return array;
      }
      if (token === "(") {
        index++;
        const result2 = expression();
        skip();
        if (input[index++] !== ")") throw new Error("\u6570\u636E\u62EC\u53F7\u672A\u7ED3\u675F");
        return result2;
      }
      const number = /^-?\d+(?:\.\d+)?/.exec(input.slice(index));
      if (number) {
        index += number[0].length;
        return Number(number[0]);
      }
      const identifier = /^[A-Za-z_$][\w$]*/.exec(input.slice(index));
      if (identifier && Object.prototype.hasOwnProperty.call(variables, identifier[0])) {
        index += identifier[0].length;
        return variables[identifier[0]];
      }
      throw new Error("\u4EC5\u5141\u8BB8\u5B57\u7B26\u4E32\u3001\u6570\u5B57\u548C\u6570\u7EC4\u6570\u636E");
    }
    function expression() {
      let result2 = value();
      skip();
      while (input[index] === "+") {
        index++;
        const right = value();
        if (Array.isArray(result2) || Array.isArray(right)) throw new Error("\u4E0D\u652F\u6301\u6570\u7EC4\u8FD0\u7B97");
        result2 = typeof result2 === "string" || typeof right === "string" ? String(result2) + String(right) : result2 + right;
        skip();
      }
      return result2;
    }
    const result = expression();
    skip();
    if (prefixOnly) return { value: result, length: index };
    if (index !== input.length) throw new Error("\u6570\u636E\u5305\u542B\u4E0D\u53D7\u652F\u6301\u7684\u8868\u8FBE\u5F0F");
    return result;
  }
  function unpackData(input) {
    let script = input.trim();
    for (let depth = 0; depth < 5 && /eval\s*\(\s*function\s*\(p\s*,a\s*,c\s*,k/.test(script); depth++) {
      const candidates = [...script.matchAll(/}\s*\(\s*(?=["'])/g)];
      const opening = candidates.at(-1);
      if (!opening) throw new Error("\u65E0\u6CD5\u8BC6\u522B\u56FE\u7247\u6253\u5305\u6570\u636E");
      let rest = script.slice(opening.index + opening[0].length);
      const take = () => {
        const parsed = readJsData(rest, true);
        rest = rest.slice(parsed.length);
        return parsed.value;
      };
      const comma = () => {
        if (!/^\s*,/.test(rest)) throw new Error("\u6253\u5305\u6570\u636E\u53C2\u6570\u65E0\u6548");
        rest = rest.replace(/^\s*,\s*/, "");
      };
      const payload = take();
      comma();
      const radix = take();
      comma();
      const count = take();
      comma();
      const words = take();
      if (typeof payload !== "string" || typeof words !== "string" || !Number.isInteger(radix) || radix < 2 || radix > 62 || !Number.isInteger(count) || count < 0 || count > 1e5) throw new Error("\u4E0D\u652F\u6301\u7684\u6253\u5305\u6570\u636E\u683C\u5F0F");
      if (!/^\.split\(\s*['"]\|['"]\s*\)/.test(rest)) throw new Error("\u56FE\u7247\u8BCD\u5178\u683C\u5F0F\u65E0\u6548");
      const dictionary = words.split("|"), alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
      script = payload.replace(/\b[0-9a-zA-Z]+\b/g, (token) => {
        let number = 0;
        for (const character of token) {
          const digit = alphabet.indexOf(character);
          if (digit < 0 || digit >= radix) return token;
          number = number * radix + digit;
          if (number >= count) return token;
        }
        return dictionary[number] || token;
      });
    }
    return script;
  }
  function imageUrlsData(script) {
    const variables = /* @__PURE__ */ Object.create(null);
    const declarations = [...script.matchAll(/\b(?:var|let|const)\s+([A-Za-z_$][\w$]*)\s*=\s*/g)];
    for (let pass = 0; pass < 3; pass++) for (const declaration of declarations) {
      const rest = script.slice(declaration.index + declaration[0].length);
      try {
        const result = readJsData(rest, true, variables);
        if (/^[;,)]/.test(rest.slice(result.length).trim())) variables[declaration[1]] = result.value;
      } catch {
      }
    }
    const prefix = variables.pix, paths = variables.pvalue;
    if (typeof prefix !== "string" || !Array.isArray(paths) || !paths.every((path) => typeof path === "string")) throw new Error("\u56FE\u7247\u5217\u8868\u6570\u636E\u683C\u5F0F\u5DF2\u53D8\u5316");
    const suffix = /\bpix\s*\+\s*pvalue\s*\[\s*i\s*\]\s*\+\s*([^;}]+)/.exec(script)?.[1];
    return paths.map((path, index) => {
      const query = suffix ? readJsData(suffix.trim(), false, { ...variables, i: index }) : "";
      if (typeof query !== "string") throw new Error("\u56FE\u7247\u7B7E\u540D\u6570\u636E\u683C\u5F0F\u65E0\u6548");
      return (/^https?:/.test(path) ? path : prefix + path) + query;
    });
  }

  // shared/dm5.js
  function createDm5Source(website) {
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
          thumbnailUrl: tile.selectFirst("img")?.absUrl("src") ?? cover
        });
      }
      return {
        items,
        hasNextPage: root.selectFirst(".page-pagination a:contains(>)") !== null
      };
    }
    function literal(script, variable) {
      const value = script.match(
        new RegExp(
          `\\b${variable}\\s*=\\s*("(?:\\\\.|[^"\\\\])*"|'(?:\\\\.|[^'\\\\])*'|-?\\d+)`
        )
      )?.[1];
      if (value === void 0)
        throw new Error(`\u7AE0\u8282\u7F3A\u5C11 ${variable}\uFF0C\u8BF7\u5728\u7F51\u7AD9\u786E\u8BA4\u8BBF\u95EE\u6743\u9650\u540E\u91CD\u8BD5`);
      return readJsData(value);
    }
    async function getMangaDetails(manga) {
      const { root, body } = await document(manga.url);
      const details = root.selectFirst(".banner_detail_form");
      if (!details) {
        assertDocumentAvailable(root, body, { fallback: true });
        throw new Error("\u7F51\u7AD9\u7684\u4F5C\u54C1\u8BE6\u60C5\u7ED3\u6784\u5DF2\u53D8\u5316");
      }
      return {
        url: manga.url,
        title: details.selectFirst("p.title")?.text().trim().replace(/\s*\d+(?:\.\d+)?分\s*$/, "") || manga.title,
        thumbnailUrl: details.selectFirst("img")?.absUrl("src"),
        author: details.selectFirst("p.subtitle > a")?.text(),
        description: details.selectFirst("p.content")?.text(),
        genres: details.select("p.tip a").map((link) => link.text()).filter(Boolean),
        status: details.text().includes("\u5DF2\u5B8C\u7ED3") ? "completed" : details.text().includes("\u8FDE\u8F7D\u4E2D") ? "ongoing" : "unknown"
      };
    }
    async function getChapters(manga) {
      const { root, body } = await document(manga.url);
      const warning = root.selectFirst(".warning-bar")?.text().trim();
      if (warning) throw new Error(warning);
      const container = root.selectFirst("#chapterlistload");
      if (!container) {
        assertDocumentAvailable(root, body, { fallback: true });
        throw new Error("\u672A\u8FD4\u56DE\u7AE0\u8282\u76EE\u5F55\uFF0C\u8BF7\u6253\u5F00\u539F\u7F51\u7AD9\u786E\u8BA4\u767B\u5F55\u72B6\u6001\u6216\u9A8C\u8BC1\u8981\u6C42");
      }
      const titles = root.select(".detail-list-title > a.block").map((link) => link.text().split("\uFF08")[0]);
      const chapters = [];
      const groups = container.select("ul");
      for (let group = 0; group < groups.length; group++) {
        for (const link of groups[group].select("li > a")) {
          const url = link.attr("href")?.replace(/^https?:\/\/[^/]+/, "");
          const name = link.selectFirst("p.title")?.text().trim() || link.text().trim();
          if (!url || !name) continue;
          const number = name.match(
            /(?:第\s*)?(\d+(?:\.\d+)?)\s*[话話回卷]/
          )?.[1];
          const locked = link.selectFirst(".detail-lock, .view-lock") !== null;
          chapters.push({
            url,
            name: locked ? `\u{1F512} ${name}` : name,
            number: number ? Number(number) : void 0,
            scanlator: titles[group]
          });
        }
      }
      if (root.selectFirst(".detail-list-title a.order")?.text() === "\u6B63\u5E8F")
        chapters.reverse();
      return [
        ...new Map(chapters.map((chapter) => [chapter.url, chapter])).values()
      ];
    }
    async function getPages(chapter) {
      const { root, body } = await document(chapter.url);
      const chapterUrl = `${website}${chapter.url}`;
      const pageHeaders = { ...headers, Referer: chapterUrl };
      const direct = root.select("#barChapter > img.load-src").map((image) => image.absUrl("data-src")).filter(Boolean);
      if (direct.length)
        return direct.map((imageUrl, index) => ({
          index,
          imageUrl,
          headers: pageHeaders
        }));
      const count = Number(literal(body, "DM5_IMAGE_COUNT"));
      const cid = literal(body, "DM5_CID");
      const mid = literal(body, "DM5_MID");
      const date = literal(body, "DM5_VIEWSIGN_DT");
      const signature = literal(body, "DM5_VIEWSIGN");
      if (!Number.isInteger(count) || count < 1 || count > 1e3)
        throw new Error("\u7F51\u7AD9\u8FD4\u56DE\u7684\u7AE0\u8282\u56FE\u7247\u6570\u91CF\u65E0\u6548");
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
          _sign: signature
        };
        const query = Object.entries(pairs).map(([key, value]) => `${key}=${encodeURIComponent(value)}`).join("&");
        return {
          index,
          url: `${chapterUrl.replace(/\/$/, "")}/chapterfun.ashx?${query}`,
          headers: pageHeaders
        };
      });
    }
    async function getImageUrl(page) {
      const { body } = await http.get(page.url, {
        headers: page.headers ?? headers
      });
      const urls = imageUrlsData(unpackData(body));
      if (!urls[0]) throw new Error("\u7F51\u7AD9\u8FD4\u56DE\u7684\u56FE\u7247\u5217\u8868\u4E3A\u7A7A");
      return urls[0];
    }
    return {
      baseUrl: website,
      getPopular: (page) => list(`/manhua-list-p${page}/`, "ul.mh-list > li > .mh-item"),
      search: (query, page) => list(
        `/search?title=${encodeURIComponent(query)}&language=1&page=${page}`,
        "ul.mh-list > li, .banner_detail_form"
      ),
      getMangaDetails,
      getChapters,
      getPages,
      getImageUrl,
      imageHeaders: () => headers
    };
  }

  // jisumanhua-zh/src/index.js
  globalThis.__extension = { createSource: () => createDm5Source("https://www.1kkk.com") };
})();
