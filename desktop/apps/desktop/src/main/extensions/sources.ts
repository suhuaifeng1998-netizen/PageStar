import type { Chapter, FilterState, ImageFetchResult, MangaSummary, Page } from '@matane/extension-sdk';
import { excludedSource } from './source-policy';
import { createHash } from 'node:crypto';
import {
  LOCAL_SOURCE_ID,
  type BrowseResult,
  type MangaInfo,
  type MangaReadability,
  type SourceCapabilities,
  type SourceEntry,
} from '@manga-reader/shared';
import { mainT } from '../i18n';
import { AppError, toAppErrorData } from '@manga-reader/shared/errors';
import type { BrowseCache } from '../browse/cache';
import type { ChaptersRepository } from '../db/repositories/chapters';
import type { ExtensionsRepository, SourceRow } from '../db/repositories/extensions';
import type { MangaRepository } from '../db/repositories/manga';
import type { ExtensionService } from './service';
import { validate } from './validate';
import type { DownloadStore } from '../downloads/store';
import { createLimiter } from '@manga-reader/shared/limit';

/** docs/BRAINSTORM.md §6.5; some sites' image URLs live only minutes, so the reader re-fetches on 403 (1d). */
export const PAGE_LIST_TTL_MS = 60 * 60_000;

export type BrowseKind = 'popular' | 'latest' | 'search';

export interface SourceServiceDeps {
  language?: () => string;
  extensions: ExtensionService;
  extensionsRepo: ExtensionsRepository;
  manga: MangaRepository;
  chapters: ChaptersRepository;
  /** Page lists of downloaded chapters (no network needed). */
  downloads?: Pick<DownloadStore, 'pages'>;
  /** Adult sources can be browsed (Settings → Browse & extensions). */
  showNsfw?: () => boolean;
  /** Remembers the first page of Popular and Latest between runs (ADR 0040). */
  browseCache?: BrowseCache;
  /** Logs a failure that is not worth failing a request for. */
  log?: (message: string) => void;
  now?: () => number;
}

/** The listing worth remembering: page 1 of Popular or Latest. Searches and later pages are not. */
function listingKey(input: { sourceId: string; kind: BrowseKind; page: number }): string | null {
  return input.kind === 'search' || input.page !== 1 ? null : `${input.sourceId}|${input.kind}`;
}

/** Source-level operations: talk to the sandbox, validate the answer, sync it into SQLite. */
export class SourceService {
  private readonly infoCache = new Map<string, SourceCapabilities>();
  private readonly headersCache = new Map<string, Record<string, string>>();
  private cacheVersion = 0;
  private readonly probeLimit = createLimiter(3);
  private readonly probeHosts = new Map<string, ReturnType<typeof createLimiter>>();
  private readonly probeCache = new Map<number, { version: number; result: MangaReadability }>();

  constructor(private readonly deps: SourceServiceDeps) {}

  private now(): number {
    return this.deps.now?.() ?? Date.now();
  }

  list(): SourceEntry[] {
    const extensionRows = new Map(this.deps.extensionsRepo.list().map((row) => [row.id, row]));
    return this.deps.extensionsRepo
      .listSources()
      .filter((row) => !excludedSource(row.id))
      .map((row) => ({
        id: row.id,
        extensionId: row.extensionId,
        key: row.key,
        name: row.id === LOCAL_SOURCE_ID ? mainT(this.deps.language?.() ?? 'en', 'local.name') : row.name,
        lang: row.lang,
        nsfw: this.isNsfw(row.extensionId, extensionRows.get(row.extensionId)?.nsfw),
        pinned: row.pinned,
        lastUsedAt: row.lastUsedAt,
        installed:
          this.deps.extensions.isInstalled(row.extensionId) &&
          (this.deps.extensions.get(row.extensionId)?.manifest?.sources.some((s) => s.key === row.key) ?? false),
        hasIcon: (this.deps.extensions.get(row.extensionId)?.iconPath ?? null) !== null,
        validation: this.deps.extensions
          .get(row.extensionId)
          ?.manifest?.sources.find((source) => source.key === row.key)?.validation,
      }));
  }

  /** Stable across restarts; a mirror/quality preference must not reuse old decoded page bytes. */
  imageNamespace(sourceId: string): string {
    // Downloads and their measured variants must remain readable after an extension is removed.
    const extensionId = this.deps.extensionsRepo.getSource(sourceId)?.extensionId ?? sourceId.split('/')[0]!;
    const preferences = Object.entries(this.deps.extensionsRepo.getPrefs(extensionId)).sort(([a], [b]) =>
      a.localeCompare(b),
    );
    return preferences.length ? createHash('sha256').update(JSON.stringify(preferences)).digest('hex') : '';
  }

