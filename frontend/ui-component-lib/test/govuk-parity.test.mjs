import assert from 'node:assert/strict';
import test from 'node:test';
import {
  createGovukNunjucksEnvironment,
  loadVisibleFixtures,
  renderGovukFixture
} from '../lib/govuk-fixtures.mjs';

const environment = createGovukNunjucksEnvironment();
const components = await loadVisibleFixtures();

test('discovers GOV.UK Frontend component fixtures', () => {
  assert.ok(
    components.length > 0,
    'Expected govuk-frontend fixtures.json files under node_modules'
  );
});

for (const component of components) {
  for (const fixture of component.fixtures) {
    test(`${component.name} / ${fixture.name} matches fixture HTML byte-for-byte`, () => {
      const html = renderGovukFixture(
        environment,
        component.name,
        fixture.options
      );

      assert.equal(html, fixture.html);
    });
  }
}
