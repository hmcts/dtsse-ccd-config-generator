/**
 * Local demo watch runner.
 *
 * Keeps TypeScript (`dist/`), demo SCSS, and the Express shell in sync so a
 * long-lived `npm start` process cannot serve a stale ESM build after edits
 * or a git pull. Prefer `npm run dev` while iterating; use `npm start` for a
 * one-shot build + serve.
 */
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const packageRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const binDir = path.join(packageRoot, 'node_modules', '.bin');
const children = [];
let shuttingDown = false;

function resolveBin(name) {
  const unix = path.join(binDir, name);
  const windows = `${unix}.cmd`;
  if (process.platform === 'win32' && fs.existsSync(windows)) {
    return windows;
  }
  if (fs.existsSync(unix)) {
    return unix;
  }
  throw new Error(
    `Missing ${name} in ${binDir}. Run npm ci in frontend/ui-component-lib first.`
  );
}

function start(command, args, label) {
  const child = spawn(command, args, {
    cwd: packageRoot,
    stdio: 'inherit',
    env: process.env
  });

  child.on('exit', (code, signal) => {
    if (shuttingDown || signal) {
      return;
    }
    if (code !== 0 && code !== null) {
      console.error(`[dev] ${label} exited with code ${code}`);
      shutdown(code);
    }
  });

  children.push(child);
}

function shutdown(code = 0) {
  if (shuttingDown) {
    return;
  }
  shuttingDown = true;
  for (const child of children) {
    if (!child.killed) {
      child.kill('SIGTERM');
    }
  }
  process.exit(code);
}

process.on('SIGINT', () => shutdown(0));
process.on('SIGTERM', () => shutdown(0));

console.log('[dev] watching TypeScript, demo SCSS, and demo server…');

start(
  resolveBin('tsc'),
  ['-p', 'tsconfig.json', '-w', '--preserveWatchOutput'],
  'tsc'
);

start(
  resolveBin('sass'),
  [
    '--watch',
    '--load-path=node_modules',
    '--pkg-importer=node',
    'demo/application.scss:demo/public/application.css',
    'demo/moj.scss:demo/public/moj.css',
    '--no-source-map'
  ],
  'sass'
);

// Restart when model builders (dist), demo routes/views, or Nunjucks change.
// Demo CSS under demo/public is served as static files — no restart needed.
start(
  process.execPath,
  [
    '--watch-path=demo/server.mjs',
    '--watch-path=demo/shell-nav.mjs',
    '--watch-path=demo/sample-data.mjs',
    '--watch-path=demo/views',
    '--watch-path=src/nunjucks',
    '--watch-path=dist',
    'demo/server.mjs'
  ],
  'server'
);