  private isNsfw(extensionId: string, stored?: boolean): boolean {
    return this.deps.extensions.get(extensionId)?.manifest?.nsfw ?? stored ?? false;
  }

  /** Adult sources are not browsed or searched while they are hidden (docs/BRAINSTORM.md §6.6). */
  private assertVisible(extensionId: string): void {
    if (this.deps.showNsfw && !this.deps.showNsfw() && this.isNsfw(extensionId)) {
      throw new AppError('nsfw_hidden', 'Adult sources are hidden; turn them on in Settings → Browse & extensions');
    }
  }

  /** Forget cached `__info` after a reload (capabilities may change). */
  clearCache(extensionId?: string): void {
    this.cacheVersion++;
    this.probeCache.clear();
    for (const key of this.infoCache.keys()) {
      if (!extensionId || key.startsWith(`${extensionId}/`)) this.infoCache.delete(key);
    }
    for (const key of this.headersCache.keys()) {
      if (!extensionId || key.startsWith(`${extensionId}/`)) this.headersCache.delete(key);
    }
  }

  async info(sourceId: string, signal?: AbortSignal): Promise<SourceCapabilities> {
    const cached = this.infoCache.get(sourceId);
    if (cached) return cached;
    const cacheVersion = this.cacheVersion;
    const source = this.source(sourceId);
    const info = await this.deps.extensions.call(
      source.extensionId,
      source.key,
      '__info',
      [],
      signal,
      validate.capabilities,
    );
    if (cacheVersion === this.cacheVersion) this.infoCache.set(sourceId, info);
    return info;
  }

  async filters(sourceId: string, signal?: AbortSignal) {
    this.assertVisible(this.source(sourceId).extensionId);
    const { capabilities } = await this.info(sourceId, signal);
    if (!capabilities.includes('getFilters')) return [];
    const source = this.source(sourceId);
    return this.deps.extensions.call(source.extensionId, source.key, 'getFilters', [], signal, validate.filters);
  }

  async browse(
    input: { sourceId: string; kind: BrowseKind; page: number; query?: string; filters?: FilterState },
    signal?: AbortSignal,
  ): Promise<BrowseResult> {
    const source = this.source(input.sourceId);
    this.assertVisible(source.extensionId);
    const [method, args]: [string, unknown[]] =
      input.kind === 'popular'
        ? ['getPopular', [input.page]]
        : input.kind === 'latest'
          ? ['getLatest', [input.page]]
          : ['search', [input.query ?? '', input.page, input.filters ?? {}]];
    const page = await this.deps.extensions.call(
      source.extensionId,
      source.key,
      method,
      args,
      signal,
      validate.mangaPage,
    );
    const items = this.deps.manga.upsertSummaries(source.id, page.items, this.now());
    this.deps.extensionsRepo.touchSource(source.id, this.now());
    const key = listingKey(input);
    if (key && this.deps.browseCache) {
      this.deps.browseCache
        .put(
          key,
          items.map((item) => item.mangaId),
          page.hasNextPage,
        )
        .catch((error: unknown) => this.deps.log?.(`could not remember the listing ${key}: ${String(error)}`));
    }
    return { items, hasNextPage: page.hasNextPage };
  }

  /**
   * The first page of Popular or Latest as it was last seen, rebuilt from the rows (so titles, covers and
   * `inLibrary` are current), or null when nothing is remembered. The renderer shows it while the real request runs.
   */
  async cachedBrowse(input: { sourceId: string; kind: BrowseKind; page: number }): Promise<BrowseResult | null> {
    const source = this.source(input.sourceId);
    this.assertVisible(source.extensionId);
    const key = listingKey(input);
    if (!key || !this.deps.browseCache) return null;
    const cached = await this.deps.browseCache.get(key);
    if (!cached) return null;
    const items = this.deps.manga.browseItems(cached.ids);
    return items.length > 0 ? { items, hasNextPage: cached.hasNextPage } : null;
  }

