const pending = new Set<Promise<unknown>>();

/** Includes mutations waiting behind another edit, before their IPC call has been dispatched. */
export function trackReaderSettingsSave(write: Promise<unknown>): void {
  pending.add(write);
  void write.then(
    () => pending.delete(write),
    () => pending.delete(write),
  );
}

export async function flushReaderSettings(): Promise<void> {
  while (pending.size > 0) await Promise.allSettled([...pending]);
}
