import { createECDH } from 'node:crypto';

/** Raw SEC1 P-256 public keys, and 32-byte private scalars, encoded as base64. */
export function p256KeyPair(): { privateKey: string; publicKey: string } {
  const key = createECDH('prime256v1');
  key.generateKeys();
  const scalar = key.getPrivateKey();
  const padded = Buffer.alloc(32);
  scalar.copy(padded, padded.length - scalar.length);
  return { privateKey: padded.toString('base64'), publicKey: key.getPublicKey().toString('base64') };
}

export function p256SharedSecret(privateKey: string, publicKey: string): string {
  const secret = Buffer.from(privateKey, 'base64');
  const peer = Buffer.from(publicKey, 'base64');
  if (secret.length !== 32 || peer.length !== 65 || peer[0] !== 4) throw new Error('Invalid P-256 key');
  const key = createECDH('prime256v1');
  key.setPrivateKey(secret);
  return key.computeSecret(peer).toString('base64');
}
