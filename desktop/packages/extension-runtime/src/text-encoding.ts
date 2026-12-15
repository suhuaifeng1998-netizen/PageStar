import iconv from 'iconv-lite';
import { HostError } from './errors.js';

function checkEncoding(charset: string): void {
  if (!iconv.encodingExists(charset)) throw new HostError('ExtensionError', `Unsupported text encoding ${charset}`);
}

/** Query components must be escaped after encoding, since older sites search GBK or Big5 bytes. */
export function encodeUriComponent(text: string, charset: string): string {
  checkEncoding(charset);
  const bytes = iconv.encode(text, charset);
  if (iconv.decode(bytes, charset) !== text)
    throw new HostError('ExtensionError', `The search term cannot be represented in ${charset}`);
  return Array.from(bytes, (byte) => {
    const character = String.fromCharCode(byte);
    return /^[A-Za-z0-9_.!~*'()-]$/.test(character)
      ? character
      : `%${byte.toString(16).toUpperCase().padStart(2, '0')}`;
  }).join('');
}

/** Decode an HTTP `bytes` response without moving a large numeric array through the sandbox. */
export function decodeText(base64: string, charset: string): string {
  checkEncoding(charset);
  return iconv.decode(Buffer.from(base64, 'base64'), charset);
}
