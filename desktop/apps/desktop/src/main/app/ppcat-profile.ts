import type { SettingsRepository } from '../db/repositories/settings';

const KEY = 'ppcat.chineseBuildInitialized';
const CONTENT_KEY = 'ppcat.unrestrictedContentInitialized';
const READER_KEY = 'ppcat.singleLtrReaderInitialized';

/** Apply this user's requested defaults once; later language/source choices remain theirs. */
export async function initializePpcatProfile(options: {
  settings: Pick<SettingsRepository, 'getValue' | 'setValue' | 'getAppSettings' | 'updateAppSettings'>;
  fresh: boolean;
  enabled: boolean;
  backup: () => Promise<void>;
}): Promise<boolean> {
  const { settings } = options;
  if (!options.enabled) return false;
  const initializeLanguage = !settings.getValue(KEY, false);
  const initializeContent = !settings.getValue(CONTENT_KEY, false);
  const initializeReader = !settings.getValue(READER_KEY, false);
  if (!initializeLanguage && !initializeContent && !initializeReader) return false;
  if (!options.fresh) await options.backup();
  const current = settings.getAppSettings();
  const legacyReader = initializeReader && current.reader.mode === 'auto' && current.reader.direction === 'auto';
  settings.updateAppSettings({
    ...(initializeLanguage ? { language: 'zh', globalSearch: { ...current.globalSearch, sourceIds: null } } : {}),
    ...(initializeContent ? { browse: { ...current.browse, showNsfw: true, languages: null } } : {}),
    ...(legacyReader ? { reader: { ...current.reader, mode: 'single', direction: 'ltr' } } : {}),
  });
  if (initializeLanguage) settings.setValue(KEY, true);
  if (initializeContent) settings.setValue(CONTENT_KEY, true);
  if (initializeReader) settings.setValue(READER_KEY, true);
  return true;
}
