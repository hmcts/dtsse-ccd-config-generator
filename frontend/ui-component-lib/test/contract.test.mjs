import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';
import nunjucks from 'nunjucks';
import * as packageApi from '../dist/index.js';

const packageRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const require = createRequire(import.meta.url);
const govukDistRoot = path.resolve(
  path.dirname(require.resolve('govuk-frontend')),
  '..'
);
const nunjucksEnvironment = nunjucks.configure(
  [
    path.join(packageRoot, 'src', 'nunjucks'),
    govukDistRoot
  ],
  { autoescape: true }
);
const { buildFooterModel, buildHeaderModel } = packageApi;

function buildHeader(roles, overrides = {}) {
  return buildHeaderModel({
    xuiBaseUrl: 'https://manage-case.example/xui/',
    environment: 'prod',
    user: { roles },
    ...overrides
  });
}

function navTexts(model) {
  return [
    ...model.primaryNav.leftItems,
    ...model.primaryNav.rightItems
  ].map((item) => item.text);
}

function renderHeader(model) {
  return nunjucksEnvironment.renderString(
    '{% from "xui-header/macro.njk" import hmctsXuiHeader %}{{ hmctsXuiHeader(model) }}',
    { model }
  );
}

function renderFooter(model) {
  return nunjucksEnvironment.renderString(
    '{% from "footer/macro.njk" import hmctsUiFooter %}{{ hmctsUiFooter(model) }}',
    { model }
  );
}

function renderGovukFooter(model) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/footer/macro.njk" import govukFooter %}{{ govukFooter(model) }}',
    { model }
  );
}

test('exports only the two model builders at runtime', () => {
  assert.deepEqual(
    Object.keys(packageApi).sort(),
    ['buildFooterModel', 'buildHeaderModel']
  );
});

test('provides the same reduced CommonJS API', () => {
  const commonJsApi = require('../dist/cjs/index.js');

  assert.deepEqual(
    Object.keys(commonJsApi).sort(),
    ['buildFooterModel', 'buildHeaderModel']
  );
});

test('centrally selects the header theme from roles', () => {
  assert.equal(buildHeader(['caseworker-civil']).theme.key, 'default');
  assert.equal(buildHeader(['caseworker-divorce-judge']).theme.key, 'judicial');
  assert.equal(buildHeader(['pui-case-manager']).theme.key, 'myhmcts');
});

test('keeps non-production navigation differences out of production', () => {
  const roles = ['caseworker-sscs-clerk'];
  const production = buildHeader(roles);
  const aat = buildHeader(roles, { environment: 'aat' });

  assert.equal(navTexts(production).includes('My work'), false);
  assert.equal(navTexts(production).includes('Search'), false);
  assert.equal(navTexts(aat).includes('My work'), true);
  assert.equal(navTexts(aat).includes('Search'), true);

  const probateProduction = buildHeader(['caseworker-probate']);
  const probateAat = buildHeader(
    ['caseworker-probate'],
    { environment: 'aat' }
  );
  assert.equal(navTexts(probateProduction).includes('Search'), false);
  assert.equal(navTexts(probateAat).includes('Search'), true);
});

test('uses legacy AAT navigation when the environment is omitted', () => {
  const roles = ['caseworker-sscs-clerk'];

  assert.deepEqual(
    navTexts(buildHeader(roles, { environment: undefined })),
    navTexts(buildHeader(roles, { environment: 'aat' }))
  );
});

test('rejects an unknown environment', () => {
  assert.throws(
    () => buildHeader(['caseworker-civil'], { environment: 'unknown' }),
    /environment must be/
  );
});

test('includes current MyHMCTS notice-of-change roles', () => {
  const model = buildHeader([
    'pui-case-manager',
    'caseworker-pcs-solicitor'
  ]);

  assert.equal(navTexts(model).includes('Notice of change'), true);
});

test('resolves XUI links and host-owned paths without losing base paths', () => {
  const model = buildHeader(['caseworker-civil']);

  assert.equal(model.assetsPath, '/assets/ui-component-lib');
  assert.equal(model.title.href, 'https://manage-case.example/xui/');
  assert.equal(
    model.primaryNav.leftItems[0]?.href,
    'https://manage-case.example/xui/work/my-work/list'
  );
  assert.equal(model.accountNav.items[0]?.href, '/logout');
});

test('uses the fixed logout path only for signed-in users', () => {
  assert.equal(
    buildHeader(['caseworker-civil']).accountNav.items[0]?.href,
    '/logout'
  );

  const signedOut = buildHeader([]);
  assert.deepEqual(signedOut.accountNav.items, []);
  assert.deepEqual(signedOut.primaryNav.leftItems, []);
  assert.deepEqual(signedOut.primaryNav.rightItems, []);
});

test('resolves footer meta links against XUI', () => {
  const model = buildFooterModel({
    xuiBaseUrl: 'https://manage-case.example/xui/'
  });

  assert.equal(model.contentLicence, null);
  assert.equal(
    model.meta.items[0]?.href,
    'https://manage-case.example/xui/accessibility'
  );
});

test('supports the legacy minimal builders without host configuration', () => {
  const header = buildHeaderModel({
    xuiBaseUrl: 'https://manage-case.example',
    user: { roles: ['caseworker-sscs-clerk'] }
  });
  const footer = buildFooterModel();

  assert.equal(header.assetsPath, '/assets/ui-component-lib');
  assert.equal(header.accountNav.items[0]?.href, '/logout');
  assert.equal(navTexts(header).includes('My work'), true);
  assert.equal(footer.meta.items[0]?.href, '/accessibility');
  assert.equal(footer.contentLicence, null);
});