  /** Asks each installed source that supports it to recognise a pasted web URL. */
  async resolveUrl(url: string, signal?: AbortSignal): Promise<{ sourceId: string; mangaId: number } | null> {
    for (const entry of this.list()) {
      if (!entry.installed || (entry.nsfw && this.deps.showNsfw && !this.deps.showNsfw())) continue;
      const { capabilities } = await this.info(entry.id, signal).catch(() => ({ capabilities: [] as string[] }));
      if (!capabilities.includes('resolveUrl')) continue;
      const summary = await this.deps.extensions.call(
        entry.extensionId,
        entry.key,
        'resolveUrl',
        [url],
        signal,
        validate.summaryOrNull,
      );
      if (summary) return { sourceId: entry.id, mangaId: this.deps.manga.ensure(entry.id, summary, this.now()) };
    }
    return null;
  }

  /** Whether this source restores its images with `transformImage` (docs/BRAINSTORM.md §5.6). */
  async hasImageTransform(sourceId: string): Promise<boolean> {
    return (await this.info(sourceId)).capabilities.includes('transformImage');
  }

  /** How to restore a fetched page image: checked instructions from the extension. */
  async transformImage(sourceId: string, page: Page, bytes: Uint8Array, signal?: AbortSignal) {
    const source = this.source(sourceId);
    const raw = await this.deps.extensions.transformImage(source.extensionId, source.key, page, bytes, signal);
    return validate.imageTransform(raw);
  }

  /** Extra request headers for this source's images (e.g. Referer, or the site's own User-Agent). */
  async imageHeaders(sourceId: string): Promise<Record<string, string>> {
    const cached = this.headersCache.get(sourceId);
    if (cached) return cached;
    const cacheVersion = this.cacheVersion;
    const { capabilities } = await this.info(sourceId);
    let headers: Record<string, string> = {};
    if (capabilities.includes('imageHeaders')) {
      const source = this.source(sourceId);
      headers = await this.deps.extensions.call(
        source.extensionId,
        source.key,
        'imageHeaders',
        [],
        undefined,
        validate.headers,
      );
    }
    if (cacheVersion === this.cacheVersion) this.headersCache.set(sourceId, headers);
    return headers;
  }

  /** Fire-and-forget `reportImage` (some image networks ask for one per image). Never blocks images. */
  reportImage(sourceId: string, result: ImageFetchResult): void {
    const capabilities = this.infoCache.get(sourceId)?.capabilities;
    if (!capabilities?.includes('reportImage')) return;
    const source = this.deps.extensionsRepo.getSource(sourceId);
    if (!source) return;
    void this.deps.extensions.call(source.extensionId, source.key, 'reportImage', [result]).catch(() => undefined);
  }

  /** "Open in browser" target: the extension's `getWebUrl`, else `baseUrl + url`. */
  async webUrl(mangaId: number): Promise<string> {
    const row = this.mangaRow(mangaId);
    const source = this.source(row.sourceId);
    const { baseUrl, capabilities } = await this.info(row.sourceId);
    if (!capabilities.includes('getWebUrl') && !/^https?:\/\//.test(baseUrl)) {
      throw new AppError('not_found', 'This source has no web page');
    }
    const url = capabilities.includes('getWebUrl')
      ? await this.deps.extensions.call(source.extensionId, source.key, 'getWebUrl', [
          { url: row.url, title: row.title },
        ])
      : new URL(row.url, baseUrl).toString();
    if (typeof url !== 'string' || !/^https?:\/\//.test(url)) {
      throw new AppError('parse', 'Extension returned an invalid web URL');
    }
    return url;
  }

  setPinned(sourceId: string, pinned: boolean): void {
    this.deps.extensionsRepo.setSourcePinned(sourceId, pinned);
  }

  getManga(mangaId: number): MangaInfo {
    this.mangaRow(mangaId);
    return this.deps.manga.info(mangaId)!;
  }

