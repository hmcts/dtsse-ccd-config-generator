import assert from 'node:assert/strict';
import test from 'node:test';
import {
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
