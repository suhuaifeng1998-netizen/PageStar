import type { SourceEntry } from '@manga-reader/shared';

/** Only a complete reading check earns the first tier. Absence of evidence is not failure. */
export function sourceHealthRank(source: Pick<SourceEntry, 'validation'>): number {
  switch (source.validation?.status) {
    case 'readable':
      return 0;
    case 'partial':
      return 1;
    case 'unavailable':
      return 3;
    default:
      return 2;
  }
}

export function compareSourceHealth(a: SourceEntry, b: SourceEntry): number {
  return (
    sourceHealthRank(a) - sourceHealthRank(b) ||
    (Date.parse(b.validation?.checkedAt ?? '') || 0) - (Date.parse(a.validation?.checkedAt ?? '') || 0) ||
    a.name.localeCompare(b.name) ||
    a.id.localeCompare(b.id)
  );
}

/** A multi-source extension is useful when at least one of its sources has passed. */
export function extensionHealth(sources: readonly SourceEntry[]): Map<string, SourceEntry> {
  const best = new Map<string, SourceEntry>();
  for (const source of sources.filter((source) => source.installed)) {
    const previous = best.get(source.extensionId);
    if (!previous || compareSourceHealth(source, previous) < 0) best.set(source.extensionId, source);
  }
  return best;
}

export function compareExtensionHealth(
  best: ReadonlyMap<string, SourceEntry>,
  a: { id: string; name: string; error?: string | null; compatible?: boolean },
  b: { id: string; name: string; error?: string | null; compatible?: boolean },
): number {
  const rank = (item: typeof a) =>
    item.error || item.compatible === false ? 4 : sourceHealthRank(best.get(item.id) ?? {});
  return rank(a) - rank(b) || a.name.localeCompare(b.name) || a.id.localeCompare(b.id);
}
