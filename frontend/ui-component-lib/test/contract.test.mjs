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

function renderGovukHeader(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/header/macro.njk" import govukHeader %}{{ govukHeader(params) }}',
    { params }
  );
}

function renderGovukPhaseBanner(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/phase-banner/macro.njk" import govukPhaseBanner %}{{ govukPhaseBanner(params) }}',
    { params }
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
  assert.equal(model.header.homepageUrl, model.title.href);
  assert.equal(model.serviceNavigation.serviceUrl, model.title.href);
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

test('includes default phase banner with overridable feedback URL', () => {
  const model = buildHeader(['caseworker-civil']);

  assert.equal(model.phaseBanner.tag.text, 'Beta');
  assert.match(
    model.phaseBanner.html,
    /href="\/feedback">feedback<\/a>/
  );

  const custom = buildHeader(['caseworker-civil'], {
    feedbackUrl: 'https://example.com/feedback'
  });
  assert.match(
    custom.phaseBanner.html,
    /href="https:\/\/example\.com\/feedback">feedback<\/a>/
  );

  const query = buildHeader(['caseworker-civil'], {
    feedbackUrl: '/feedback?source=xui&utm=1'
  });
  assert.match(
    query.phaseBanner.html,
    /href="\/feedback\?source=xui&amp;utm=1">feedback<\/a>/
  );

  const hostile = buildHeader(['caseworker-civil'], {
    feedbackUrl: '/feedback" onclick="alert(1)'
  });
  assert.match(
    hostile.phaseBanner.html,
    /href="\/feedback&quot; onclick=&quot;alert\(1\)">feedback<\/a>/
  );
  assert.doesNotMatch(hostile.phaseBanner.html, /onclick="/);

  const blank = buildHeader(['caseworker-civil'], {
    feedbackUrl: '   '
  });
  assert.match(
    blank.phaseBanner.html,
    /href="\/feedback">feedback<\/a>/
  );
});

test('includes default case reference search resolved against XUI', () => {
  const model = buildHeader(['caseworker-civil']);

  assert.equal(
    model.caseReferenceSearch.action,
    'https://manage-case.example/xui/cases/case-search'
  );
  assert.equal(model.caseReferenceSearch.method, 'get');
  assert.equal(
    model.caseReferenceSearch.input.label.text,
    '16-digit case reference:'
  );
  assert.equal(model.caseReferenceSearch.button.text, 'Find');
  assert.equal(
    model.caseReferenceSearch.button.classes,
    'govuk-button--secondary'
  );
});

test('keeps phase banner and case search for signed-out users', () => {
  const signedOut = buildHeader([]);

  assert.equal(signedOut.phaseBanner.tag.text, 'Beta');
  assert.equal(
    signedOut.caseReferenceSearch.input.label.text,
    '16-digit case reference:'
  );
  assert.match(
    signedOut.caseReferenceSearch.action,
    /\/cases\/case-search$/
  );
});

test('maps themes to service names without crest asset paths', () => {
  assert.equal(
    buildHeader(['caseworker-civil']).serviceNavigation.serviceName,
    'Manage Cases'
  );
  assert.equal(
    buildHeader(['pui-case-manager']).serviceNavigation.serviceName,
    'Manage Cases'
  );
  assert.equal(
    buildHeader(['caseworker-divorce-judge']).serviceNavigation.serviceName,
    'Judicial Case Manager'
  );
  assert.equal(
    buildHeader(['caseworker-divorce-judge']).theme.logo,
    'judicial'
  );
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

test('renders GOV.UK header chrome with service navigation and search', () => {
  const html = renderHeader(buildHeader(['pui-case-manager']));

  assert.doesNotMatch(html, /shadowrootmode/);
  assert.match(html, /class="govuk-skip-link"/);
  assert.match(html, /class="govuk-header/);
  assert.match(html, /govuk-service-navigation/);
  assert.match(html, /govuk-phase-banner/);
  assert.match(html, /hmcts-xui-header__case-reference-search/);
  assert.match(html, /class="[^"]*govuk-input/);
  assert.match(html, /class="[^"]*govuk-button/);
  assert.match(html, />\s*Find\s*</);
  assert.match(html, /href="\/logout"/);
  assert.doesNotMatch(html, /href="#"/);
  assert.equal(
    (html.match(/aria-label="Menu"|govuk-service-navigation__wrapper/g) ?? []).length > 0,
    true
  );
  assert.equal(
    (html.match(/<nav\b[^>]*govuk-service-navigation/g) ?? []).length
      + (html.match(/govuk-service-navigation__wrapper/g) ?? []).length > 0,
    true
  );
});

test('renders service name from the resolved theme', () => {
  assert.match(
    renderHeader(buildHeader(['caseworker-civil'])),
    /Manage Cases/
  );
  assert.match(
    renderHeader(buildHeader(['caseworker-divorce-judge'])),
    /Judicial Case Manager/
  );
});

test('renders the case reference search form contract', () => {
  const model = buildHeader(['caseworker-civil']);
  const html = renderHeader(model);

  assert.match(
    html,
    new RegExp(
      `action="${model.caseReferenceSearch.action.replaceAll('/', '\\/')}"`
    )
  );
  assert.match(html, /method="get"/);
  assert.match(html, /16-digit case reference:/);
  assert.match(html, /name="caseReference"/);
  assert.match(html, /<button\b[^>]*>\s*Find\s*<\/button>/);
});

test('renders the phase banner contract', () => {
  const html = renderHeader(buildHeader(['caseworker-civil']));

  assert.match(html, /class="govuk-phase-banner govuk-width-container/);
  assert.doesNotMatch(
    html,
    /govuk-width-container">\s*<div class="govuk-phase-banner govuk-width-container/
  );
  assert.match(html, />\s*Beta\s*</);
  assert.match(html, /class="govuk-link"[^>]*>feedback</);
});

test('omits sign out for signed-out users but keeps chrome', () => {
  const html = renderHeader(buildHeader([]));

  assert.doesNotMatch(html, /href="\/logout"/);
  assert.match(html, /govuk-header/);
  assert.match(html, /govuk-phase-banner/);
  assert.match(html, /hmcts-xui-header__case-reference-search/);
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

test('govukHeader params render byte-identical to official macro', () => {
  const model = buildHeader(['caseworker-civil']);
  const composed = renderHeader(model);
  const official = renderGovukHeader(model.header);

  assert.equal(composed.includes(official.trim()), true);
  assert.equal(official, renderGovukHeader({ homepageUrl: model.header.homepageUrl }));
});

test('phase banner params render byte-identical to official macro', () => {
  const model = buildHeader(['caseworker-civil']);
  const composed = renderHeader(model);
  const official = renderGovukPhaseBanner(model.phaseBanner);

  assert.equal(composed.includes(official.trim()), true);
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

test('keeps header overrides out of the global package stylesheet', async () => {
  const [globalCss, shadowCss, overridesCss] = await Promise.all([
    readFile(path.join(packageRoot, 'src', 'styles', 'ui-component-lib.css'), 'utf8'),
    readFile(path.join(packageRoot, 'src', 'styles', 'xui-header-shadow.css'), 'utf8'),
    readFile(path.join(packageRoot, 'src', 'styles', 'govuk-overrides.css'), 'utf8')
  ]);

  assert.doesNotMatch(globalCss, /\.xui-header/);
  assert.doesNotMatch(globalCss, /phase-banner|case-reference-search/);
  assert.doesNotMatch(globalCss, /ui-component-lib-footer|hmcts-footer/);
  assert.doesNotMatch(shadowCss, /\.xui-header\s*\{/);
  assert.match(overridesCss, /\.hmcts-xui-header__case-reference-search/);
  assert.match(overridesCss, /\.hmcts-xui-header__end/);
});
