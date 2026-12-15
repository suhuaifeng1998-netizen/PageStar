import type { MangaReadability } from '@manga-reader/shared';
import { useTranslation } from 'react-i18next';

export function ReadabilityNotice({ value, compact = false }: { value?: MangaReadability | null; compact?: boolean }) {
  const { t } = useTranslation();
  if (!value || value.state === 'readable') return null;
  return (
    <p role="status" className="text-xs text-warning-text" title={value.reason}>
      {t(`readability.${value.state}`)}
      {!compact && ` · ${t('readability.downloadsKept')}`}
    </p>
  );
}
