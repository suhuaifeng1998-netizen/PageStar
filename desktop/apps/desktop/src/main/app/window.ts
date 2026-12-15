import { join } from 'node:path';
import { BrowserWindow, type Rectangle, screen, shell, app } from 'electron';
import { attachTextContextMenu } from './context-menu';
import type { SettingsRepository } from '../db/repositories/settings';
import icon from '../../../resources/icon.png?asset';

const WINDOW_STATE_KEY = 'window.state';
const DEFAULT_SIZE = { width: 1440, height: 900 };

interface WindowState {
  bounds: Partial<Rectangle> & { width: number; height: number };
  maximized: boolean;
}

/** Drop a saved position that no longer lands on any connected display. */
function isVisibleOnSomeDisplay(bounds: WindowState['bounds']): boolean {
  if (bounds.x === undefined || bounds.y === undefined) return false;
  const { x, y, width, height } = bounds;
  return screen.getAllDisplays().some(({ workArea: a }) => {
    return x < a.x + a.width && x + width > a.x && y < a.y + a.height && y + height > a.y;
  });
}

export interface MainWindowOptions {
  /** Start hidden in the tray (started at login with "start hidden"). */
  hidden?: boolean;
  /** Whether closing should hide the window instead ("close to tray", and not quitting). */
  hideOnClose?: () => boolean;
  /** Reader windows share the secure renderer, with their own geometry and route. */
  reader?: { chapterId: number; page?: number | 'last' };
}

export function createMainWindow(settings: SettingsRepository, options: MainWindowOptions = {}): BrowserWindow {
  const stateKey = options.reader ? 'window.reader.state' : WINDOW_STATE_KEY;
  const defaultSize = options.reader ? { width: 900, height: 900 } : DEFAULT_SIZE;
  const saved = settings.getValue<WindowState | null>(stateKey, null);
  const bounds = saved && isVisibleOnSomeDisplay(saved.bounds) ? saved.bounds : defaultSize;
  const isMac = process.platform === 'darwin';

  const window = new BrowserWindow({
    ...bounds,
    minWidth: options.reader ? 320 : 960,
    minHeight: options.reader ? 360 : 600,
    show: false,
    // Custom title bar (docs/BRAINSTORM.md §6.6); macOS keeps its native traffic lights.
    frame: isMac,
    titleBarStyle: isMac ? 'hiddenInset' : 'hidden',
    backgroundColor: '#1e1e2e',
    // macOS takes the icon from the app bundle.
    ...(isMac ? {} : { icon }),
    webPreferences: {
      preload: join(__dirname, '../preload/index.js'),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
    },
  });

  // maximize() also shows the window: a hidden start maximizes once it is first shown.
  if (saved?.maximized) {
    if (options.hidden) window.once('show', () => window.maximize());
    else window.maximize();
  }
  window.once('ready-to-show', () => {
    if (!options.hidden) window.show();
  });

  const saveState = (): void => {
    if (window.isDestroyed()) return;
    const state: WindowState = {
      bounds: window.getNormalBounds(),
      maximized: window.isMaximized(),
    };
    settings.setValue(stateKey, state);
  };
  window.on('close', (event) => {
    saveState();
    if (options.hideOnClose?.()) {
      event.preventDefault();
      window.hide();
    }
  });

  window.on('maximize', () => window.webContents.send('window.maximizeChanged', true));
  window.on('unmaximize', () => window.webContents.send('window.maximizeChanged', false));
  window.on('enter-full-screen', () => window.webContents.send('window.fullScreenChanged', true));
  window.on('leave-full-screen', () => window.webContents.send('window.fullScreenChanged', false));

  // The renderer never navigates away or opens windows; external links go to the system browser.
  window.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:\/\//.test(url)) void shell.openExternal(url);
    return { action: 'deny' };
  });
  window.webContents.on('will-navigate', (event) => event.preventDefault());
  attachTextContextMenu(window, () => settings.getAppSettings().language ?? app.getLocale());

  const devUrl = process.env['ELECTRON_RENDERER_URL'];
  const hash = options.reader
    ? `/reader/${options.reader.chapterId}${options.reader.page === undefined ? '' : `?page=${options.reader.page}`}`
    : undefined;
  if (devUrl) {
    const url = new URL(devUrl);
    if (options.reader) url.searchParams.set('window', 'reader');
    if (hash) url.hash = hash;
    void window.loadURL(url.toString());
  } else {
    void window.loadFile(join(__dirname, '../renderer/index.html'), {
      ...(options.reader ? { query: { window: 'reader' } } : {}),
      hash,
    });
  }

  return window;
}
