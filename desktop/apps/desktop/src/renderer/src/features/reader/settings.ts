import type { MangaInfo, MangaReaderSettings } from '@manga-reader/shared';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { ipc } from '../../lib/ipc';
import { mangaQuery } from '../../lib/sources';
import { trackReaderSettingsSave } from './pending-settings';

type ReaderEdit = { patch: MangaReaderSettings } | { replace: MangaReaderSettings | null };

/** Keep edits immediately visible while serializing patches, snapshot saves and resets together. */
export function useMangaReaderSettings(mangaId: number, stored: MangaReaderSettings | null) {
  const queryClient = useQueryClient();
  const [optimistic, setOptimistic] = useState<{ mangaId: number; value: MangaReaderSettings | null } | null>(null);
  const latest = useRef<{ pending: number; value: MangaReaderSettings | null }>({ pending: 0, value: stored });
  const key = mangaQuery(mangaId).queryKey;
  const cache = (value: MangaReaderSettings | null) => {
    queryClient.setQueryData(key, (current: MangaInfo | undefined) =>
      current ? { ...current, readerSettings: value } : current,
    );
  };
  const mutation = useMutation({
    scope: { id: `manga-reader-settings:${mangaId}` },
    mutationFn: async (edit: ReaderEdit) => {
      if ('patch' in edit) return ipc.invoke('manga.patchReaderSettings', { mangaId, settings: edit.patch });
      await ipc.invoke('manga.setReaderSettings', { mangaId, settings: edit.replace });
      return edit.replace;
    },
    onSuccess: (saved) => {
      if (latest.current.pending === 1) cache(saved);
    },
    onSettled: async () => {
      latest.current.pending--;
      if (latest.current.pending !== 0) return;
      try {
        await queryClient.invalidateQueries({ queryKey: key });
      } finally {
        if (latest.current.pending === 0) setOptimistic(null);
      }
    },
  });
  const edit = (request: ReaderEdit) => {
    const current = latest.current.pending ? latest.current.value : stored;
    const value = 'patch' in request ? { ...(current ?? {}), ...request.patch } : request.replace;
    latest.current = { pending: latest.current.pending + 1, value };
    setOptimistic({ mangaId, value });
    // A db.changed refetch started before this edit must not replace its optimistic value.
    void queryClient.cancelQueries({ queryKey: key });
    cache(value);
    trackReaderSettingsSave(mutation.mutateAsync(request));
  };
  return {
    override: optimistic?.mangaId === mangaId ? optimistic.value : stored,
    patch: (patch: MangaReaderSettings) => edit({ patch }),
    replace: (replace: MangaReaderSettings | null) => edit({ replace }),
  };
}
