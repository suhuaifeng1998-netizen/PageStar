import { dirname, isAbsolute, join } from 'node:path';

/** Portable app data must live beside the outer launcher, never its temporary extraction folder. */
export function portableProfileDirectory(options: {
  packaged: boolean;
  platform: NodeJS.Platform;
  env: NodeJS.ProcessEnv;
  execPath: string;
  markerExists: boolean;
}): string | null {
  if (!options.packaged || options.platform !== 'win32') return null;
  // Test/development/smoke profiles always take precedence over the portable launcher.
  if (options.env['MATANE_E2E'] === '1' || options.env['MATANE_DEV_USER_DATA'] || options.env['MATANE_SMOKE'] === '1')
    return null;
  const outer = options.env['PORTABLE_EXECUTABLE_DIR'];
  if (outer) {
    if (!isAbsolute(outer)) throw new Error('PORTABLE_EXECUTABLE_DIR must be absolute');
    return join(outer, 'Matane-data');
  }
  return options.markerExists ? join(dirname(options.execPath), 'Matane-data') : null;
}
