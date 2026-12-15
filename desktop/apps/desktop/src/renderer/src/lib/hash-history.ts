import { type HistoryLocation, createBrowserHistory } from '@tanstack/react-router';

/** Document query parameters identify the native window; route search lives inside the hash. */
export function parseHashLocation(hash: string, state: HistoryLocation['state'] | null): HistoryLocation {
  const href = hash.slice(1) || '/';
  const route = new URL(href, 'https://matane.invalid');
  const key = crypto.randomUUID();
  return {
    href,
    pathname: route.pathname,
    search: route.search,
    hash: route.hash,
    state: state ?? { key, __TSR_key: key, __TSR_index: 0 },
  };
}

export function createAppHistory() {
  return createBrowserHistory({
    parseLocation: () => parseHashLocation(window.location.hash, window.history.state),
    createHref: (href) => `${window.location.pathname}${window.location.search}#${href}`,
  });
}
