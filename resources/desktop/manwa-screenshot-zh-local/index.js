/*
Adapted from Keiyoushi extensions-source src/zh/manwa, Apache-2.0.
Reference commit: 5244cf4934b6e6ef3e6213440c3e1e12d8c94c1e.
Original author attribution and license are preserved in LICENSE.
The Matane adapter is a separate implementation of the site's documented public HTML selectors and image format.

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

  // shared/html-source.js
  var pcUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Safari/537.36";
  function absolute(path, base) {
    if (/^https?:\/\//.test(path)) return path;
    if (path.startsWith("//")) return "https:" + path;
    const origin = /^https?:\/\/[^/]+/.exec(base)?.[0];
    return path.startsWith("/") ? origin + path : base.replace(/[^/]*$/, "") + path;
  }

  // manwa-screenshot-zh/src/index.js
  var entries = { main: "https://manwauc.cc", backup: "https://manwaue.cc", ai: "https://manwa.me" };
  function createManwaSource(baseUrl) {
    let activeBase = baseUrl;
    const headers = { "User-Agent": pcUA };
    async function document(path) {
      for (const mirror of [activeBase, ...Object.values(entries).filter((value) => value !== activeBase)]) {
        const url = absolute(local(path), `${mirror}/`);
        const response = await http.get(url, { headers: { ...headers, Referer: `${mirror}/` } });
        const root = html.load(response.body, { baseUrl: response.url || url });
        assertDocumentAvailable(root, response.body);
        const title = root.selectFirst("title")?.text().trim() || "";
        const canonical = root.selectFirst('link[rel="canonical"]')?.attr("href") || "";
        const identity = /^https:\/\/manwa\.me(?:\/|$)/i.test(canonical) && (title.includes("\u6F2B\u86D9") || root.selectFirst("#cp_img"));
        if (!identity || /^Google$/i.test(title)) continue;
        activeBase = mirror;
        return { root, body: response.body, url: response.url || url };
      }
      throw Object.assign(new Error("\u5DF2\u786E\u8BA4\u7684\u6F2B\u86D9\u955C\u50CF\u5165\u53E3\u5F53\u524D\u5747\u672A\u8FD4\u56DE\u6F2B\u753B\u9875\u9762\uFF0C\u8BF7\u7A0D\u540E\u91CD\u8BD5\u6216\u67E5\u770B\u5B98\u65B9\u8D70\u5931\u9875"), { name: "NotFoundError" });
    }
    const image = (element) => element?.attr("data-original") || element?.attr("data-src") || element?.attr("src");
    const local = (value) => String(value || "").replace(/^https?:\/\/[^/]+/, "");
    function cards(root, selector, titleSelector) {
      return [...new Map(root.select(selector).map((row) => {
        const link = row.attr("href") ? row : row.selectFirst('a[href^="/book/"]');
        const title = (titleSelector ? row.selectFirst(titleSelector)?.text() : link?.attr("title"))?.trim();
        const cover = image(row.selectFirst("img"));
        return { url: local(link?.attr("href")), title, thumbnailUrl: cover ? absolute(cover, `${activeBase}/`) : void 0 };
      }).filter((item) => item.title && /^\/book\/\d+/.test(item.url)).map((item) => [item.url, item])).values()];
    }
    return {
      baseUrl,
      async getPopular(page) {
        if (page > 1) return { items: [], hasNextPage: false };
        const { root, body } = await document("/rank");
        const items = cards(root, "#rankList_2 > a");
        if (!items.length) {
          assertDocumentAvailable(root, body, { fallback: true });
          throw new Error("\u6F2B\u86D9\u6392\u884C\u699C\u7ED3\u6784\u53D1\u751F\u53D8\u5316\uFF0C\u672A\u53D6\u5F97\u4F5C\u54C1");
        }
        return { items, hasNextPage: false };
      },
      async search(query, page) {
        const { root, body } = await document(`/search?keyword=${encodeURIComponent(query)}${page > 1 ? `&page=${page}` : ""}`);
        const items = cards(root, "ul.book-list > li", ".book-list-info-title");
        if (!items.length) assertDocumentAvailable(root, body, { fallback: true });
        return { items, hasNextPage: Boolean(root.select("ul.pagination2 > li").some((item) => item.text().trim() === "\u4E0B\u4E00\u9875")) };
      },
      async getMangaDetails(manga) {
        const { root, body } = await document(manga.url);
        const title = root.selectFirst(".detail-main-info-title")?.text().trim();
        if (!title) {
          assertDocumentAvailable(root, body, { fallback: true });
          throw new Error("\u6F2B\u86D9\u672A\u8FD4\u56DE\u4F5C\u54C1\u8BE6\u60C5");
        }
        const cover = image(root.selectFirst(".detail-main-cover img"));
        const state = root.select("p.detail-main-info-author").map((item) => item.text()).join(" ");
        return {
          url: manga.url,
          title,
          thumbnailUrl: cover ? absolute(cover, activeBase + "/") : manga.thumbnailUrl,
          author: root.select("p.detail-main-info-author span.detail-main-info-value a").map((item) => item.text()).join("\u3001"),
          description: root.selectFirst("#detail .detail-desc")?.text().trim(),
          genres: root.select(".detail-main-info-class .info-tag").map((item) => item.text().trim()),
          status: /已完结/.test(state) ? "completed" : /连载中/.test(state) ? "ongoing" : "unknown"
        };
      },
      async getChapters(manga) {
        const { root, body } = await document(manga.url);
        const chapters = root.select("ul#detail-list-select > li > a").map((link) => {
          const name = link.text().trim();
          return { url: local(link.attr("href")), name, number: Number(/(?:第\s*)?(\d+(?:\.\d+)?)\s*[话話回章卷]/.exec(name)?.[1]) || void 0 };
        }).filter((chapter) => /^\/chapter\/\d+/.test(chapter.url) && chapter.name).reverse();
        if (!chapters.length) {
          assertDocumentAvailable(root, body, { fallback: true });
          throw new Error("\u6F2B\u86D9\u6CA1\u6709\u63D0\u4F9B\u53EF\u8BFB\u53D6\u7684\u7AE0\u8282\u76EE\u5F55");
        }
        return [...new Map(chapters.map((chapter) => [chapter.url, chapter])).values()];
      },
      async getPages(chapter) {
        const { root, body, url } = await document(chapter.url);
        const pages = root.select("#cp_img .img-content img[data-r-src]").map((img, index) => ({ index, imageUrl: absolute(img.attr("data-r-src"), url), headers: { Referer: url } }));
        if (!pages.length) {
          assertDocumentAvailable(root, body, { fallback: true });
          throw new Error("\u6F2B\u86D9\u672A\u63D0\u4F9B\u5F53\u524D\u7AE0\u8282\u56FE\u7247\uFF0C\u8BF7\u786E\u8BA4\u767B\u5F55\u6216\u7AE0\u8282\u6743\u9650");
        }
        return pages;
      },
      imageHeaders: () => ({ ...headers, Referer: `${activeBase}/` }),
      getWebUrl: (manga) => absolute(manga?.url || "/", `${activeBase}/`),
      transformImage(page, bytes) {
        if (!/[?&]v=20220724(?:&|$)/.test(page.imageUrl || "")) return {};
        const key = "my2ecret782ecret";
        return { bytes: crypto.aesDecrypt(bytes, key, { mode: "cbc", iv: key, padding: false }) };
      }
    };
  }
  globalThis.__extension = { createSource(info) {
    if (!entries[info.key]) throw new Error("\u672A\u77E5\u6F2B\u86D9\u5165\u53E3");
    return createManwaSource(entries[info.key]);
  } };
})();
