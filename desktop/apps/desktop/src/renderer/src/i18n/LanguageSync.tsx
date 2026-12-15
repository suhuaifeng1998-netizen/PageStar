import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { osLocaleQuery, settingsQuery } from '../lib/ipc';
import i18n, { resolveLanguage } from './index';

export function LanguageSync(): null {
  const queryClient = useQueryClient();
  const { data: settings } = useQuery(settingsQuery);
  const { data: osLocale } = useQuery(osLocaleQuery);

  useEffect(() => {
    if (!settings || !osLocale) return;
    const language = resolveLanguage(settings.language, osLocale);
    if (i18n.language !== language)
      void i18n.changeLanguage(language).then(() => {
        void queryClient.invalidateQueries({ queryKey: ['sources', 'list'] });
        void queryClient.invalidateQueries({ queryKey: ['extensions'] });
      });
    document.documentElement.lang = language;
  }, [settings, osLocale, queryClient]);

  return null;
}
