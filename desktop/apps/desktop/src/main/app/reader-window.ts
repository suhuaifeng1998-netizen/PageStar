import type { BrowserWindow, WebContents } from 'electron';
import type { SettingsRepository } from '../db/repositories/settings';
import { createMainWindow } from './window';

export interface ReaderTarget {
  chapterId: number;
  page?: number | 'last';
}

/** One independent reading session. The app window keeps its current route and scroll position. */
export function createReaderWindowManager(settings: SettingsRepository, onClosed: () => void) {
  let reader: BrowserWindow | null = null;
  let closing = false;
  let allowedToClose = false;
  let closeTimer: ReturnType<typeof setTimeout> | undefined;
  let pendingTarget: ReaderTarget | null = null;
  let loaded = false;

  const finishClose = () => {
    if (!reader || reader.isDestroyed()) return;
    clearTimeout(closeTimer);
    allowedToClose = true;
    reader.close();
  };

  return {
    open(target: ReaderTarget): void {
      if (reader && !reader.isDestroyed()) {
        if (closing) return;
        if (loaded) reader.webContents.send('reader.navigate', target);
        else pendingTarget = target;
        if (reader.isMinimized()) reader.restore();
        reader.show();
        reader.focus();
        return;
      }
      closing = false;
      allowedToClose = false;
      loaded = false;
      pendingTarget = null;
      reader = createMainWindow(settings, { reader: target });
      reader.on('close', (event) => {
        if (allowedToClose || reader?.webContents.isDestroyed() || reader?.webContents.isCrashed()) return;
        event.preventDefault();
        if (closing) return;
        closing = true;
        // Let the renderer await its final progress write before destroying its IPC connection.
        reader?.webContents.send('reader.flushRequested');
        closeTimer = setTimeout(finishClose, 5000);
      });
      reader.on('closed', () => {
        clearTimeout(closeTimer);
        reader = null;
        onClosed();
      });
    },
    readyToClose(sender: WebContents): void {
      if (closing && reader?.webContents === sender) finishClose();
    },
    ready(sender: WebContents): void {
      if (reader?.webContents !== sender) return;
      loaded = true;
      if (pendingTarget) reader.webContents.send('reader.navigate', pendingTarget);
      pendingTarget = null;
    },
  };
}
