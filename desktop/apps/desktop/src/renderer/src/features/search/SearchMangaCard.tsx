import type { BrowseItem } from '@manga-reader/shared';
import { useTranslation } from 'react-i18next';
import { MangaCard } from '../browse/MangaGrid';

/** Only verified candidates reach this component. */
export function SearchMangaCard({ item }: { item: BrowseItem }) {
  const { t } = useTranslation();
  return (
    <div className="flex w-36 shrink-0 flex-col gap-2">
      <MangaCard item={item} fetchAhead={false} />
      <p className="text-xs text-success-text" role="status">
        {t('globalSearch.verifiedReadable')}
      </p>
    </div>
  );
}
