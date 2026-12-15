import { compareSourceHealth } from '../../lib/source-order';
import { LOCAL_SOURCE_ID, type SourceEntry } from '@manga-reader/shared';
import { useInfiniteQuery, useQueries, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import {
  ArrowRight,
  Check,
  ChevronDown,
  CircleAlert,
  Loader2,
  ScanSearch,
  Search,
  SlidersHorizontal,
  X,
} from 'lucide-react';
import { Popover } from 'radix-ui';
import { type FormEvent, useCallback, useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { EmptyState } from '../../components/EmptyState';
import { ErrorState } from '../../components/ErrorState';
import { Button } from '../../components/ui/button';
import { Input } from '../../components/ui/input';
import { settingsQuery, useUpdateSettings } from '../../lib/ipc';
import { useContentFilter } from '../../lib/content';
import { defaultSearchSources, mangaReadabilityQuery, sourceSearchPagesQuery } from '../../lib/search';
import { sourcesQuery } from '../../lib/sources';
import { cn } from '../../lib/utils';
import { SourceIcon } from '../browse/SourceIcon';
import { extensionIconUrl } from '../../lib/extensions';
import { SearchMangaCard } from './SearchMangaCard';
import { SourceValidation } from '../browse/SourceValidation';

/**
 * One query across the chosen sources (docs/BRAINSTORM.md §6.2; mockup 06). Each source is its own query,
 * so results appear as they arrive and a slow or failing source never holds up the others.
 */
export function GlobalSearchPage({ query, onQuery }: { query: string; onQuery: (query: string) => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { data: sources = [] } = useQuery(sourcesQuery);
  const { data: settings } = useQuery(settingsQuery);
  const updateSettings = useUpdateSettings();
  const prefs = settings?.globalSearch ?? { sourceIds: null, onlyWithResults: false };
  const savePrefs = (patch: Partial<typeof prefs>) => updateSettings.mutate({ globalSearch: { ...prefs, ...patch } });

  const content = useContentFilter();
  // Adult sources and other languages are never searched while hidden (§6.6).
  const shown = sources.filter((s) => content.visible({ langs: [s.lang], nsfw: s.nsfw }));
  const installed = shown
    .filter((source) => source.installed)
    .filter((source) => source.id !== LOCAL_SOURCE_ID || settings?.local.folder);
  const defaults = defaultSearchSources(installed);
  const hiddenByContent =
    sources.filter((source) => source.installed).length - shown.filter((source) => source.installed).length;
  const unconfiguredLocal =
    shown.some((source) => source.installed && source.id === LOCAL_SOURCE_ID) && !settings?.local.folder;
  const selected = prefs.sourceIds === null ? defaults : installed.filter((s) => prefs.sourceIds!.includes(s.id));
  const [progress, setProgress] = useState<Record<string, { query: string; status: SearchStatus; count: number }>>({});
  const [stoppedQuery, setStoppedQuery] = useState<string | null>(null);
  const stopped = stoppedQuery === query;
  const reportProgress = useCallback((sourceId: string, query: string, status: SearchStatus, count: number) => {
    setProgress((current) => {
      const previous = current[sourceId];
      if (previous?.query === query && previous.status === status && previous.count === count) return current;
      return { ...current, [sourceId]: { query, status, count } };
    });
  }, []);
  const statusOf = (source: SourceEntry) =>
    progress[source.id]?.query === query ? progress[source.id]?.status : 'queued';
  const readableCount = selected.reduce(
    (sum, source) => sum + (progress[source.id]?.query === query ? (progress[source.id]?.count ?? 0) : 0),
    0,
  );
  const done = selected.filter((source) => statusOf(source) === 'success').length;
  const failed = selected.filter((source) => statusOf(source) === 'error').length;
  const queued = selected.filter((source) => statusOf(source) === 'queued').length;
  const searching = selected.length - done - failed - queued;
  const percent = selected.length > 0 ? Math.round(((done + failed) / selected.length) * 100) : 0;
  const cancel = () => {
    setStoppedQuery(query);
    void queryClient.cancelQueries({
      predicate: (entry) =>
        (entry.queryKey[0] === 'globalSearchPages' && entry.queryKey[2] === query) ||
        entry.queryKey[0] === 'mangaReadability',
    });
  };

  if (installed.length === 0) {
    return (
      <EmptyState
        icon={ScanSearch}
        title={t('empty.globalSearch.title')}
        description={t('empty.globalSearch.description')}
      />
    );
  }

  return (
    <div className="flex h-full flex-col">
      <header className="flex flex-col gap-3 border-b px-6 pt-5 pb-4">
        <div className="flex flex-wrap items-center gap-2">
          <SearchBox
            key={query}
            initial={query}
            onSubmit={(value) => {
              setStoppedQuery(null);
              onQuery(value);
            }}
          />
          <SourcePicker
            sources={installed}
            selected={selected}
            isDefault={prefs.sourceIds === null}
            defaultCount={defaults.length}
            onChange={(sourceIds) => savePrefs({ sourceIds })}
          />
          {query && searching + queued > 0 && (
            <Button variant="secondary" onClick={stopped ? () => setStoppedQuery(null) : cancel}>
              {t(stopped ? 'globalSearch.resume' : 'globalSearch.stop')}
            </Button>
          )}
        </div>
        <p className="text-xs text-muted-foreground">
          {t('globalSearch.scope', {
            selected: selected.length,
            installed: sources.filter((source) => source.installed).length,
          })}
          {hiddenByContent > 0 && ` · ${t('globalSearch.hiddenByContent', { count: hiddenByContent })}`}
          {unconfiguredLocal && ` · ${t('globalSearch.unconfiguredLocal')}`}
        </p>
        {query && selected.length > 0 && (
          <div className="flex flex-col gap-1.5" aria-live="polite">
            <div className="flex items-center gap-2 text-xs text-muted-foreground">
              <span className="font-medium text-foreground">
                {t('globalSearch.status', { count: selected.length, done })}
              </span>
              {(searching + queued > 0 || failed > 0) && (
                <span>
                  ·{' '}
                  {stopped ? t('globalSearch.stopped') : t('globalSearch.statusDetail', { searching, queued, failed })}
                </span>
              )}
              <span className="ml-auto">{t('globalSearch.complete', { percent })}</span>
            </div>
            <div
              role="progressbar"
              aria-valuenow={percent}
              aria-valuemin={0}
              aria-valuemax={100}
              aria-label={t('globalSearch.progress')}
              className="h-1 overflow-hidden rounded-full bg-muted"
            >
              <div className="h-full bg-primary transition-[width] duration-300" style={{ width: `${percent}%` }} />
            </div>
          </div>
        )}
      </header>

      <div className="min-h-0 flex-1 overflow-y-auto px-6 py-5">
        {!query ? (
          <EmptyState icon={Search} title={t('globalSearch.promptTitle')} description={t('globalSearch.prompt')} />
        ) : selected.length === 0 ? (
          <p className="p-10 text-center text-muted-foreground">{t('globalSearch.noSources')}</p>
        ) : (
          <div className="flex flex-col gap-7">
            {!stopped && done + failed === selected.length && readableCount === 0 && (
              <p className="p-10 text-center text-muted-foreground">{t('globalSearch.noResults')}</p>
            )}
            {selected.map((source) => (
              <SourceResults
                key={`${source.id}:${query}`}
                source={source}
                query={query}
                stopped={stopped}
                onProgress={reportProgress}
              />
            ))}
          </div>
        )}
      </div>
    </div>
  );
}

type SearchStatus = 'queued' | 'pending' | 'error' | 'success';

function SourceResults({
  source,
  query,
  stopped,
  onProgress,
}: {
  source: SourceEntry;
  query: string;
  stopped: boolean;
  onProgress: (sourceId: string, query: string, status: SearchStatus, count: number) => void;
}) {
  const { t } = useTranslation();
  const [active, setActive] = useState(false);
  const result = useInfiniteQuery({
    ...sourceSearchPagesQuery(source.id, query, setActive),
    enabled: !stopped && query.trim() !== '',
  });
  const candidates = [
    ...new Map((result.data?.pages.flatMap((page) => page.items) ?? []).map((item) => [item.mangaId, item])).values(),
  ];
  const checks = useQueries({
    queries: candidates.map((item) => ({
      ...mangaReadabilityQuery(source.id, item.mangaId),
      enabled: !stopped,
    })),
  });
  const items = candidates.filter(
    (_, index) => checks[index]?.data?.state === 'readable' && !checks[index]?.isFetching,
  );
  const verifying = checks.some((check) => check.isPending || check.isFetching);
  const canSkipPage =
    !stopped &&
    !!result.hasNextPage &&
    !result.isFetching &&
    !result.isError &&
    !verifying &&
    !items.length &&
    (result.data?.pages.length ?? 0) < 3;
  const fetchNextPage = result.fetchNextPage;
  useEffect(() => {
    if (canSkipPage) void fetchNextPage();
  }, [canSkipPage, fetchNextPage]);
  const status: SearchStatus = result.data
    ? verifying || canSkipPage || result.isFetchingNextPage
      ? 'pending'
      : 'success'
    : result.isPending && !active
      ? 'queued'
      : result.status;
  useEffect(
    () => onProgress(source.id, query, status, items.length),
    [onProgress, source.id, query, status, items.length],
  );

  // The progress header reports source failures; results contain only decoded, readable hits.
  if (!items.length) return null;
  return (
    <SourceRow
      source={source}
      query={query}
      status={status}
      count={items.length}
      more={result.hasNextPage}
      stopped={stopped}
    >
      <div className="-mx-1 flex gap-4 overflow-x-auto px-1 pb-2">
        {items.map((item) => (
          <SearchMangaCard key={item.mangaId} item={item} />
        ))}
      </div>
      {result.isFetchNextPageError && (
        <ErrorState compact error={result.error} sourceId={source.id} onRetry={() => void result.fetchNextPage()} />
      )}
      {result.hasNextPage && (
        <Button
          variant="secondary"
          className="self-start"
          disabled={stopped || result.isFetchingNextPage}
          onClick={() => void result.fetchNextPage()}
        >
          {result.isFetchingNextPage && <Loader2 className="animate-spin" />}
          {t('globalSearch.loadMore')}
        </Button>
      )}
    </SourceRow>
  );
}

function SearchBox({ initial, onSubmit }: { initial: string; onSubmit: (query: string) => void }) {
  const { t } = useTranslation();
  const [value, setValue] = useState(initial);
  const submit = (event: FormEvent) => {
    event.preventDefault();
    onSubmit(value.trim());
  };
  return (
    <form onSubmit={submit} className="relative w-[min(28rem,100%)]" role="search">
      <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" />
      <Input
        autoFocus
        value={value}
        onChange={(event) => setValue(event.target.value)}
        placeholder={t('globalSearch.placeholder')}
        aria-label={t('globalSearch.placeholder')}
        className="h-9 pr-9 pl-9"
      />
      {value && (
        <button
          type="button"
          title={t('globalSearch.clear')}
          onClick={() => {
            setValue('');
            onSubmit('');
          }}
          className="absolute top-1/2 right-2 -translate-y-1/2 rounded p-1 text-muted-foreground hover:text-foreground"
        >
          <X className="size-4" />
        </button>
      )}
    </form>
  );
}

function SourceRow({
  source,
  query,
  status,
  count,
  more,
  stopped,
  children,
}: {
  source: SourceEntry;
  query: string;
  status: SearchStatus;
  count: number;
  more: boolean;
  stopped: boolean;
  children: React.ReactNode;
}) {
  const { t } = useTranslation();
  const [extensionId, sourceKey] = source.id.split('/') as [string, string];
  return (
    <section aria-label={source.name} data-testid="search-source" className="flex flex-col gap-3">
      <div className="flex items-center gap-3">
        <SourceIcon
          id={source.id}
          name={source.name}
          src={source.installed && source.hasIcon ? extensionIconUrl(extensionId) : null}
          className="size-7 rounded-md text-[10px]"
        />
        <h2 className="font-semibold">
          {source.name} <span className="font-normal text-muted-foreground">({source.lang.toUpperCase()})</span>
        </h2>
        <SourceValidation validation={source.validation} />
        {status === 'pending' || status === 'queued' ? (
          <span className="flex items-center gap-1.5 rounded-md border px-2 py-0.5 text-xs text-muted-foreground">
            {!stopped && <Loader2 className={cn('size-3', status === 'pending' && 'animate-spin')} />}
            {t(
              stopped ? 'globalSearch.stopped' : status === 'queued' ? 'globalSearch.queued' : 'globalSearch.searching',
            )}
          </span>
        ) : status === 'error' ? (
          <span className="flex items-center gap-1.5 rounded-md border border-destructive/40 px-2 py-0.5 text-xs text-danger-text">
            <CircleAlert className="size-3" />
            {t('globalSearch.failed')}
          </span>
        ) : (
          <span className="rounded-md border bg-muted px-2 py-0.5 text-xs text-muted-foreground">
            {t('globalSearch.results', { count, formattedCount: more ? `${count}+` : count })}
          </span>
        )}
        {status === 'success' && count > 0 && (
          <Link
            to="/browse/sources/$extensionId/$sourceKey"
            params={{ extensionId, sourceKey }}
            search={{ tab: 'search', q: query }}
            className="ml-auto flex items-center gap-1 text-xs font-medium text-primary-text hover:underline"
          >
            {t('globalSearch.seeAll')}
            <ArrowRight className="size-3.5" />
          </Link>
        )}
      </div>
      {children}
    </section>
  );
}

/** "Sources: Default (5)" — the default set, or a custom list that is remembered. */
function SourcePicker({
  sources,
  selected,
  isDefault,
  defaultCount,
  onChange,
}: {
  sources: SourceEntry[];
  selected: SourceEntry[];
  isDefault: boolean;
  defaultCount: number;
  onChange: (sourceIds: string[] | null) => void;
}) {
  const { t } = useTranslation();
  const ids = new Set(selected.map((s) => s.id));
  const toggle = (id: string) => {
    const next = new Set(ids);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    onChange(sources.filter((s) => next.has(s.id)).map((s) => s.id));
  };
  const itemClass =
    'flex h-8 w-full items-center gap-2 rounded-md px-2 text-left text-sm transition-colors hover:bg-accent';
  return (
    <Popover.Root>
      <Popover.Trigger asChild>
        <Button variant="secondary" className="h-9">
          <SlidersHorizontal />
          {isDefault
            ? t('globalSearch.sourcesDefault', { count: defaultCount })
            : t('globalSearch.sourcesCustom', { count: selected.length })}
          <ChevronDown />
        </Button>
      </Popover.Trigger>
      <Popover.Portal>
        <Popover.Content
          align="start"
          sideOffset={6}
          className="z-50 flex max-h-96 w-72 flex-col gap-0.5 overflow-y-auto rounded-lg border bg-popover p-1.5 text-popover-foreground shadow-xl"
        >
          <button type="button" className={itemClass} onClick={() => onChange(null)}>
            <Check className={cn('size-4', !isDefault && 'invisible')} />
            {t('globalSearch.useDefault')}
          </button>
          <div className="my-1 h-px bg-border" />
          {[...sources].sort(compareSourceHealth).map((source) => (
            <button
              key={source.id}
              type="button"
              role="checkbox"
              aria-checked={ids.has(source.id)}
              className={itemClass}
              onClick={() => toggle(source.id)}
            >
              <span
                className={cn(
                  'flex size-4 items-center justify-center rounded border',
                  ids.has(source.id) && 'border-primary bg-primary text-primary-foreground',
                )}
              >
                {ids.has(source.id) && <Check className="size-3" />}
              </span>
              <span className="flex-1 truncate">{source.name}</span>
              <span className="text-xs text-muted-foreground">{source.lang.toUpperCase()}</span>
            </button>
          ))}
        </Popover.Content>
      </Popover.Portal>
    </Popover.Root>
  );
}