test('rejects non-HTTP XUI base URLs', () => {
  assert.throws(
    () => buildHeader(['caseworker-civil'], { xuiBaseUrl: 'file:///tmp/xui' }),
    /must use http or https/
  );
});

test('renders a link-only header with one primary navigation landmark', () => {
  const html = renderHeader(buildHeader(['pui-case-manager']));

  assert.match(html, /shadowrootmode="open"/);
  assert.match(html, /href="\/logout"/);
  assert.doesNotMatch(html, /href="#"/);
  assert.doesNotMatch(html, /<form|<button|phase-banner|case-reference-search/);
  assert.equal(
    (html.match(/<nav class="hmcts-primary-navigation__nav"/g) ?? []).length,
    1
  );
});

test('marks the host-selected primary nav item as the current page', () => {
  const model = buildHeader(['caseworker-civil']);
  model.primaryNav.leftItems = [
    { text: 'Case list', href: '/cases' },
    { text: 'Gallery', href: '/components', current: true }
  ];

  const html = renderHeader(model);

  assert.match(
    html,
    /href="\/components" aria-current="page"/
  );
  assert.doesNotMatch(html, /href="\/cases"[^>]*aria-current/);
});

test('renders judicial crest and title chrome', () => {
  const html = renderHeader(buildHeader(['caseworker-divorce-judge']));

  assert.match(html, /class="xui-header xui-header--judicial"/);
  assert.match(html, /judicial-header__logo/);
  assert.match(html, /govuk-crest-jcm\.png/);
  assert.match(html, /Judicial Case Manager/);
  assert.match(html, /govuk-header__logo"><\/div>/);
});

test('renders MyHMCTS logotype chrome', () => {
  const html = renderHeader(buildHeader(['pui-case-manager']));

  assert.match(html, /class="xui-header xui-header--myhmcts"/);
  assert.match(html, /govuk-header__logotype-text">MyHMCTS</);
  assert.match(html, /Manage Cases/);
});

test('renders default logo chrome without crest or MyHMCTS mark', () => {
  const html = renderHeader(buildHeader(['caseworker-civil']));

  assert.match(html, /class="xui-header xui-header--default"/);
  assert.match(html, /hmcts-header__logo/);
  assert.doesNotMatch(html, /judicial-header__logo|MyHMCTS/);
  assert.doesNotMatch(html, /hmcts-primary-navigation__container">\s*<div class="govuk-header__logo"/);
});

test('renders right-aligned primary navigation with current markers', () => {
  const model = buildHeader(['pui-case-manager']);
  model.primaryNav.rightItems = [
    { text: 'Find case', href: '/cases/case-search', current: true }
  ];

  const html = renderHeader(model);

  assert.match(html, /hmcts-primary-navigation__list--right/);
  assert.match(
    html,
    /href="\/cases\/case-search" aria-current="page"/
  );
});

test('omits account navigation and primary navigation when unsigned', () => {
  const html = renderHeader(buildHeader([]));

  assert.doesNotMatch(html, /hmcts-header__navigation/);
  assert.doesNotMatch(html, /hmcts-primary-navigation/);
  assert.match(html, /govuk-skip-link/);
});

test('footer HTML is byte-identical to official govukFooter output', () => {
  const model = buildFooterModel({
    xuiBaseUrl: 'https://manage-case.example'
  });

  assert.equal(renderFooter(model), renderGovukFooter(model));
});

test('renders no client-side language action in the footer', () => {
  const html = renderFooter(buildFooterModel({
    xuiBaseUrl: 'https://manage-case.example'
  }));

  assert.doesNotMatch(html, /<button|data-footer-action|toggle-language/);
  assert.match(html, /class="govuk-footer"/);
  assert.match(html, /href="https:\/\/manage-case\.example\/accessibility"/);
  assert.match(html, /target="_blank" rel="noreferrer noopener"/);
  assert.match(
    html,
    /Accessibility \(opens in new tab\)/
  );
  assert.doesNotMatch(html, /Open Government Licence/);
  assert.doesNotMatch(html, /Opens in a new window/i);
});

test('renders Site map after Get help with a GDS new-tab warning', () => {
  for (const [context, href] of [
    [{}, '/sitemap'],
    [{ xuiBaseUrl: 'https://manage-case.example/xui/' }, 'https://manage-case.example/xui/sitemap']
  ]) {
    const html = renderFooter(buildFooterModel(context));
    const links = [...html.matchAll(/<a\b[^>]*>[\s\S]*?<\/a>/g)].map(([link]) => link);
    const siteMapIndex = links.findIndex((link) => link.includes(`href="${href}"`));

    assert.ok(siteMapIndex > 0);
    assert.match(links[siteMapIndex - 1], /Get help \(opens in new tab\)/);
    assert.match(links[siteMapIndex], /target="_blank" rel="noreferrer noopener"/);
    assert.match(links[siteMapIndex], /Site map \(opens in new tab\)/);
  }
});

test('keeps header CSS in the shadow stylesheet only', async () => {
  const [globalCss, shadowCss] = await Promise.all([
    readFile(path.join(packageRoot, 'src', 'styles', 'ui-component-lib.css'), 'utf8'),
    readFile(path.join(packageRoot, 'src', 'styles', 'xui-header-shadow.css'), 'utf8')
  ]);

  assert.doesNotMatch(globalCss, /\.xui-header/);
  assert.doesNotMatch(globalCss, /ui-component-lib-footer|hmcts-footer/);
  assert.doesNotMatch(shadowCss, /phase-banner|search-form|action-link/);
});