  /** A read-only check: never sync probe chapters, metadata, history, or page lists. */
  async probeReadability(
    mangaId: number,
    verifyImage: (sourceId: string, page: Page, signal?: AbortSignal, chapterUrl?: string) => Promise<void>,
    signal?: AbortSignal,
  ): Promise<MangaReadability> {
    signal?.throwIfAborted();
    const cached = this.probeCache.get(mangaId);
    const ttl = cached?.result.state === 'readable' ? 5 * 60_000 : 30_000;
    if (cached && cached.version === this.cacheVersion && this.now() - cached.result.checkedAt < ttl)
      return cached.result;
    const version = this.cacheVersion;
    const probeRow = this.mangaRow(mangaId);
    const info = await this.info(probeRow.sourceId, signal);
    let host = probeRow.sourceId;
    try {
      host = new URL(info.baseUrl).hostname || host;
    } catch {
      /* Native sources have no HTTP origin. */
    }
    let hostLimit = this.probeHosts.get(host);
    if (!hostLimit) {
      hostLimit = createLimiter(1);
      this.probeHosts.set(host, hostLimit);
    }
    return hostLimit(
      () =>
        this.probeLimit(async () => {
          signal?.throwIfAborted();
          const row = this.mangaRow(mangaId);
          const source = this.source(row.sourceId);
          this.assertVisible(source.extensionId);
          const call = <T>(method: string, args: unknown[], parse: (value: unknown) => T) =>
            this.deps.extensions.call(source.extensionId, source.key, method, args, signal, parse);
          let result: MangaReadability;
          try {
            const details = await call('getMangaDetails', [{ url: row.url, title: row.title }], validate.mangaDetails);
            const chapters = await call('getChapters', [{ ...details, url: row.url }], validate.chapters);
            if (!chapters.length) {
              result = {
                state: 'empty',
                reason: 'The source returned no chapters',
                checkedAt: this.now(),
                chapterCount: 0,
              };
            } else {
              let verified = false;
              let lastError: unknown;
              // Paid recent chapters must not hide an older free chapter. Sample both ends and the middle.
              const unlocked = chapters.filter(
                (chapter) => !/🔒|locked|付费|付費|收费|收費|\bVIP\b/i.test(chapter.name),
              );
              const pool = unlocked.length ? unlocked : chapters;
              const samples = [
                ...new Map(
                  [pool[0]!, pool[pool.length - 1]!, pool[Math.floor((pool.length - 1) / 2)]!].map((chapter) => [
                    chapter.url,
                    chapter,
                  ]),
                ).values(),
              ];
              for (const chapter of samples) {
                signal?.throwIfAborted();
                try {
                  const pages = await call('getPages', [chapter], validate.pages);
                  if (!pages.length) continue;
                  await verifyImage(row.sourceId, pages[0]!, signal, chapter.url);
                  verified = true;
                  break;
                } catch (error) {
                  signal?.throwIfAborted();
                  const priority = (value: unknown) => {
                    const code = toAppErrorData(value).code;
                    return code === 'removed'
                      ? 3
                      : ['login_required', 'verification_required', 'cloudflare'].includes(code)
                        ? 2
                        : 1;
                  };
                  if (!lastError || priority(error) > priority(lastError)) lastError = error;
                }
              }
              if (!verified && lastError) throw lastError;
              result = {
                state: verified ? 'readable' : 'empty',
                reason: verified ? '' : 'The source returned no readable pages',
                checkedAt: this.now(),
                chapterCount: chapters.length,
              };
            }
          } catch (error) {
            signal?.throwIfAborted();
            if (toAppErrorData(error).code === 'cancelled') throw error;
            result = this.readabilityFailure(error);
          }
          signal?.throwIfAborted();
          // Reloads/preferences invalidate in-flight checks as well as cached checks.
          if (version !== this.cacheVersion) throw new AppError('cancelled', 'Source configuration changed');
          this.deps.manga.setReadability(mangaId, result);
          this.probeCache.set(mangaId, { version, result });
          return result;
        }, signal),
      signal,
    );
  }

  private readabilityFailure(error: unknown): MangaReadability {
    const { code, message } = toAppErrorData(error);
    const state =
      code === 'removed'
        ? 'removed'
        : code === 'login_required'
          ? 'login'
          : code === 'cloudflare' || code === 'verification_required'
            ? 'verification'
            : 'temporary';
    return { state, reason: message, checkedAt: this.now() };
  }

