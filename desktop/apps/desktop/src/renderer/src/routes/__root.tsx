import type { AppSettings, EventPayload } from '@manga-reader/shared';
import type { QueryClient } from '@tanstack/react-query';
import { Outlet, createRootRouteWithContext, useNavigate } from '@tanstack/react-router';
import { useCallback, useEffect } from 'react';
import { Toaster } from '../components/Toaster';
import { receiveSettings, useIpcEvent } from '../lib/ipc';
import { DownloadLimitDialog } from '../features/downloads/DownloadLimitDialog';
import { useDownloadProgressSync } from '../lib/downloads';
import { useUpdateProgressSync } from '../lib/updates';
import { useOnlineSync } from '../lib/online';
import { invalidateTags } from '../lib/sources';
import { LanguageSync } from '../i18n/LanguageSync';
import { ThemeSync } from '../theme/ThemeSync';
import { isReaderWindow } from '../lib/reader-window';
import { ipc } from '../lib/ipc';
import { flushReaderProgress } from '../features/reader/progress';
import { flushReaderSettings } from '../features/reader/pending-settings';

export const Route = createRootRouteWithContext<{ queryClient: QueryClient }>()({
  component: RootComponent,
});

function RootComponent() {
  const { queryClient } = Route.useRouteContext();
  // Settings can change from main (or another window); keep the cache authoritative.
  useIpcEvent(
    'settings.changed',
    useCallback((settings: AppSettings) => receiveSettings(queryClient, settings), [queryClient]),
  );
  useDownloadProgressSync();
  useUpdateProgressSync();
  useOnlineSync();
  // A clicked notification (new chapters) opens a page.
  const navigate = useNavigate();
  useIpcEvent(
    'reader.navigate',
    useCallback(
      async ({ chapterId, page }) => {
        if (!isReaderWindow()) return;
        await Promise.all([flushReaderProgress(), flushReaderSettings()]);
        await navigate({
          to: '/reader/$chapterId',
          params: { chapterId: String(chapterId) },
          search: page === undefined ? {} : { page },
          replace: true,
        });
      },
      [navigate],
    ),
  );
  useIpcEvent(
    'reader.flushRequested',
    useCallback(async () => {
      if (!isReaderWindow()) return;
      await Promise.all([flushReaderProgress(), flushReaderSettings()]);
      await ipc.invoke('reading.end');
      await ipc.invoke('reader.readyToClose');
    }, []),
  );
  useEffect(() => {
    if (isReaderWindow()) void ipc.invoke('reader.ready');
  }, []);
  useIpcEvent(
    'app.navigate',
    useCallback(
      ({ to }: { to: string }) => {
        if (!isReaderWindow()) void navigate({ to });
      },
      [navigate],
    ),
  );
  // Main owns the database and says which entities changed (ADR 0010).
  useIpcEvent(
    'db.changed',
    useCallback((payload: EventPayload<'db.changed'>) => invalidateTags(queryClient, payload.tags), [queryClient]),
  );
  return (
    <>
      <ThemeSync />
      <LanguageSync />
      <Outlet />
      <DownloadLimitDialog />
      <Toaster />
    </>
  );
}
