/*
Bilibili Manga request and image parsing adapted from Keiyoushi extensions-source
Commit: 5244cf4934b6e6ef3e6213440c3e1e12d8c94c1e
src/zh/bilibilimanga, Apache-2.0.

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
  // bilibili-zh/src/sign.js
  var hashAlphabet = Array.from("0123456789abcdef", (c) => "br5NH9CxpvJzmEt3OqoF7jgWMIZ2UnASfc8K6XaLYylT1eVBGh4sdQkDwRP0ui"[c.charCodeAt(0) % 62]);
  var rotate = (v, n) => v << n | v >>> 32 - n;
  var choose = (s, x, y) => s & x | ~s & y;
  function hash(value) {
    const bytes = typeof value === "string" ? utf8.encode(value) : value;
    const data = new Uint8Array((Math.floor((bytes.length + 9) / 64) + 1) * 64);
    data.set(bytes);
    data[bytes.length] = 128;
    const view = new DataView(data.buffer);
    view.setUint32(data.length - 8, bytes.length * 8, true);
    let a = 3735928559 | 0, b = 305419896, c = 2882400001 | 0, d = 4276996862 | 0;
    for (let offset = 0; offset < data.length; offset += 4) {
      const word = view.getInt32(offset, true);
      const t1 = choose(b, a, d) + c + word | 0;
      const t2 = word + b + (t1 ^ a ^ d) | 0;
      const t3 = a + word + choose(t2, t1, d) | 0;
      d = rotate(word + d + (t2 ^ t1 ^ t3) | 0, 11);
      a = rotate(t3, 3);
      c = rotate(t1, 5);
      b = rotate(t2, 7);
    }
    let out = "";
    for (const word of [c, b, a, d]) for (let shift = 28; shift >= 0; shift -= 4) out += hashAlphabet[word >>> shift & 15];
    return out;
  }
  function maskBody(body, alphabet) {
    const bytes = utf8.encode(body), s = Array.from({ length: 256 }, (_, i2) => i2);
    const padding = (3 - bytes.length % 3) % 3;
    let j = 0;
    for (let i2 = 0; i2 < 256; i2++) {
      j = j + [1, 3, 7][i2 % 3] + s[i2] & 255;
      const value = s[j];
      s[j] = s[i2];
      s[i2] = value ^ i2;
    }
    const data = new Uint8Array(bytes.length + padding);
    let i = 0;
    j = 0;
    for (let n = 0; n < bytes.length; n++) {
      i = i + 1 & 255;
      j = j + s[i] & 255;
      [s[i], s[j]] = [s[j], s[i]];
      data[n] = bytes[n] ^ s[s[i] + s[j] + 1 & 255];
    }
    let out = "";
    for (let n = 0; n < data.length; n += 3) {
      const group = data[n] << 16 | data[n + 1] << 8 | data[n + 2];
      for (let shift = 18; shift >= 0; shift -= 6) out += alphabet[group >>> shift & 63];
    }
    return out + "=".repeat(padding);
  }
  function sign(body, ts = Date.now()) {
    const q = hash("a810devicepcnov27platformweb" + ts.toString(16));
    const b = hash(body + Math.floor(ts / 128).toString(2));
    const m = hash(maskBody(body, ts % 2 === 0 ? "UalVqQk8T7+5oJxC6MzIniWDrc3XERGN/wdLyp90mf2tHuvsgeSjZbBF1KAOPhY4" : "zI3XZb8T7+5opF1KJxUaBqQk90mf6MlVCEceSjAOPhY42RGN/wdLytHuvsgniWDr"));
    const byte = (n) => Math.floor(ts / 2 ** n) & 255;
    const code = (s, n) => s.charCodeAt(n);
    const seed = [1, byte(23), 0, 0, 0, 2, code(b, 11), 0, 0, 5, 0, 0, byte(24), 7, byte(15), 7, 2, code(m, 19), code(q, 23), byte(8), 1, 1, 0, 6, 5, 0, 4, code(b, 7), byte(31)];
    const out = (hash([...seed, code(q, 7), code(b, 29)]).slice(0, 24) + hash([...seed, code(m, 31)]).slice(0, 24)).split("");
    const hex = ts.toString(16).padStart(11, "0");
    [41, 37, 23, 29, 13, 19, 5, 47, 7, 11, 17].forEach((position, i) => out[position] = hex[i]);
    return out.join("");
  }
  function fingerprint(ua2) {
    const data = JSON.stringify({ bilibili_0: 1, bilibili_16: "Error|at g|at encodeM2Sync|at Object.generate", bilibili_17: [ua2, "zh-CN,zh,en", "x1920y1080c24p24", "8", "8", "Google Inc.", "Win32", "#", "#", "Asia/Shanghai", "false", "false", "#", "1920x980", "false", "#", "#", "2", "0", "0", "0"].join("|"), bilibili_18: "C.de.1|C.ga.1|C.pa.1|C.ca.1|H.cm.1|H.tb.1|H.tL.1|H.tn.1|H.gt.1|O.tp.1|O.tb.1|O.cm.1|O.gt.1|O.de.1|O.ga.1|O.pa.1|O.ca.1|W.rs.1|W.gr.1|W.gn.1|W2.rs.1|W2.gr.1|W2.gn.1|U.cL.1|U.rL.1|w.Bb.1|H.ss.1|H.sg.1", bilibili_19: "r|v" });
    const alphabet = "ZBCDe0WGH1IJ9Kl3MNo2PQRstuVF+/=XY5Aab4cdEfghij6kLmnOpq7rSTU8vwxyz";
    return Array.from(base64.encode(data), (c) => c === "=" ? "z" : alphabet["ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".indexOf(c)]).join("");
  }

  // bilibili-zh/src/image.js
  function decryptImage(bytes, url, privateKey) {
    const cpxText = /[?&]cpx=([^&]+)/.exec(url)?.[1];
    if (!cpxText) return bytes;
    const cpx = base64.decodeBytes(decodeURIComponent(cpxText));
    const ts = parseInt(/[?&]ts=([^&]+)/.exec(url)?.[1], 16);
    const length = bytes.length - 70;
    if (length <= 69 || !Number.isSafeInteger(ts)) throw new Error("\u54D4\u54E9\u6F2B\u753B\u56FE\u7247\u6570\u636E\u4E0D\u5B8C\u6574");
    const modes = { 3: ["ctr", 25, 25600], 6: ["cbc", 33, 21520], 7: ["ctr", 25, 25600], 8: ["ctr", 31, 25600] };
    const mode = modes[bytes[0]];
    if (!mode) throw new Error("\u54D4\u54E9\u6F2B\u753B\u56FE\u7247\u7F16\u7801\u5DF2\u53D8\u5316");
    const positions = /* @__PURE__ */ new Set();
    let state = ts - length - 69 >>> 0;
    while (positions.size < 69) {
      state = Math.imul(state, 1664525) + 1013904223 >>> 0;
      positions.add(Math.floor(state / 4294967296 * length));
    }
    const markers = [...positions].sort((a, b) => a - b);
    const serverKey = Uint8Array.from(markers.slice(4, 69), (p) => bytes[1 + p]);
    const shared = base64.decodeBytes(crypto.p256SharedSecret(privateKey, base64.encodeBytes(serverKey)));
    const image = new Uint8Array(length);
    let start = 0, offset = 0;
    for (const position of markers) {
      image.set(bytes.subarray(1 + start, 1 + position), offset);
      offset += position - start;
      start = position + 1;
    }
    image.set(bytes.subarray(1 + start), offset);
    const headSize = Math.min(mode[2], length);
    const head = crypto.aesDecrypt(image.subarray(0, headSize), shared, { mode: mode[0], iv: cpx.subarray(mode[1], mode[1] + 16) });
    const result = new Uint8Array(head.length + length - headSize);
    result.set(head);
    result.set(image.subarray(headSize), head.length);
    return result;
  }

  // bilibili-zh/src/cookies.js
  function requestCookies(identity2, provided) {
    const cookies = /* @__PURE__ */ new Map([["buvid3", identity2.b_3], ["buvid4", identity2.b_4 || ""]]);
    if (typeof provided === "string") for (const pair of provided.split(";")) {
      const equals = pair.indexOf("=");
      if (equals < 1) continue;
      const key = pair.slice(0, equals).trim(), value = pair.slice(equals + 1).trim();
      if (key && value) cookies.set(key, value);
    }
    return { header: [...cookies].map(([key, value]) => key + "=" + value).join("; "), buvid3: cookies.get("buvid3") };
  }

  // bilibili-zh/src/index.js
  var baseUrl = "https://manga.bilibili.com";
  var ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Safari/537.36";
  var identityPromise;
  var keyPromise;
  function identity() {
    return identityPromise ?? (identityPromise = (async () => {
      let info = await storage.get("buvid");
      if (!info) {
        const response = await http.get("https://api.bilibili.com/x/frontend/finger/spi", { responseType: "json", headers: { "User-Agent": ua, Referer: baseUrl + "/", "Accept-Language": "zh-CN,zh,en" } });
        info = response.body.data;
        if (!info?.b_3) throw new Error("\u65E0\u6CD5\u83B7\u53D6\u54D4\u54E9\u6F2B\u753B\u8BBE\u5907\u4F1A\u8BDD");
        await storage.set("buvid", info);
      }
      return info;
    })().catch((error) => {
      identityPromise = void 0;
      throw error;
    }));
  }
  function keys() {
    return keyPromise ?? (keyPromise = (async () => {
      let pair = await storage.get("image-key-p256");
      if (!pair) {
        pair = crypto.p256KeyPair();
        await storage.set("image-key-p256", pair);
      }
      return pair;
    })());
  }
  async function api(method, data, from = "/", id) {
    const info = await identity(), body = JSON.stringify(data);
    const cookies = requestCookies(info, prefs.get("cookie"));
    const headers = { "User-Agent": ua, "Content-Type": "application/json", "Accept-Language": "zh-CN,zh,en", Referer: baseUrl + from, Cookie: cookies.header };
    if (id !== void 0) headers["x-bili-data-sn"] = "1E74C20E5720FBF3BB351965D7A9DFC1";
    const response = await http.post(`${baseUrl}/twirp/comic.v1.Comic/${method}?device=pc&platform=web${id === void 0 ? "" : "&ultra_sign=" + sign(body)}&nov=27&a=810`, body, { responseType: "json", headers });
    const value = response.body;
    if (value.code !== 0) throw new Error(`\u54D4\u54E9\u6F2B\u753B\uFF1A${value.msg || value.message || "\u9519\u8BEF " + value.code}`);
    if (!value.bytesData) return value.data;
    const key = [...utf8.encode(cookies.buvid3).filter((_, i) => i % 2 === 0).slice(0, 18), ...utf8.encode("web"), ...utf8.encode(String(id)).slice(-3)];
    while (key.length < 24) key.push(61);
    return JSON.parse(utf8.decode(crypto.aesDecrypt(base64.decodeBytes(value.bytesData), key, { mode: "cbc", iv: key.slice(0, 16) })));
  }
  var summary = (entry) => ({ url: "/detail/mc" + (entry.id || entry.season_id), title: entry.real_title || html.load(entry.title).text(), thumbnailUrl: entry.vertical_cover + "@450w.webp" });
  var comicId = (url) => Number(/mc(\d+)/.exec(url)?.[1]);
  globalThis.__extension = { preferences: () => [{ type: "text", key: "cookie", label: "\u767B\u5F55 Cookie\uFF08\u53EF\u9009\uFF09", description: "\u4EC5\u5728\u8BFB\u53D6\u672C\u4EBA\u5DF2\u8D2D\u7AE0\u8282\u65F6\u586B\u5199\u6765\u6E90\u7F51\u7AD9\u7684\u767B\u5F55 Cookie\uFF1B\u4FDD\u5B58\u5728\u6B64\u6269\u5C55\u7684\u672C\u673A\u8BBE\u7F6E\u4E2D\u3002", default: "" }], createSource: () => ({
    baseUrl,
    async getPopular(page) {
      const items = await api("ClassPage", { style_id: -1, area_id: -1, is_finish: -1, order: 0, special_tag: 0, page_num: page, page_size: 15, is_free: -1, m2: fingerprint(ua) }, "/classify", "-1");
      return { items: items.map(summary), hasNextPage: items.length > 0 };
    },
    async search(query, page) {
      const data = await api("Search", { key_word: query, page_num: page, page_size: 15 }, "/search?keyword=" + encodeURIComponent(query));
      return { items: data.list.map(summary), hasNextPage: page * 15 < data.total_num };
    },
    async getMangaDetails(manga) {
      const id = comicId(manga.url), data = await api("ComicDetail", { comic_id: id }, "/detail/mc" + id, String(id));
      return { ...summary(data), author: data.author_name?.join("\u3001"), description: data.introduction, status: data.is_finish === 1 ? "completed" : "ongoing", genres: data.styles };
    },
    async getChapters(manga) {
      const id = comicId(manga.url), data = await api("ComicDetail", { comic_id: id }, "/detail/mc" + id, String(id));
      return data.ep_list.map((ep) => ({ url: `/mc${id}/${ep.id}`, name: (ep.is_locked && !ep.is_in_free ? "\u{1F512} " : "") + ep.short_title + " " + ep.title, number: Number(ep.short_title) || void 0, uploadedAt: Date.parse(ep.pub_time.replace(" ", "T") + "+08:00") || void 0 }));
    },
    async getPages(chapter) {
      const ep = Number(chapter.url.split("/").at(-1));
      const data = await api("GetImageIndex", { ep_id: ep, m2: fingerprint(ua) }, chapter.url, String(ep));
      if (!data.images?.length) throw new Error("\u54D4\u54E9\u6F2B\u753B\u6CA1\u6709\u63D0\u4F9B\u56FE\u7247\uFF0C\u8BF7\u786E\u8BA4\u767B\u5F55\u548C\u8D2D\u4E70\u6743\u9650");
      return data.images.map((image, index) => ({ index, url: chapter.url + "#" + encodeURIComponent(image.path) }));
    },
    async getImageUrl(page) {
      const [chapter, path] = page.url.split("#");
      const urls = JSON.stringify([decodeURIComponent(path) + "@1100w.avif"]);
      const pair = await keys();
      const tokens = await api("ImageToken", { urls, m1: pair.publicKey }, chapter, urls);
      const token = tokens[0];
      if (!token?.complete_url && !token?.url) throw new Error("\u54D4\u54E9\u6F2B\u753B\u672A\u63D0\u4F9B\u56FE\u7247\u4EE4\u724C");
      const url = token.complete_url || token.url + (token.url.includes("?") ? "&" : "?") + "token=" + encodeURIComponent(token.token);
      return url + (url.includes("?") ? "&" : "?") + "code=DanmakuInfo";
    },
    async transformImage(page, bytes) {
      return { bytes: decryptImage(bytes, page.imageUrl || "", (await keys()).privateKey) };
    },
    imageHeaders: () => ({ "User-Agent": ua, Referer: baseUrl + "/" })
  }) };
})();
