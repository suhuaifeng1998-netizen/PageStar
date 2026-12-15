import { compareSourceHealth } from './source-order';
import type { SourceEntry } from '@manga-reader/shared';
import { infiniteQueryOptions, queryOptions } from '@tanstack/react-query';
import { createLimiter } from '@manga-reader/shared/limit';
import { invokeCancellable } from './sources';

// Global search and migration share one queue: at most 5 sources are searched at once (§6.2);
// each extension's own rate limit still applies in main.
export const sourceSearchLimit = createLimiter(5);

/** First page of one source's search results, for global search and manual migration search. */
export const sourceSearchQuery = (sourceId: string, query: string) =>
  queryOptions({
    queryKey: ['globalSearch', sourceId, query] as const,
    queryFn: ({ signal }) =>
      sourceSearchLimit(
        () => invokeCancellable('sources.browse', { sourceId, kind: 'search', page: 1, query }, signal),
        signal,
      ),
    enabled: query.trim() !== '',
    staleTime: 5 * 60_000,
    retry: false,
  });

/** Each source keeps its own cursor, and shares the bounded queue with first-page searches. */
export const sourceSearchPagesQuery = (sourceId: string, query: string, onActive?: (active: boolean) => void) =>
  infiniteQueryOptions({
    queryKey: ['globalSearchPages', sourceId, query] as const,
    queryFn: ({ pageParam, signal }) =>
      sourceSearchLimit(async () => {
        onActive?.(true);
        try {
          return await invokeCancellable(
            'sources.browse',
            { sourceId, kind: 'search', page: pageParam, query },
            signal,
          );
        } finally {
          onActive?.(false);
        }
      }, signal),
    initialPageParam: 1,
    getNextPageParam: (last, pages) => (last.hasNextPage ? pages.length + 1 : undefined),
    enabled: query.trim() !== '',
    staleTime: 5 * 60_000,
    retry: false,
  });

/** Search candidates remain hidden until a remote page has decoded successfully. */
export const mangaReadabilityQuery = (sourceId: string, mangaId: number) =>
  queryOptions({
    queryKey: ['mangaReadability', sourceId, mangaId] as const,
    queryFn: ({ signal }) => invokeCancellable('manga.probeReadability', { mangaId }, signal),
    staleTime: (query) => (query.state.data?.state === 'readable' ? 5 * 60_000 : 30_000),
    retry: false,
  });

/** Content visibility is applied by the caller before selecting the installed sources. */
export function defaultSearchSources(sources: readonly SourceEntry[]) {
  return sources
    .filter(
      (source) =>
        source.installed && source.validation?.status !== 'unavailable' && source.validation?.status !== 'unverified',
    )
    .sort(compareSourceHealth);
}
