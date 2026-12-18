/**
 * Builds the Docweave browser bundle the component gallery shows.
 *
 * Docweave is a sibling package (frontend/docweave), not a dependency of this
 * library, so the demo builds it in place: npm ci there when it has no
 * node_modules, then `npm run build:browser`. A failure (offline, say) is
 * reported and the demo still starts; the gallery then explains how to build
 * Docweave instead of showing it.
 */
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

export const docweaveRoot = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  '..',
  '..',
  'docweave'
);
export const docweaveBrowserDir = path.join(docweaveRoot, 'dist', 'browser');

function npm(args) {
  const result = spawnSync('npm', args, {
    cwd: docweaveRoot,
    stdio: 'inherit',
    shell: process.platform === 'win32'
  });
  return result.status === 0;
}

function build() {
  if (!fs.existsSync(path.join(docweaveRoot, 'package.json'))) {
    console.warn(`[docweave] ${docweaveRoot} not found; the gallery will not show Docweave.`);
    return false;
  }
  if (!fs.existsSync(path.join(docweaveRoot, 'node_modules'))) {
    console.log('[docweave] Installing frontend/docweave dependencies (npm ci)');
    if (!npm(['ci', '--no-audit', '--no-fund'])) return false;
  }
  return npm(['run', '--silent', 'build:browser']);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  if (!build()) {
    console.warn(
      '[docweave] Build failed; the gallery will not show Docweave. ' +
        'Run `npm ci && npm run build:browser` in frontend/docweave to fix.'
    );
  }
}
