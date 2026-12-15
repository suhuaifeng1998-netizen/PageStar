/* MATANE_LICENSE_START
This extension adapts KaobeiManhua.kt and Dto.kt from Keiyoushi extensions-source.
Reference commit 5244cf4934b6e6ef3e6213440c3e1e12d8c94c1e.
https://github.com/keiyoushi/extensions-source/tree/5244cf4934b6e6ef3e6213440c3e1e12d8c94c1e/src/zh/kaobeimanhua
Distributed under the Apache License, Version 2.0.
The Matane adaptation includes current API headers, group pagination and desktop-page image decoding.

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

MATANE_LICENSE_END */
// Adapted from Keiyoushi KaobeiManhua.kt and Dto.kt under Apache-2.0.
// Reference commit 5244cf4934b6e6ef3e6213440c3e1e12d8c94c1e.
(() => {
  const apiRoot = 'https://api.copy4000.com/api/v3';
  const domains = ['https://www.copy4000.com', 'https://www.copy5000.com', 'https://www.mangacopy.com', 'https://www.copy20.com', 'https://www.copymanga.fun'];
  const webVersion = '2026.10.16';

  function website() {
    const value = prefs.get('website');
    return domains.includes(value) ? value : domains[0];
  }

  async function api(path, parameters = []) {
    const query = parameters.map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(value)}`).join('&');
    const { body } = await http.get(`${apiRoot}/${path}${query ? '?' + query : ''}`, {
      responseType: 'json',
      headers: { platform: '1', version: webVersion, Referer: `${website()}/` },
    });
    if (body?.code !== 200) throw new Error(body?.message || '拷贝漫画接口未返回有效数据');
    return typeof body.results === 'string' ? JSON.parse(body.results) : body.results;
  }

  function summary(comic) {
    return { url: comic.path_word, title: comic.name, thumbnailUrl: comic.cover };
  }

  async function listing(page, query) {
    const offset = (page - 1) * 30;
    const parameters = [['limit', 30], ['offset', offset]];
    const path = query ? 'search/comic' : 'comics';
    if (query) parameters.push(['platform', '1'], ['q', query.trim()], ['q_type', '']);
    else parameters.push(['ordering', '-popular']);
    const result = await api(path, parameters);
    if (!Array.isArray(result.list) || typeof result.total !== 'number') throw new Error('拷贝漫画检索分页字段已变化');
    return { items: result.list.map(summary), hasNextPage: offset + result.list.length < result.total };
  }

  function comic(pathWord) {
    return api(`comic2/${encodeURIComponent(pathWord)}`, [['platform', '1']]);
  }

  async function getMangaDetails(manga) {
    const result = await comic(manga.url);
    const entry = result.comic;
    if (!entry?.name) throw new Error('拷贝漫画未返回作品详情');
    return {
      ...summary(entry),
      url: manga.url,
      thumbnailUrl: entry.cover?.replace(/\.\d+x\d+\.\w+$/, ''),
      author: (entry.author ?? []).map(author => author.name).join(', '),
      description: entry.brief,
      genres: [...(entry.theme ?? []), ...(entry.females ?? []), ...(entry.males ?? [])].map(tag => tag.name),
      status: entry.status?.value === 0 ? 'ongoing' : entry.status?.value === 1 ? 'completed' : 'unknown',
    };
  }

  async function getChapters(manga) {
    const details = await comic(manga.url);
    const chapters = [];
    for (const group of Object.values(details.groups ?? {})) {
      const entries = [];
      while (true) {
        const result = await api(`comic/${encodeURIComponent(manga.url)}/group/${encodeURIComponent(group.path_word)}/chapters`, [['limit', 500], ['offset', entries.length]]);
        if (!Array.isArray(result.list) || typeof result.total !== 'number') throw new Error('拷贝漫画目录分页字段已变化');
        entries.push(...result.list);
        if (!result.list.length || entries.length >= result.total) break;
      }
      for (const entry of entries.reverse()) {
        if (!entry.uuid || !entry.name) continue;
        const uploadedAt = entry.datetime_created ? Date.parse(`${entry.datetime_created.slice(0, 10)}T00:00:00+08:00`) : NaN;
        const match = /(?:第\s*|Ch(?:apter)?\.?\s*)(\d+(?:\.\d+)?)/i.exec(entry.name) ?? /^(\d+(?:\.\d+)?)\s*[话話章回卷]/.exec(entry.name);
        chapters.push({
          url: `${entry.comic_path_word || manga.url}/${entry.uuid}`,
          name: group.path_word === 'default' ? entry.name : `${group.name}：${entry.name}`,
          number: match ? Number(match[1]) : undefined,
          uploadedAt: Number.isFinite(uploadedAt) ? uploadedAt : undefined,
        });
      }
    }
    return [...new Map(chapters.map(chapter => [chapter.url, chapter])).values()];
  }

  function chapterUrl(chapter) {
    const parts = chapter.url.split('/');
    if (parts.length !== 2) throw new Error('无效的拷贝漫画章节标识');
    return `${website()}/comic/${encodeURIComponent(parts[0])}/chapter/${encodeURIComponent(parts[1])}`;
  }

  async function getPages(chapter) {
    const url = chapterUrl(chapter);
    const { body } = await http.get(url, { headers: { Referer: `${website()}/` } });
    const key = /var\s+cct\s*=\s*'([^']*)'/.exec(body)?.[1];
    const encrypted = /var\s+contentKey\s*=\s*'([^']*)'/.exec(body)?.[1];
    if (!key || !encrypted) throw new Error('拷贝漫画桌面页未返回图片数据，请确认该章节在原站可访问');
    const ciphertext = encrypted.slice(16);
    if (!/^(?:[0-9a-f]{2})+$/i.test(ciphertext)) throw new Error('拷贝漫画图片数据格式已变化');
    const bytes = Uint8Array.from(ciphertext.match(/../g), value => parseInt(value, 16));
    const decoded = crypto.aesDecrypt(bytes, key, { mode: 'cbc', iv: encrypted.slice(0, 16), padding: true });
    const images = JSON.parse(utf8.decode(Array.from(decoded)));
    if (!Array.isArray(images) || !images.length) throw new Error('拷贝漫画未返回章节图片');
    return images.map((image, index) => ({ index, imageUrl: image.url, headers: { Referer: url } }));
  }

  globalThis.__extension = {
    preferences: () => [{ type: 'select', key: 'website', label: '网页镜像', description: '使用维护中的镜像读取桌面章节，修改后刷新作品或章节。', options: domains.map(value => ({ value, label: value })), default: domains[0] }],
    createSource() {
      return {
        get baseUrl() { return website(); },
        getPopular: page => listing(page),
        search: (query, page) => listing(page, query),
        getMangaDetails,
        getChapters,
        getPages,
        imageHeaders: () => ({ Referer: `${website()}/` }),
        getWebUrl: item => 'name' in item ? chapterUrl(item) : `${website()}/comic/${encodeURIComponent(item.url)}`,
        resolveUrl(url) {
          const host = /^https?:\/\/([^/]+)/i.exec(url)?.[1]?.replace(/^www\./, '');
          if (!domains.some(domain => domain.endsWith(`www.${host}`))) return null;
          const pathWord = /\/(?:comic|h5\/details\/comic|h5\/comicContent)\/([^/?#]+)/.exec(url)?.[1];
          return pathWord ? { url: decodeURIComponent(pathWord), title: '拷贝漫画' } : null;
        },
      };
    },
  };
})();
