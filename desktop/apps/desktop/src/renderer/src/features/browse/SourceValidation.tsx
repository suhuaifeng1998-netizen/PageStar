import type { SourceEntry } from '@manga-reader/shared';
import { useTranslation } from 'react-i18next';
import { Badge } from '../../components/ui/badge';

/** A dated sample is shown separately from the outcome of the user's current search. */
export function SourceValidation({ validation }: { validation: SourceEntry['validation'] }) {
  const { t, i18n } = useTranslation();
  if (!validation) return null;
  const time = Date.parse(validation.checkedAt);
  const date = Number.isFinite(time) ? new Intl.DateTimeFormat(i18n.language).format(time) : validation.checkedAt;
  return (
    <span title={`${date} · ${validation.detail}`}>
      <Badge
        variant={validation.status === 'readable' ? 'info' : validation.status === 'unavailable' ? 'danger' : 'default'}
      >
        {t(`browse.validation.${validation.status}`)}
      </Badge>
    </span>
  );
}
