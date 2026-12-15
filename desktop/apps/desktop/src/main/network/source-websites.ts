import { BrowserWindow, type Session } from 'electron';
import { AppError } from '@manga-reader/shared/errors';

const webUrl = (url: string) => /^https?:\/\//i.test(url);

/** Source logins share cookies with source requests, and stay separate from the app window. */
export class SourceWebsites {
  private readonly windows = new Map<string, BrowserWindow>();

  async open(extensionId: string, url: string, session: Session, userAgent: string): Promise<void> {
    if (!webUrl(url)) throw new AppError('network', 'The source has no HTTP or HTTPS website');
    const existing = this.windows.get(extensionId);
    if (existing && !existing.isDestroyed()) {
      existing.show();
      existing.focus();
      return;
    }
    const window = new BrowserWindow({
      width: 1000,
      height: 760,
      title: new URL(url).host,
      autoHideMenuBar: true,
      webPreferences: { session, sandbox: true, contextIsolation: true, nodeIntegration: false },
    });
    this.windows.set(extensionId, window);
    window.on('closed', () => {
      if (this.windows.get(extensionId) === window) this.windows.delete(extensionId);
    });
    this.configure(window, session, userAgent);
    await window.loadURL(url);
  }

  private configure(window: BrowserWindow, session: Session, userAgent: string): void {
    window.setMenu(null);
    window.webContents.setUserAgent(userAgent);
    window.webContents.on('page-title-updated', (event) => event.preventDefault());
    window.webContents.on('did-navigate', (_event, url) => {
      if (webUrl(url)) window.setTitle(new URL(url).host);
    });
    window.webContents.on('will-navigate', (event, url) => {
      if (!webUrl(url) && url !== 'about:blank') event.preventDefault();
    });
    window.webContents.on('will-redirect', (event, url) => {
      if (!webUrl(url)) event.preventDefault();
    });
    window.webContents.setWindowOpenHandler(({ url }) => {
      if (!webUrl(url) && url !== 'about:blank') return { action: 'deny' };
      return {
        action: 'allow',
        overrideBrowserWindowOptions: {
          parent: window,
          autoHideMenuBar: true,
          webPreferences: { session, sandbox: true, contextIsolation: true, nodeIntegration: false },
        },
      };
    });
    window.webContents.on('did-create-window', (child) => this.configure(child, session, userAgent));
  }
}
