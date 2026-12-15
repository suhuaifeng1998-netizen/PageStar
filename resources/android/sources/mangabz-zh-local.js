/*
Mangabz and X漫画 parsing adapted from Keiyoushi src/zh/mangabz (Mangabz.kt and MangabzTheme.kt), Apache-2.0.
Reference revision 5244cf4934b6e6ef3e6213440c3e1e12d8c94c1e.

                                 Apache License
                           Version 2.0, January 2004
                        http://www.apache.org/licenses/

   TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

   1. Definitions.

      "License" shall mean the terms and conditions for use, reproduction,
      and distribution as defined by Sections 1 through 9 of this document.

      "Licensor" shall mean the copyright owner or entity authorized by
      the copyright owner that is granting the License.

      "Legal Entity" shall mean the union of the acting entity and all
      other entities that control, are controlled by, or are under common
      control with that entity. For the purposes of this definition,
      "control" means (i) the power, direct or indirect, to cause the
      direction or management of such entity, whether by contract or
      otherwise, or (ii) ownership of fifty percent (50%) or more of the
      outstanding shares, or (iii) beneficial ownership of such entity.

      "You" (or "Your") shall mean an individual or Legal Entity
      exercising permissions granted by this License.

      "Source" form shall mean the preferred form for making modifications,
      including but not limited to software source code, documentation
      source, and configuration files.

      "Object" form shall mean any form resulting from mechanical
      transformation or translation of a Source form, including but
      not limited to compiled object code, generated documentation,
      and conversions to other media types.

      "Work" shall mean the work of authorship, whether in Source or
      Object form, made available under the License, as indicated by a
      copyright notice that is included in or attached to the work
      (an example is provided in the Appendix below).

      "Derivative Works" shall mean any work, whether in Source or Object
      form, that is based on (or derived from) the Work and for which the
      editorial revisions, annotations, elaborations, or other modifications
      represent, as a whole, an original work of authorship. For the purposes
      of this License, Derivative Works shall not include works that remain
      separable from, or merely link (or bind by name) to the interfaces of,
      the Work and Derivative Works thereof.

      "Contribution" shall mean any work of authorship, including
      the original version of the Work and any modifications or additions
      to that Work or Derivative Works thereof, that is intentionally
      submitted to Licensor for inclusion in the Work by the copyright owner
      or by an individual or Legal Entity authorized to submit on behalf of
      the copyright owner. For the purposes of this definition, "submitted"
      means any form of electronic, verbal, or written communication sent
      to the Licensor or its representatives, including but not limited to
      communication on electronic mailing lists, source code control systems,
      and issue tracking systems that are managed by, or on behalf of, the
      Licensor for the purpose of discussing and improving the Work, but
      excluding communication that is conspicuously marked or otherwise
      designated in writing by the copyright owner as "Not a Contribution."

      "Contributor" shall mean Licensor and any individual or Legal Entity
      on behalf of whom a Contribution has been received by Licensor and
      subsequently incorporated within the Work.

   2. Grant of Copyright License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      copyright license to reproduce, prepare Derivative Works of,
      publicly display, publicly perform, sublicense, and distribute the
      Work and such Derivative Works in Source or Object form.

   3. Grant of Patent License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      (except as stated in this section) patent license to make, have made,
      use, offer to sell, sell, import, and otherwise transfer the Work,
      where such license applies only to those patent claims licensable
      by such Contributor that are necessarily infringed by their
      Contribution(s) alone or by combination of their Contribution(s)
      with the Work to which such Contribution(s) was submitted. If You
      institute patent litigation against any entity (including a
      cross-claim or counterclaim in a lawsuit) alleging that the Work
      or a Contribution incorporated within the Work constitutes direct
      or contributory patent infringement, then any patent licenses
      granted to You under this License for that Work shall terminate
      as of the date such litigation is filed.

   4. Redistribution. You may reproduce and distribute copies of the
      Work or Derivative Works thereof in any medium, with or without
      modifications, and in Source or Object form, provided that You
      meet the following conditions:

      (a) You must give any other recipients of the Work or
          Derivative Works a copy of this License; and

      (b) You must cause any modified files to carry prominent notices
          stating that You changed the files; and

      (c) You must retain, in the Source form of any Derivative Works
          that You distribute, all copyright, patent, trademark, and
          attribution notices from the Source form of the Work,
          excluding those notices that do not pertain to any part of
          the Derivative Works; and

      (d) If the Work includes a "NOTICE" text file as part of its
          distribution, then any Derivative Works that You distribute must
          include a readable copy of the attribution notices contained
          within such NOTICE file, excluding those notices that do not
          pertain to any part of the Derivative Works, in at least one
          of the following places: within a NOTICE text file distributed
          as part of the Derivative Works; within the Source form or
          documentation, if provided along with the Derivative Works; or,
          within a display generated by the Derivative Works, if and
          wherever such third-party notices normally appear. The contents
          of the NOTICE file are for informational purposes only and
          do not modify the License. You may add Your own attribution
          notices within Derivative Works that You distribute, alongside
          or as an addendum to the NOTICE text from the Work, provided
          that such additional attribution notices cannot be construed
          as modifying the License.

      You may add Your own copyright statement to Your modifications and
      may provide additional or different license terms and conditions
      for use, reproduction, or distribution of Your modifications, or
      for any such Derivative Works as a whole, provided Your use,
      reproduction, and distribution of the Work otherwise complies with
      the conditions stated in this License.

   5. Submission of Contributions. Unless You explicitly state otherwise,
      any Contribution intentionally submitted for inclusion in the Work
      by You to the Licensor shall be under the terms and conditions of
      this License, without any additional terms or conditions.
      Notwithstanding the above, nothing herein shall supersede or modify
      the terms of any separate license agreement you may have executed
      with Licensor regarding such Contributions.

   6. Trademarks. This License does not grant permission to use the trade
      names, trademarks, service marks, or product names of the Licensor,
      except as required for reasonable and customary use in describing the
      origin of the Work and reproducing the content of the NOTICE file.

   7. Disclaimer of Warranty. Unless required by applicable law or
      agreed to in writing, Licensor provides the Work (and each
      Contributor provides its Contributions) on an "AS IS" BASIS,
      WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
      implied, including, without limitation, any warranties or conditions
      of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A
      PARTICULAR PURPOSE. You are solely responsible for determining the
      appropriateness of using or redistributing the Work and assume any
      risks associated with Your exercise of permissions under this License.

   8. Limitation of Liability. In no event and under no legal theory,
      whether in tort (including negligence), contract, or otherwise,
      unless required by applicable law (such as deliberate and grossly
      negligent acts) or agreed to in writing, shall any Contributor be
      liable to You for damages, including any direct, indirect, special,
      incidental, or consequential damages of any character arising as a
      result of this License or out of the use or inability to use the
      Work (including but not limited to damages for loss of goodwill,
      work stoppage, computer failure or malfunction, or any and all
      other commercial damages or losses), even if such Contributor
      has been advised of the possibility of such damages.

   9. Accepting Warranty or Additional Liability. While redistributing
      the Work or Derivative Works thereof, You may choose to offer,
      and charge a fee for, acceptance of support, warranty, indemnity,
      or other liability obligations and/or rights consistent with this
      License. However, in accepting such obligations, You may act only
      on Your own behalf and on Your sole responsibility, not on behalf
      of any other Contributor, and only if You agree to indemnify,
      defend, and hold each Contributor harmless for any liability
      incurred by, or claims asserted against, such Contributor by reason
      of your accepting any such warranty or additional liability.

   END OF TERMS AND CONDITIONS

   APPENDIX: How to apply the Apache License to your work.

      To apply the Apache License to your work, attach the following
      boilerplate notice, with the fields enclosed by brackets "{}"
      replaced with your own identifying information. (Don't include
      the brackets!)  The text should be enclosed in the appropriate
      comment syntax for the file format. We also recommend that a
      file or class name and description of purpose be included on the
      same "printed page" as the copyright notice for easier
      identification within third-party archives.

   Copyright {yyyy} {name of copyright owner}

   Licensed under the Apache License, Version 2.0 (the "License");
   you may not use this file except in compliance with the License.
   You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License.

*/
(() => {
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

  // shared/html-source.js
  var unpack = unpackData;

  // mangabz-zh/src/index.js
  var imageCache = /* @__PURE__ */ new Map();
  globalThis.__extension = { createSource(info) {
    const website = info.key === "xm" ? "https://www.xmanhua.com" : "https://www.mangabz.com";
    const headers = { Cookie: (info.key === "xm" ? "xmanhua" : "mangabz") + "_lang=2" };
    const relative = (url) => url.replace(/^https?:\/\/[^/]+/, "");
    async function document(path) {
      const url = website + relative(path);
      return html.load((await http.get(url, { headers })).body, { baseUrl: url });
    }
    async function list(path) {
      const root = await document(path);
      const items = root.select(".mh-list > li").map((row) => ({ url: row.selectFirst("a")?.attr("href"), title: row.selectFirst("h2")?.text().trim(), thumbnailUrl: row.selectFirst("img")?.absUrl("src") })).filter((item) => item.url && item.title);
      return { items, hasNextPage: root.select(".page-pagination a").at(-1)?.text().trim() === ">" };
    }
    return {
      baseUrl: website,
      getPopular: (page) => list(`/manga-list-p${page}/`),
      getLatest: (page) => list(`/manga-list-0-0-2-p${page}/`),
      search: (query, page) => list(`/search?title=${encodeURIComponent(query)}&page=${page}`),
      async getMangaDetails(manga) {
        const root = await document(manga.url);
        const title = root.selectFirst(".detail-info-title")?.ownText().trim();
        if (!title) throw new Error("\u6765\u6E90\u6CA1\u6709\u8FD4\u56DE\u4F5C\u54C1\u8BE6\u60C5");
        const text = root.selectFirst(".detail-info-tip")?.text() || "";
        return { ...manga, title, thumbnailUrl: root.selectFirst(".detail-info-cover")?.absUrl("src"), author: root.selectFirst(".detail-info-tip > span > a")?.text(), description: root.selectFirst(".detail-info-content")?.text(), status: /完[结結]/.test(text) ? "completed" : /[连連][载載]/.test(text) ? "ongoing" : "unknown" };
      },
      async getChapters(manga) {
        const root = await document(manga.url);
        return root.select("#chapterlistload > a").map((link) => ({ url: link.attr("href"), name: link.text().trim(), number: Number(/\d+(?:\.\d+)?/.exec(link.ownText())?.[0]) || void 0 })).filter((chapter) => /^\/m\d+\//.test(chapter.url || ""));
      },
      async getPages(chapter) {
        const id = /\/m(\d+)/.exec(chapter.url)?.[1];
        if (!id) throw new Error("\u6765\u6E90\u7AE0\u8282\u5730\u5740\u65E0\u6548");
        let count = Number(/[（(]\s*(\d+)\s*P[）)]/.exec(chapter.name)?.[1]);
        if (!count) {
          const response = await http.get(website + relative(chapter.url), { headers });
          count = Number(/(?:MANGABZ|XMANHUA)_IMAGE_COUNT\s*=\s*(\d+)/.exec(response.body)?.[1]);
        }
        if (!Number.isSafeInteger(count) || count < 1 || count > 5e3) throw new Error("\u6765\u6E90\u672A\u63D0\u4F9B\u6709\u6548\u7684\u7AE0\u8282\u9875\u6570");
        return Array.from({ length: count }, (_, index) => ({ index, url: `${website}/m${id}/chapterimage.ashx?cid=${id}&page=${index + 1}` }));
      },
      async getImageUrl(page) {
        const id = /[?&]cid=(\d+)/.exec(page.url)?.[1];
        const key = website + "/" + id;
        let cache = imageCache.get(key);
        if (cache?.has(page.index)) return cache.get(page.index);
        const response = await http.get(page.url, { headers: { ...headers, Referer: `${website}/m${id}/` } });
        const script = unpack(response.body);
        const urls = imageUrlsData(script);
        if (!urls.length) throw new Error("\u6765\u6E90\u6CA1\u6709\u8FD4\u56DE\u56FE\u7247\u5730\u5740");
        if (!cache) {
          if (imageCache.size >= 20) imageCache.delete(imageCache.keys().next().value);
          cache = /* @__PURE__ */ new Map();
          imageCache.set(key, cache);
        }
        urls.forEach((url, offset) => cache.set(page.index + offset, url));
        return cache.get(page.index);
      },
      imageHeaders: () => ({ Referer: website + "/" })
    };
  } };
})();
