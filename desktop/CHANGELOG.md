# Changelog

All notable changes to Matane. Versions follow [semver](https://semver.org); betas are published as GitHub pre-releases.

## 1.2.0 — 2026-12-15

### 更新

- 支持签名版本检查、校验下载和兼容资源更新。
- Windows 统一使用完整安装程序。

## 1.1.1-ppcat.5 — 2026-12-14

### 翻星 · PageStar

- 换上金色星芒和翻页书签图标，统一初始设置、侧栏、托盘和关于页的名称与配色。
- 沿用旧版的书库、阅读进度、漫画源与下载目录。便携版继续读取启动文件旁的 Matane-data 文件夹。

## 1.1.1-ppcat.4 — 2026-11-27

内置漫画源的分享版本；新增来源以本轮实际验证状态显示。

### 新增来源

- 加入用户指定的漫蛙、漫蛙防走失、漫蛙 AI、漫蛙 TW 和漫蛙漫画入口；搜索、目录与图片的验证结果分别记录。
- 需要站点验证、登录或当前不可连接的入口保留准确状态，不将加载成功视作可以阅读。

### 便携与分享

- 单文件便携版将数据、缓存、日志和默认下载放在启动文件旁的 Matane-data；ZIP 解压版通过 portable-mode 标记使用相同行为。
- 安装版继续使用正常用户数据目录；测试和开发档案优先保持隔离。
- 分享包内置漫画源与默认设置，不打包分享者的书架、阅读记录、账号或 Cookie；附对应源码和许可证。

## 1.1.1-ppcat.3 — 2026-11-27

### 封面与来源顺序

- 修复图片服务器以通用二进制 MIME 返回封面时的识别，按实际图片内容解码和显示，涵盖拷贝漫画封面。
- 来源页、扩展管理和搜索来源选择器统一优先显示有完整阅读验证证据的来源；部分可用、待验证和不可用来源随后显示，保留显式固定入口。
- 跨语言的验证优先级保持一致；最近使用快捷入口不会把未验证来源置于已验证来源之前。

### 规则与验证

- 继续对照原版 APK、规则字段及站点响应审计剩余来源，逐条保留诊断和验证时间。
- 临时网络错误、需要登录或人工验证均不直接判定站点停运；仅有明确证据时才排除失效或已经更换用途的入口。
- 目录验证状态及最终联网抽样以本版本附带的证据记录为准，不代表所有旧来源均恢复可用。

## 1.1.1-ppcat.2 — 2026-11-27

本地中文定制版本，保留书库、阅读进度、漫画偏好和已有下载。

### 阅读与窗口

- 阅读器默认使用单页、从左向右；旧的全局自动模式仅迁移一次，保留手动选择及逐漫画覆盖设置。
- 阅读可在主窗口内进行；独立阅读窗口的宽度可以调整并保存，窄窗口的工具栏和设置也可操作。
- 修复独立阅读路由的页码解析，以及快速修改宽度、模式和方向时的偏好保存。

### 来源与检索

- 全局检索先验证代表章节及实际图片，再显示可读结果；登录、验证码、明确停供和临时失败分别显示原因。
- 限制全局及同域名请求并发，避免单个来源长期占用检索；默认跳过待验证或请求失败的来源，仍可手动加入。
- 移除 MangaDex 内置来源和新检索候选，保留已有书库记录及离线下载；来源目录为 365 项，另有本地文件来源。
- 默认显示成人内容，内容语言不再随中文界面缩窄；补正 X18 移动与 PC 分级，不根据韩漫字样或语言统一判断成人内容。
- 补齐历史规则的状态传递、初始化、分页、图片请求头及中转页解析；当前状态明确区分既有证据和本轮实测。

### 档案与发布

- 已有档案在一次性默认设置迁移前通过 SQLite 备份，后续保留手动选择。
- 开发、测试与正式档案隔离，开发默认下载、日志、崩溃及浏览器缓存留在独立档案中。
- 本轮使用解包应用与校验清单部署，保留原版和上一版回滚；只通知上游更新，避免自动覆盖定制版本。

## 1.1.1-ppcat.1 — 2026-11-26

本地中文定制版本，基于 Matane 1.1.0。

### 漫画源与检索

- 纳入皮皮喵清单中具有检索地址的 366 条来源，排除 24 条没有搜索地址的条目。
- 全局检索默认覆盖已安装且符合内容设置的来源，支持逐来源状态、后续结果、停止与继续，以及章节目录检查。
- 按现行接口改写可访问来源，分别记录客户端抽样可读、部分可用、请求失败与待验证状态。状态不代表所有作品或受限章节均可读。
- 修复图片来源请求头、旧中文编码、偏好变更后的缓存，以及部分来源的图片解码流程。

### 中文与数据

- 增加完整简体中文界面、通知、原生菜单及对话框文字。
- 首次使用现有数据时先生成数据库安全备份，再启用中文与全部来源检索；后续保留自行选择的语言。
- 保留书库、阅读进度、分类和下载；此定制版本仅提示上游应用更新。

## 1.1.0 — 2026-10-12

Smoother motion, right-click menus almost everywhere, a quicker Browse and a clearer view of what downloads use.

### Interface

- **Motion:** dialogs, the confirm dialog, page changes and the sidebar animate in and out, the active tab underline slides, and selection bars animate.
- **Right-click menus:** library cards, rows and category tabs, manga cards and sources in Browse, chapter rows, updates and history entries, the download queue and completed downloads, extensions and repositories. Text fields get a native menu (cut, copy, paste).
- **Toasts** tell you when something was copied, data was cleared or a bulk action failed.
- **Latte theme:** coloured text stays readable.
- **Library:** placeholders while loading now have the shape of the display you chose.
- **Updates:** entries are marked as seen on purpose instead of by opening the page.
- **Language:** the tray, notifications and the Discord status follow your language, and so do repository and install errors.

### Browse

- The last Popular and Latest are shown while the source answers, and a manga is fetched ahead when you hover its card.
- A redesigned filter panel that also sends the filter defaults; the sources you used last are listed first.
- Browse rows nobody kept are dropped after two weeks.
- Covers in Browse time out sooner and retry once. The next page is no longer requested again while the last request failed.
- An adult source's filters are not read while adult content is hidden.

### Downloads, data and network

- A storage card shows what downloads use, the free space and the folder.
- **Settings → Data & storage** can clear the reading history.
- The connection test says why it failed.
- Backups: a relative backup folder is ignored, a clock set back no longer upsets the schedule, and the schedule starts once.

### Extensions

- A developer folder that replaces an installed copy is announced, and installing over one is refused, as are two developer folders for the same extension.
- Installed files that changed after the install are refused.
- A repository index can list the oldest app version an extension needs and its icon hash.

## 1.0.0 — 2026-10-07

The first stable release. It is the 1.0 release candidate with one change: new installs follow stable releases by default.

### What is in 1.0

- **Reading:** a reader for paged manga and webtoons with zoom, colour filters, remappable keys, auto-scroll and per-manga settings; your own CBZ files and folders as a source of their own.
- **Library:** categories, unread counts, automatic update checks with notifications and downloads, history and statistics, a command palette, backup and restore (and import of Mihon backups).
- **Sources:** nothing is built in. You add extension repositories you trust; extensions run in a sandbox and ask before reaching a website. Extension authors get an SDK and ready-made templates for Madara and MangaThemesia sites.
- **Trackers:** AniList, MyAnimeList, Kitsu and MangaUpdates, with two-way sync (what you read elsewhere is marked read here, and the other way around).
- **Yours:** four themes, English and Indonesian, optional proxy and DNS-over-HTTPS, no telemetry; Discord Rich Presence is off unless you turn it on.

### Updates

- New profiles follow the **stable** releases. A profile that chose **beta** (Settings → About → Updates) keeps receiving pre-releases.

## 1.0.0-rc.1 — 2026-10-07

The release candidate for 1.0: on top of the 0.2 beta it adds reading from your own files, more trackers with two-way sync, and templates for extension authors. Please try it and tell us what breaks; 1.0.0 follows once nothing does.

### Reading

- **Local files:** read CBZ files and folders of images from your computer as a source of their own. Pick the folder in Settings → Browse & extensions → Local files; it has one folder per manga, with chapters as `.cbz`/`.zip` files or sub-folders of images, an optional `cover.jpg` and `ComicInfo.xml` details. Add the manga to the library, keep progress and history, and read with the same reader. Matane only reads inside the folder you chose.

### Library and trackers

- **Two-way tracker sync:** chapters you read on a tracker (on your phone, or on its website) are marked read here, a tracker that is behind gets an update, and the status, score and dates you change on its website are taken over. It runs after the app opens and after the library is checked, and with **Sync now** in Settings → Tracking or in a manga's Tracking dialog. Following a tracker can be switched off per tracker and per manga. Nothing read here is sent while incognito, and what a tracker said is never sent back to it.
- **Kitsu and MangaUpdates tracking:** log in with your username and password in Settings → Tracking (the password goes only to that service and is never kept), link manga from their page, and reading is sent the same way. Kitsu rates in halves; MangaUpdates has no dates.
- **MyAnimeList tracking** (in builds that have a MyAnimeList app registration): the same as AniList, with a login that renews itself, whole-number scores, and a title search of at least 3 letters.
- **AniList tracking:** connect AniList in Settings → Tracking (the login happens in your browser), link a manga to its AniList entry from its page (**Tracking**), and the chapters you read are sent for you. Edit status, score, chapters read and dates there too. Nothing waits on the network: updates are queued, sent when AniList can be reached and retried if it is down, and never sent while incognito. Links are in your backups; the login is not.

### Extensions

- **Templates for Madara and MangaThemesia sites:** the new `@matane/extension-templates` package gives extension authors a ready-made source for each theme, and `mr-ext create <id> --template madara|mangathemesia` scaffolds an extension that is one line of configuration. Paths and CSS selectors can be adjusted, or a single method replaced. The templates follow each theme's default markup. See the extension guide.
- **Extension SDK 0.3.0:** `@matane/extension-sdk`, `-runtime`, `-templates` and `-cli` are published together at 0.3.0, the first release of `@matane/extension-templates`. The extension API version is unchanged, so extensions built for 0.2 keep working.

## 0.2.0-beta.1 — 2026-10-04

The second beta: sources now come from extension repositories you add, and most of the polish planned for 1.0 is in. Nothing is built into the app, and no repository is added for you.

### Reading and library

- Pages are measured, cropped and cut in the background: no more jumping strip, optional automatic border cropping, and very tall pages shown in parts (smoother webtoons). Downloads stay untouched.
- Zoom (Ctrl+wheel, Ctrl +/−/0, double-click) and drag around a zoomed page; on touch screens, swipe to turn pages and pinch to zoom.
- Every reader key can be remapped (Settings → Reader → Keyboard shortcuts).
- Colour filters (brightness, contrast, warm tint, grayscale, invert) and a custom background, also per manga; a page number while the bars are hidden; auto-scroll for webtoons.
- Default reading mode and direction per kind of manga (manga, manhwa, manhua, comic).
- Right-click a page to save or copy it.
- Webtoon and vertical modes read on in both directions: scrolling up continues into the previous chapter, and the previous/next chapter keys scroll within the strip instead of reloading the reader. Chapters far from the one on screen are unloaded.
- The manga page takes its colour from the cover.
- A source's manga list has a cover size slider and the same display modes as the library (comfortable grid, compact grid, covers only, list); the choice is remembered.
- Statistics: chapters read, reading time, streaks, favourite genres and sources over 30 days, 12 months or all time.

### Getting around

- Command palette (Ctrl+K): pages, settings, your library, recent chapters and actions.
- A short first-run setup (language, theme, content languages, download folder, sources), which can run again from Settings → About.
- What's new: these notes show once after an update, also offline.
- Discord Rich Presence (off by default; hidden for adult sources and in incognito).

### Network and data

- Settings → Network: DNS-over-HTTPS (Cloudflare, Google, Quad9, AdGuard or your own), HTTP/SOCKS5 proxy, a custom User-Agent, and a connection test. Useful where providers block sites through DNS.
- Backup and restore: one file with your library, progress, history, statistics, repositories, extension settings and app settings; merge or replace; daily automatic backups (the last 7 kept).
- Restore can also import a Mihon/Tachiyomi backup (`.tachibk`): library, categories, read chapters, bookmarks, progress, history and reading time. Each source in the backup is matched to an installed source (by Mihon's source id, else by name) and can be changed or skipped in the dialog (an extension that is not installed yet can be installed from there when a repository has it); manga of skipped sources are reported, not imported. Trackers, repositories and app settings are not imported.

### Diagnostics and packages

- Settings → Advanced: log level, the log and crash report folders (crash reports never leave your computer) and "Copy debug info" for bug reports, without your home folder or tokens.
- Settings → About: how Matane was installed, the open source licenses, and links to the documentation and issue tracker.
- New downloads: Windows portable, deb, rpm and tar.gz. Builds that cannot update themselves tell you when a new version is out.
- Documentation site: [mataneorg.github.io/matane](https://mataneorg.github.io/matane/).

### Extensions

- Matane does not ship with, link to, or add any extension repository by itself. Add one by its URL (Extensions → Repositories); a repository is either signed with a key you chose to trust or unverified.
- Extension repositories: add one by its URL, see what it offers, install, update ("Update all") and uninstall extensions. Every repository index is signed (ed25519), unverified ones are asked about before adding and warned about before installing. Every archive must match the signed SHA-256 before anything is written.
- The install dialog shows the repository's trust, its API version and size. Extensions no longer declare the sites they reach: requests are limited to http(s) and still go through the app, so install only extensions from repositories you trust.
- Uninstalling removes an extension's settings, data and cookies; its manga stay in the library as "source not installed" until it comes back.
- Content languages and adult content: extensions and sources in other languages, and adult ones until you turn them on, are hidden in Extensions, Sources, browse, global search and migration.
- Settings → Browse & extensions: content languages, adult content, updating extensions by themselves, how often repositories are checked, and the repository list.
- A live log per extension (its own lines, every request and failed call), with level filter, copy and clear.
- Sites that scramble or encrypt their images work: extensions describe how to restore a page (`transformImage`, with `crypto.aesDecrypt`), the app rebuilds it; restored pages are cached and downloaded as they are shown.
- Extension updates can change how their links look without breaking the library, progress or downloads (`migrateUrl`).

### For extension authors

- `mr-ext repo keygen | build | verify`: reproducible, signed repositories for static hosting (GitHub Pages).
- `mr-ext test` runs `transformImage` on the first page and writes the restored page to `.mr-ext/`; it also accepts built bundles. `mr-ext create --layout standalone | catalog | workspace`.
- The packages are now `@matane/extension-sdk`, `@matane/extension-runtime` and `@matane/extension-cli`, published on npm.
- Guide for writing extensions and publishing a repository of your own: the [extension guide](https://mataneorg.github.io/matane/extensions/).

### Fixes

- The Library filter menu scrolls instead of running off short windows.

## 0.1.0-beta.1 — 2026-09-27

The first beta: everything from Phases 0–3.

### Reading and library

- A built-in source, in a sandboxed extension system (QuickJS); browse, filters, search, open from a URL.
- Reader: single page, double page, webtoon (continuous across chapters), right-to-left, fit modes, tap zones, keyboard.
- Library with categories, sort and filters, full-text search, multi-select, permanent and custom covers.
- Reading progress and "continue reading", history, incognito mode, chapter bookmarks, per-manga reader settings, hidden and preferred scanlators.
- Global search across sources and migration between sources.

### Downloads

- Download chapters as CBZ (with `ComicInfo.xml`) or folders and read them offline; written atomically, so a half-written chapter never looks finished.
- Downloads page: queue per manga, pause/resume/cancel, drag (or Alt+↑/↓) to reorder, retry, completed and error tabs.
- Download ahead while reading, delete after reading, a total size limit, and moving the download folder with its files.

### Updates

- Library update checker (every 12 hours by default, at start when due, or on demand) with skip rules, three manga at a time.
- Updates page grouped by day, a sidebar badge, grouped desktop notifications, and auto-download of new chapters per category.

### Desktop

- Optional close-to-tray with a tray menu, start at login (optionally hidden), offline mode, activity indicator in the title bar.
- Settings → Data & storage: page cache size and usage, clear caches, open the data and log folders.
- App updates from GitHub releases (AppImage and Windows installer install them; macOS and other builds get a link).
- English and Indonesian.
