import type { ExtensionEntry, SourceEntry } from '@manga-reader/shared';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Link, useNavigate } from '@tanstack/react-router';
import { ArrowRight, ExternalLink, Globe, Link2, Loader2, Newspaper, Pin, PinOff } from 'lucide-react';
import { type FormEvent, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { EmptyState } from '../../components/EmptyState';
import { Badge } from '../../components/ui/badge';
import { Button } from '../../components/ui/button';
import { ContextMenu, ContextMenuContent, ContextMenuItem, ContextMenuTrigger } from '../../components/ui/context-menu';
import { Input } from '../../components/ui/input';
import { useContentFilter } from '../../lib/content';
import { useErrorText } from '../../lib/errors';
import { formatRelative, languageName } from '../../lib/format';
import { ipc } from '../../lib/ipc';
import { extensionsQuery, sourcesQuery } from '../../lib/sources';
import { cn } from '../../lib/utils';
import { recentSources } from './recent';
import { SourceIcon } from './SourceIcon';
import { extensionIconUrl } from '../../lib/extensions';
import { SearchField } from '../../components/SearchField';
import { SourceValidation } from './SourceValidation';
import { compareSourceHealth, sourceHealthRank } from '../../lib/source-order';

/** UI language first, then English, then the rest alphabetically. */
function groupByLanguage(sources: SourceEntry[], uiLanguage: string): [string, SourceEntry[]][] {
  const groups = new Map<string, SourceEntry[]>();
  for (const source of sources) groups.set(source.lang, [...(groups.get(source.lang) ?? []), source]);
  const rank = (lang: string) => (lang === uiLanguage ? 0 : lang === 'en' ? 1 : 2);
  return [...groups].sort(([a], [b]) => rank(a) - rank(b) || a.localeCompare(b));
}

export function SourcesPage() {
  const { t, i18n } = useTranslation();
  const [query, setQuery] = useState('');
  const [validation, setValidation] = useState('all');
  const { data: sources = [], isPending } = useQuery(sourcesQuery);
  const { data: extensions = [] } = useQuery(extensionsQuery);
  const extensionById = new Map(extensions.map((e) => [e.id, e]));
  const content = useContentFilter();
  const allInstalled = sources.filter((s) => s.installed);
  // Content settings (§6.6): other languages and adult sources are hidden.
  const visible = allInstalled.filter((s) => content.visible({ langs: [s.lang], nsfw: s.nsfw }));
  const installed = visible
    .filter(
      (source) =>
        (!query || `${source.name} ${source.id}`.toLowerCase().includes(query.toLowerCase())) &&
        (validation === 'all' || source.validation?.status === validation),
    )
    .sort(compareSourceHealth);
  const hidden = allInstalled.length - visible.length;
  const bestRank = Math.min(...installed.map(sourceHealthRank));
  const recent = recentSources(installed.filter((source) => sourceHealthRank(source) === bestRank));
  const pinned = installed.filter((s) => s.pinned);
  const groups = (['readable', 'partial', 'unverified', 'unavailable'] as const).flatMap((status, rank) =>
    groupByLanguage(
      installed.filter((source) => !source.pinned && sourceHealthRank(source) === rank),
      i18n.language,
    ).map(([lang, list]) => ({
      key: `${rank}:${lang}`,
      title: `${t(`browse.validation.${status}`)} · ${languageName(lang, i18n.language)}`,
      list,
    })),
  );

  return (
    <div className="flex h-full flex-col">
      <header className="flex shrink-0 flex-wrap items-center gap-4 border-b px-6 py-4">
        <div className="mr-auto">
          <h1 className="text-xl font-semibold">{t('nav.sources')}</h1>
          <p className="text-xs text-muted-foreground">{t('browse.sources.subtitle', { count: installed.length })}</p>
        </div>
        <OpenFromUrl />
        <SearchField value={query} onChange={setQuery} placeholder={t('browse.validation.search')} className="w-56" />
        <select
          aria-label={t('browse.validation.filter')}
          value={validation}
          onChange={(event) => setValidation(event.target.value)}
          className="h-9 rounded-md border bg-background px-2 text-sm"
        >
          {(['all', 'readable', 'partial', 'unavailable', 'unverified'] as const).map((status) => (
            <option key={status} value={status}>
              {t(`browse.validation.${status}`)}
            </option>
          ))}
        </select>
      </header>

      <div className="min-h-0 flex-1 overflow-y-auto">
        {hidden > 0 && (
          <p className="mx-auto max-w-5xl px-6 pt-4 text-xs text-muted-foreground" data-testid="hidden-by-content">
            {t('browse.sources.hiddenByContent', { count: hidden })}{' '}
            <Link to="/settings/$section" params={{ section: 'browse' }} className="text-primary-text hover:underline">
              {t('extensions.changeContent')}
            </Link>
          </p>
        )}
        {!isPending && visible.length === 0 ? (
          <EmptyState
            icon={Globe}
            title={t('empty.sources.title')}
            description={t('empty.sources.description')}
            action={
              <Button asChild variant="secondary">
                <Link to="/browse/extensions" search={{ tab: 'available' }}>
                  {t('extensions.getExtensions')}
                </Link>
              </Button>
            }
          />
        ) : installed.length === 0 && !isPending ? (
          <p className="p-8 text-center text-muted-foreground">{t('browse.validation.noMatches')}</p>
        ) : (
          <div className="mx-auto flex max-w-5xl flex-col gap-8 p-6">
            {recent.length > 0 && (
              <SourceGroup title={t('browse.sources.recent')} sources={recent} extensions={extensionById} />
            )}
            {pinned.length > 0 && (
              <SourceGroup title={t('browse.sources.pinned')} sources={pinned} extensions={extensionById} />
            )}
            {groups.map(({ key, title, list }) => (
              <SourceGroup key={key} title={title} sources={list} extensions={extensionById} />
            ))}
          </div>
        )}
      </div>
    </div>
  );
}

function SourceGroup({
  title,
  sources,
  extensions,
}: {
  title: string;
  sources: SourceEntry[];
  extensions: Map<string, ExtensionEntry>;
}) {
  return (
    <section>
      <h2 className="mb-2 flex items-center gap-2 text-[11px] font-semibold tracking-wider text-muted-foreground uppercase">
        {title}
        <span className="rounded bg-muted px-1.5 font-normal">{sources.length}</span>
      </h2>
      <ul className="flex flex-col gap-2">
        {sources.map((source) => (
          <SourceRow key={source.id} source={source} extension={extensions.get(source.extensionId)} />
        ))}
      </ul>
    </section>
  );
}

function SourceRow({ source, extension }: { source: SourceEntry; extension?: ExtensionEntry }) {
  const { t, i18n } = useTranslation();
  const togglePin = useMutation({
    mutationFn: () => ipc.invoke('sources.setPinned', { sourceId: source.id, pinned: !source.pinned }),
  });
  const navigate = useNavigate();
  const params = { extensionId: source.extensionId, sourceKey: source.key };

  return (
    <ContextMenu>
      <ContextMenuTrigger asChild>
        <li className="group relative flex items-center gap-3 rounded-xl border bg-card/40 p-3 transition-colors hover:border-input hover:bg-card/70">
          {/* The link covers the whole card (the ::after); the buttons sit above it. */}
          <Link
            to="/browse/sources/$extensionId/$sourceKey"
            params={params}
            search={{ tab: 'popular' }}
            className="flex min-w-0 flex-1 items-center gap-3 outline-offset-4 after:absolute after:inset-0 after:rounded-xl"
          >
            <SourceIcon
              id={source.extensionId}
              name={source.name}
              src={source.installed && source.hasIcon ? extensionIconUrl(source.extensionId) : null}
            />
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <span className="truncate font-semibold">{source.name}</span>
                <SourceValidation validation={source.validation} />
                <Badge>{source.lang.toUpperCase()}</Badge>
                {extension?.nsfw && <Badge variant="danger">18+</Badge>}
                {extension?.origin === 'dev' && <Badge variant="info">{t('extensions.dev')}</Badge>}
              </div>
              <p className="truncate text-xs text-muted-foreground">
                {extension ? `${extension.name} ${extension.version}` : source.extensionId}
                {source.lastUsedAt !== null &&
                  ` · ${t('browse.sources.lastUsed', { when: formatRelative(source.lastUsedAt, i18n.language) })}`}
              </p>
            </div>
          </Link>
          <Button asChild variant="ghost" size="sm" className="relative">
            <Link to="/browse/sources/$extensionId/$sourceKey" params={params} search={{ tab: 'latest' }}>
              {t('browse.tabs.latest')}
            </Link>
          </Button>
          <Button
            variant="ghost"
            size="icon"
            title={source.pinned ? t('browse.sources.unpin') : t('browse.sources.pin')}
            aria-pressed={source.pinned}
            onClick={() => togglePin.mutate()}
            className={cn('relative', source.pinned && 'text-primary-text')}
          >
            {source.pinned ? <PinOff /> : <Pin />}
          </Button>
        </li>
      </ContextMenuTrigger>
      <ContextMenuContent>
        <ContextMenuItem
          onSelect={() =>
            void navigate({ to: '/browse/sources/$extensionId/$sourceKey', params, search: { tab: 'popular' } })
          }
        >
          <ExternalLink aria-hidden />
          {t('contextMenu.browse.openSource')}
        </ContextMenuItem>
        <ContextMenuItem
          onSelect={() =>
            void navigate({ to: '/browse/sources/$extensionId/$sourceKey', params, search: { tab: 'latest' } })
          }
        >
          <Newspaper aria-hidden />
          {t('contextMenu.browse.openLatest')}
        </ContextMenuItem>
        <ContextMenuItem onSelect={() => togglePin.mutate()}>
          {source.pinned ? <PinOff aria-hidden /> : <Pin aria-hidden />}
          {source.pinned ? t('browse.sources.unpin') : t('browse.sources.pin')}
        </ContextMenuItem>
      </ContextMenuContent>
    </ContextMenu>
  );
}

/** Paste a manga's web link; the source that recognises it opens the manga. */
function OpenFromUrl() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [url, setUrl] = useState('');
  const resolve = useMutation({
    mutationFn: (value: string) => ipc.invoke('sources.resolveUrl', { url: value }),
    onSuccess: (result) => {
      if (result) void navigate({ to: '/manga/$mangaId', params: { mangaId: String(result.mangaId) } });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    const value = url.trim();
    if (value) resolve.mutate(value);
  };
  const invalid = url.trim() !== '' && !/^https?:\/\/\S+$/.test(url.trim());

  return (
    <form onSubmit={submit} className="flex w-full max-w-md flex-col gap-1">
      <div className="flex gap-2">
        <div className="relative flex-1">
          <Link2 className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={url}
            onChange={(event) => {
              setUrl(event.target.value);
              resolve.reset();
            }}
            placeholder={t('browse.openUrl.placeholder')}
            aria-label={t('browse.openUrl.label')}
            className="pl-9"
          />
        </div>
        <Button type="submit" variant="secondary" disabled={invalid || !url.trim() || resolve.isPending}>
          {resolve.isPending ? <Loader2 className="animate-spin" /> : <ArrowRight />}
          {t('browse.openUrl.open')}
        </Button>
      </div>
      {resolve.isSuccess && resolve.data === null && (
        <p className="text-xs text-warning-text">{t('browse.openUrl.noMatch')}</p>
      )}
      {resolve.isError && <ResolveError error={resolve.error} />}
    </form>
  );
}

function ResolveError({ error }: { error: unknown }) {
  const { title } = useErrorText(error);
  return <p className="text-xs text-danger-text">{title}</p>;
}
