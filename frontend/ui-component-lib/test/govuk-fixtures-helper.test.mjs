import assert from 'node:assert/strict';
import { mkdir, mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import test from 'node:test';
import {
  loadVisibleFixtures,
  slugifyFixtureName,
  uniquifyFixtureHtml
} from '../lib/govuk-fixtures.mjs';

test('slugifyFixtureName builds stable namespaces', () => {
  assert.equal(slugifyFixtureName('with hint'), 'with-hint');
  assert.equal(slugifyFixtureName("with count type 'words'"), 'with-count-type-words');
});

test('uniquifyFixtureHtml rewrites id references used by labels and JS', () => {
  const html = `
    <div id="root">
      <label for="with-hint">Label</label>
      <textarea id="with-hint" aria-describedby="with-hint-info help"></textarea>
      <div id="with-hint-info">Info</div>
      <a href="#with-hint">Jump</a>
      <input data-aria-controls="with-hint-info">
    </div>
  `;

  const unique = uniquifyFixtureHtml(html, 'character-count--with-hint');

  assert.match(unique, /id="character-count--with-hint--root"/);
  assert.match(unique, /for="character-count--with-hint--with-hint"/);
  assert.match(unique, /id="character-count--with-hint--with-hint"/);
  assert.match(
    unique,
    /aria-describedby="character-count--with-hint--with-hint-info help"/
  );
  assert.match(unique, /id="character-count--with-hint--with-hint-info"/);
  assert.match(unique, /href="#character-count--with-hint--with-hint"/);
  assert.match(
    unique,
    /data-aria-controls="character-count--with-hint--with-hint-info"/
  );
});

async function makeComponentsRoot(files) {
  const root = await mkdtemp(path.join(tmpdir(), 'govuk-fixtures-'));
  for (const [component, contents] of Object.entries(files)) {
    await mkdir(path.join(root, component));
    if (contents !== undefined) {
      await writeFile(path.join(root, component, 'fixtures.json'), contents);
    }
  }
  return root;
}

test('loadVisibleFixtures skips a component with no fixtures.json', async (t) => {
  const root = await makeComponentsRoot({
    button: JSON.stringify({
      fixtures: [{ name: 'default' }, { name: 'internal', hidden: true }]
    }),
    'no-fixtures': undefined
  });
  t.after(() => rm(root, { recursive: true, force: true }));

  const components = await loadVisibleFixtures(root);

  assert.deepEqual(components, [
    { name: 'button', fixtures: [{ name: 'default' }] }
  ]);
});

test('loadVisibleFixtures throws on a malformed fixtures.json', async (t) => {
  const root = await makeComponentsRoot({
    button: JSON.stringify({ fixtures: [{ name: 'default' }] }),
    broken: '{ "fixtures": ['
  });
  t.after(() => rm(root, { recursive: true, force: true }));

  await assert.rejects(loadVisibleFixtures(root), (error) => {
    assert.match(error.message, /Malformed GOV.UK Frontend fixtures/);
    assert.match(error.message, /broken[\\/]fixtures\.json$/);
    assert.ok(error.cause instanceof SyntaxError);
    return true;
  });
});