  /** Fetches details and chapters, then syncs both into the DB. */
  /**
   * Fetches details and chapters and syncs them. With `metadata: false` (update checks with
   * metadata updates off) the stored details stay as they are; the source still needs them to list
   * chapters.
   */
  async refreshManga(
    mangaId: number,
    signal?: AbortSignal,
    options: { metadata?: boolean } = {},
  ): Promise<{ manga: MangaInfo; newChapterIds: number[] }> {
    this.probeCache.delete(mangaId);
    const row = this.mangaRow(mangaId);
    const source = this.source(row.sourceId);
    const summary: MangaSummary = { url: row.url, title: row.title, thumbnailUrl: row.thumbnailUrl ?? undefined };
    const call = <T>(method: string, args: unknown[], parse: (value: unknown) => T) =>
      this.deps.extensions.call(source.extensionId, source.key, method, args, signal, parse);

    let details;
    let chapters;
    try {
      details = await call('getMangaDetails', [summary], validate.mangaDetails);
      chapters = await call('getChapters', [{ ...details, url: row.url }], validate.chapters);
    } catch (error) {
      if (!signal?.aborted && toAppErrorData(error).code !== 'cancelled') {
        this.deps.manga.setReadability(mangaId, this.readabilityFailure(error));
      }
      throw error;
    }
    if (!chapters.length) {
      this.deps.manga.setReadability(mangaId, {
        state: 'empty',
        reason: 'The source returned no chapters',
        checkedAt: this.now(),
        chapterCount: 0,
      });
      throw new AppError('parse', 'The source returned no chapters');
    }
    // Extensions identify manga by url; never let details move a row to another url.
    const detailsForChapters = { ...details, url: row.url };

    if (options.metadata === false) this.deps.manga.touchChecked(mangaId, this.now());
    else this.deps.manga.updateDetails(mangaId, detailsForChapters, this.now());
    const sync = this.deps.chapters.sync(mangaId, chapters, this.now());
    return { manga: this.deps.manga.info(mangaId)!, newChapterIds: sync.added };
  }

  /**
   * Page list of a chapter: the download first, then a fresh cache, then the source. When the source
   * is unreachable a stale copy is used, so chapters whose images are cached still open offline.
   */
  async pages(chapterId: number, signal?: AbortSignal): Promise<{ pages: Page[]; fromCache: boolean }> {
    const downloaded = await this.deps.downloads?.pages(chapterId);
    if (downloaded && downloaded.length > 0) return { pages: downloaded, fromCache: true };
    const cached = this.deps.chapters.getCachedPages(chapterId, PAGE_LIST_TTL_MS, this.now());
    if (cached) return { pages: cached, fromCache: true };
    try {
      return { pages: await this.fetchPages(chapterId, signal), fromCache: false };
    } catch (error) {
      const stale = this.deps.chapters.getCachedPages(chapterId, Number.POSITIVE_INFINITY, this.now());
      if (stale && !(error instanceof AppError && error.code === 'cancelled')) return { pages: stale, fromCache: true };
      throw error;
    }
  }

  /** Always asks the source (e.g. image URLs expired); refreshes the cache. */
  async fetchPages(chapterId: number, signal?: AbortSignal): Promise<Page[]> {
    const chapter = this.deps.chapters.get(chapterId);
    if (!chapter) throw new AppError('not_found', `Chapter ${chapterId} not found`);
    const manga = this.mangaRow(chapter.mangaId);
    const source = this.source(manga.sourceId);
    const arg: Chapter = {
      url: chapter.url,
      name: chapter.name,
      number: chapter.number ?? undefined,
      scanlator: chapter.scanlator ?? undefined,
      uploadedAt: chapter.uploadedAt ?? undefined,
    };
    const pages = await this.deps.extensions.call(
      source.extensionId,
      source.key,
      'getPages',
      [arg],
      signal,
      validate.pages,
    );
    this.deps.chapters.cachePages(chapterId, pages, this.now());
    return pages;
  }

  /** Image URL of a page: its own `imageUrl`, else the extension's `getImageUrl`. */
  async imageUrl(sourceId: string, page: Page, signal?: AbortSignal): Promise<string> {
    signal?.throwIfAborted();
    if (page.imageUrl) return page.imageUrl;
    const source = this.source(sourceId);
    const { capabilities } = await this.info(sourceId, signal);
    if (!capabilities.includes('getImageUrl')) {
      throw new AppError('parse', `Page ${page.index} has no image URL and the source has no getImageUrl`);
    }
    const url = await this.deps.extensions.call(source.extensionId, source.key, 'getImageUrl', [page], signal);
    if (typeof url !== 'string' || !/^https?:\/\//.test(url)) {
      throw new AppError('parse', 'Extension returned an invalid image URL');
    }
    return url;
  }

  source(sourceId: string): SourceRow {
    const row = this.deps.extensionsRepo.getSource(sourceId);
    if (!row) throw new AppError('not_installed', `Source ${sourceId} is unknown`);
    if (!this.deps.extensions.isInstalled(row.extensionId)) {
      throw new AppError('not_installed', `The extension for ${sourceId} is not installed`);
    }
    return row;
  }

  private mangaRow(mangaId: number) {
    const row = this.deps.manga.get(mangaId);
    if (!row) throw new AppError('not_found', `Manga ${mangaId} not found`);
    return row;
  }
}
