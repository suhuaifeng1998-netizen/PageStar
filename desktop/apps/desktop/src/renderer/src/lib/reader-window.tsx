import type { AnchorHTMLAttributes, MouseEvent } from 'react';
import { ipc } from './ipc';

export const isReaderWindow = (): boolean => new URLSearchParams(window.location.search).get('window') === 'reader';

export const openReader = (chapterId: number, page?: number | 'last'): Promise<void> =>
  ipc.invoke('reader.open', { chapterId, page });

/** Keep native link semantics and selection handlers while leaving the app's route untouched. */
export function ReaderLink({
  chapterId,
  onClick,
  ...props
}: Omit<AnchorHTMLAttributes<HTMLAnchorElement>, 'href'> & { chapterId: number }) {
  const read = (event: MouseEvent<HTMLAnchorElement>) => {
    onClick?.(event);
    if (event.defaultPrevented) return;
    event.preventDefault();
    void openReader(chapterId);
  };
  return <a {...props} href={`#/reader/${chapterId}`} onClick={read} />;
}
