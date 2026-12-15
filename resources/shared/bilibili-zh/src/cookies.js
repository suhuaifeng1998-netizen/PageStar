/** A full browser cookie may contain its own buvid3; response decryption must use that same value. */
export function requestCookies(identity, provided) {
  const cookies = new Map([['buvid3', identity.b_3], ['buvid4', identity.b_4 || '']]);
  if (typeof provided === 'string') for (const pair of provided.split(';')) {
    const equals = pair.indexOf('=');
    if (equals < 1) continue;
    const key = pair.slice(0, equals).trim(), value = pair.slice(equals + 1).trim();
    if (key && value) cookies.set(key, value);
  }
  return { header: [...cookies].map(([key,value]) => key + '=' + value).join('; '), buvid3: cookies.get('buvid3') };
}
