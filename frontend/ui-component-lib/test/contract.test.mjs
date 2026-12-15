import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';
import nunjucks from 'nunjucks';
import * as packageApi from '../dist/index.js';
import {
  DEFAULT_CASE_RESULTS_SUMMARY,
  DEFAULT_CASE_RESULTS_TABLE,
  DEFAULT_FIND_CASE_FILTER_FIELDS,
  buildCaseResultsPagination
} from '../dist/filters/defaults.js';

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
const {
  buildAllWorkModel,
  buildCreateCaseModel,
  buildFiltersResultsPageModel,
  buildFooterModel,
  buildHeaderModel,
  buildMyWorkModel,
  buildNoticeOfChangeModel,
  buildSearchCasesModel,
  buildWorkbasketFiltersModel
} = packageApi;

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

function renderManageCasesHeader(model) {
  return nunjucksEnvironment.renderString(
    '{% from "manage-cases-header/macro.njk" import hmctsManageCasesHeader %}{{ hmctsManageCasesHeader(model) }}',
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

function renderGovukPhaseBanner(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/phase-banner/macro.njk" import govukPhaseBanner %}{{ govukPhaseBanner(params) }}',
    { params }
  );
}

function renderWorkbasketFilters(model) {
  return nunjucksEnvironment.renderString(
    '{% from "workbasket-filters/macro.njk" import hmctsUiWorkbasketFilters %}{{ hmctsUiWorkbasketFilters(model) }}',
    { model }
  );
}

function renderFiltersResultsPage(model) {
  return nunjucksEnvironment.renderString(
    '{% from "filters-results-page/macro.njk" import hmctsUiFiltersResultsPage %}{{ hmctsUiFiltersResultsPage(model) }}',
    { model }
  );
}

function renderGovukNotificationBanner(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/notification-banner/macro.njk" import govukNotificationBanner %}{{ govukNotificationBanner(params) }}',
    { params }
  );
}

function renderGovukTable(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/table/macro.njk" import govukTable %}{{ govukTable(params) }}',
    { params }
  );
}

function renderGovukPagination(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/pagination/macro.njk" import govukPagination %}{{ govukPagination(params) }}',
    { params }
  );
}

function renderMyWork(model) {
  return nunjucksEnvironment.renderString(
    '{% from "my-work/macro.njk" import hmctsUiMyWork %}{{ hmctsUiMyWork(model) }}',
    { model }
  );
}

function renderSearchCases(model) {
  return nunjucksEnvironment.renderString(
    '{% from "search-cases/macro.njk" import hmctsUiSearchCases %}{{ hmctsUiSearchCases(model) }}',
    { model }
  );
}

function renderCreateCase(model) {
  return nunjucksEnvironment.renderString(
    '{% from "create-case/macro.njk" import hmctsUiCreateCase %}{{ hmctsUiCreateCase(model) }}',
    { model }
  );
}

function renderGovukInput(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/input/macro.njk" import govukInput %}{{ govukInput(params) }}',
    { params }
  );
}

function renderGovukDateInput(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/date-input/macro.njk" import govukDateInput %}{{ govukDateInput(params) }}',
    { params }
  );
}

function renderGovukDetails(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/details/macro.njk" import govukDetails %}{{ govukDetails(params) }}',
    { params }
  );
}

function renderGovukSelect(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/select/macro.njk" import govukSelect %}{{ govukSelect(params) }}',
    { params }
  );
}

function renderGovukRadios(params) {
  return nunjucksEnvironment.renderString(
    '{% from "govuk/components/radios/macro.njk" import govukRadios %}{{ govukRadios(params) }}',
    { params }
  );
}

test('exports only the published model builders at runtime', () => {
  assert.deepEqual(
    Object.keys(packageApi).sort(),
    [
      'buildAllWorkModel',
      'buildCaseDetailsModel',
      'buildCreateCaseModel',
      'buildFiltersResultsPageModel',
      'buildFooterModel',
      'buildHeaderModel',
      'buildMyWorkModel',
      'buildNoticeOfChangeModel',
      'buildSearchCasesModel',
      'buildWorkbasketFiltersModel'
    ]
  );
});

test('provides the same reduced CommonJS API', () => {
  const commonJsApi = require('../dist/cjs/index.js');

  assert.deepEqual(
    Object.keys(commonJsApi).sort(),
    [
      'buildAllWorkModel',
      'buildCaseDetailsModel',
      'buildCreateCaseModel',
      'buildFiltersResultsPageModel',
      'buildFooterModel',
      'buildHeaderModel',
      'buildMyWorkModel',
      'buildNoticeOfChangeModel',
      'buildSearchCasesModel',
      'buildWorkbasketFiltersModel'
    ]
  );
});

test('centrally selects the header theme from roles', () => {
  assert.equal(buildHeader(['caseworker-civil']).theme.key, 'legalops');
  assert.equal(buildHeader(['caseworker-divorce-judge']).theme.key, 'judicial');
  assert.equal(buildHeader(['pui-case-manager']).theme.key, 'solicitor');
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
    buildHeader(['caseworker-divorce-judge']).theme.key,
    'judicial'
  );
});

test('accepts baseUrl alias and explicit relative root for non-ExUI hosts', () => {
  const viaBaseUrl = buildHeaderModel({
    baseUrl: 'https://manage-case.example/xui/',
    user: { roles: ['caseworker-civil'] }
  });
  assert.equal(
    viaBaseUrl.primaryNav.leftItems[0]?.href,
    'https://manage-case.example/xui/work/my-work/list'
  );

  const relative = buildHeaderModel({
    baseUrl: '/manage-cases',
    user: { roles: ['caseworker-civil'] }
  });
  assert.equal(relative.title.href, '/manage-cases/');
  assert.equal(
    relative.primaryNav.leftItems[0]?.href,
    '/manage-cases/work/my-work/list'
  );
  assert.equal(
    relative.caseReferenceSearch.action,
    '/manage-cases/cases/case-search'
  );

  const relativeRoot = buildHeaderModel({
    baseUrl: '/',
    user: { roles: ['caseworker-civil'] }
  });
  assert.equal(relativeRoot.title.href, '/');
  assert.equal(
    relativeRoot.primaryNav.leftItems[0]?.href,
    '/work/my-work/list'
  );

  assert.throws(
    () => buildHeaderModel({ user: { roles: ['caseworker-civil'] } }),
    /HeaderContext\.baseUrl is required/
  );
  assert.throws(
    () => buildHeaderModel({
      baseUrl: '',
      xuiBaseUrl: 'https://manage-case.example/',
      user: { roles: ['caseworker-civil'] }
    }),
    /HeaderContext\.baseUrl is required/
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

test('renders Manage Cases chrome with inverse service navigation and search', () => {
  const html = renderHeader(buildHeader(['pui-case-manager']));
  const aliased = renderManageCasesHeader(buildHeader(['pui-case-manager']));

  assert.equal(aliased, html);
  assert.doesNotMatch(html, /shadowrootmode/);
  assert.doesNotMatch(html, /class="govuk-header/);
  assert.doesNotMatch(html, /govuk-header__logo|govuk-logotype/);
  assert.match(html, /class="govuk-skip-link"/);
  assert.match(html, /govuk-service-navigation--inverse/);
  assert.match(html, /hmcts-xui-header/);
  assert.match(html, /govuk-phase-banner/);
  assert.match(html, /hmcts-xui-header__case-reference-search/);
  assert.match(html, /hmcts-xui-header__account/);
  assert.match(html, /class="[^"]*govuk-input/);
  assert.match(html, /class="[^"]*govuk-button/);
  assert.match(html, />\s*Find\s*</);
  assert.match(html, /href="\/logout"/);
  assert.doesNotMatch(html, /href="#"/);
  assert.equal(
    (html.match(/aria-label="Menu"|govuk-service-navigation__wrapper/g) ?? []).length > 0,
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

test('maps each theme to a body class, logo and service name', () => {
  const cases = [
    {
      roles: ['caseworker-divorce-judge'],
      key: 'judicial',
      bodyClass: 'theme-judicial',
      logo: 'judicial',
      serviceName: 'Judicial Case Manager'
    },
    {
      roles: ['caseworker-civil'],
      key: 'legalops',
      bodyClass: 'theme-legalops',
      logo: 'none',
      serviceName: 'Manage Cases'
    },
    {
      roles: ['pui-case-manager', 'caseworker-divorce-solicitor'],
      key: 'solicitor',
      bodyClass: 'theme-solicitor',
      logo: 'myhmcts',
      serviceName: 'Manage Cases'
    }
  ];

  for (const expected of cases) {
    const model = buildHeader(expected.roles);
    assert.deepEqual(model.theme, {
      key: expected.key,
      bodyClass: expected.bodyClass,
      logo: expected.logo
    });
    assert.equal(model.serviceNavigation.serviceName, expected.serviceName);
  }
});

test('renders the theme logo in the service navigation start slot', () => {
  const judicial = renderHeader(buildHeader(['caseworker-divorce-judge']));
  assert.match(
    judicial,
    /<img class="hmcts-xui-header__logo hmcts-xui-header__logo--judicial" src="\/assets\/ui-component-lib\/images\/govuk-crest-jcm\.png" alt=""/
  );
  assert.doesNotMatch(judicial, /MyHMCTS/);

  const solicitor = renderHeader(buildHeader(['pui-case-manager']));
  assert.match(
    solicitor,
    /<span class="hmcts-xui-header__logo hmcts-xui-header__logo--myhmcts">MyHMCTS<\/span>/
  );
  assert.doesNotMatch(solicitor, /govuk-crest-jcm/);

  const legalOps = renderHeader(buildHeader(['caseworker-civil']));
  assert.doesNotMatch(legalOps, /hmcts-xui-header__logo/);

  // The logo comes before the service name, inside the official macro's container.
  assert.ok(
    solicitor.indexOf('hmcts-xui-header__logo') <
      solicitor.indexOf('govuk-service-navigation__service-name')
  );
});

test('renders no logo for a model without a theme', () => {
  const model = buildHeader(['caseworker-divorce-judge']);
  delete model.theme;
  const html = renderHeader(model);

  assert.doesNotMatch(html, /hmcts-xui-header__logo/);
  assert.match(html, /Judicial Case Manager/);
});

test('colours the header from the body theme class in govuk-overrides.css', async () => {
  const css = await readFile(
    path.join(packageRoot, 'src', 'styles', 'govuk-overrides.css'),
    'utf8'
  );

  assert.match(
    css,
    /\.theme-judicial \.hmcts-xui-header \{\s*--hmcts-xui-header-colour: #8d0f0e;/
  );
  assert.match(
    css,
    /\.theme-legalops \.hmcts-xui-header,\s*\.theme-solicitor \.hmcts-xui-header \{\s*--hmcts-xui-header-colour: #202020;/
  );
  assert.match(
    css,
    /\.hmcts-xui-header\.govuk-service-navigation--inverse \{\s*background-color: var\(--hmcts-xui-header-colour\);/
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
  assert.doesNotMatch(html, /hmcts-xui-header__account/);
  assert.match(html, /govuk-service-navigation--inverse/);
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

test('phase banner params render byte-identical to official macro', () => {
  const model = buildHeader(['caseworker-civil']);
  const composed = renderHeader(model);
  const official = renderGovukPhaseBanner(model.phaseBanner);

  assert.equal(composed.includes(official.trim()), true);
});

test('footer renders byte-identical to the official govukFooter macro', () => {
  for (const context of [{}, { xuiBaseUrl: 'https://manage-case.example' }]) {
    const model = buildFooterModel(context);

    assert.equal(renderFooter(model), renderGovukFooter(model));
  }
});

test('footer support links match the Design System "Footer with links" example', () => {
  const html = renderFooter(buildFooterModel({
    xuiBaseUrl: 'https://manage-case.example'
  }));
  const links = [...html.matchAll(/<a class="govuk-footer__link" href="([^"]+)">\s*([^<]+?)\s*<\/a>/g)]
    .map(([, href, text]) => [text, href]);

  assert.deepEqual(links, [
    ['Accessibility', 'https://manage-case.example/accessibility'],
    ['Terms and conditions', 'https://manage-case.example/terms-and-conditions'],
    ['Cookies', 'https://manage-case.example/cookies'],
    ['Privacy', 'https://manage-case.example/privacy-policy'],
    ['Get help', 'https://manage-case.example/get-help'],
    ['Site map', 'https://manage-case.example/sitemap']
  ]);
  assert.match(html, /<h2 class="govuk-visually-hidden">Support links<\/h2>/);
  assert.doesNotMatch(html, /target="_blank"|opens in (a )?new (tab|window)|govuk-footer__meta-custom/i);
  assert.doesNotMatch(html, /Open Government Licence/);
  assert.doesNotMatch(html, /<button|data-footer-action|toggle-language/);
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
  assert.doesNotMatch(globalCss, /hmcts-ui-workbasket-filters/);
  assert.doesNotMatch(shadowCss, /\.xui-header\s*\{/);
  assert.match(overridesCss, /\.hmcts-xui-header__case-reference-search/);
  assert.match(overridesCss, /\.hmcts-xui-header\.govuk-service-navigation--inverse/);
  assert.match(overridesCss, /\.hmcts-ui-workbasket-filters__panel/);
  assert.match(overridesCss, /\.hmcts-ui-my-work__section-heading/);
  // ExUI page width (live Manage Cases uses 1920px, not GOV.UK's 960px default).
  assert.match(overridesCss, /body\s+\.govuk-width-container/);
  assert.match(overridesCss, /max-width:\s*1920px/);
  // The page reflows like GOV.UK Frontend: no fixed minimum widths (WCAG 2.2 1.4.10).
  assert.doesNotMatch(overridesCss, /^\s+min-width:\s*[1-9]/m);
  assert.match(overridesCss, /@media \(min-width: 40\.0625em\)/);
});

test('renders My work with GOV.UK tabs and MoJ sortable tables', () => {
  const model = buildMyWorkModel();
  const html = renderMyWork(model);

  assert.match(html, /class="hmcts-ui-my-work"/);
  assert.match(html, />\s*My work\s*</);
  assert.match(html, /Work filter/);
  assert.match(html, /govuk-details/);
  assert.match(html, /id="work-filter-location"/);
  assert.match(html, /All locations/);
  assert.match(html, /href="\/work\/my-work\/list"/);
  assert.doesNotMatch(html, /type="reset"/);

  const customButtons = nunjucksEnvironment.renderString(
    '{% from "my-work/macro.njk" import hmctsUiMyWork %}{{ hmctsUiMyWork(model) }}',
    {
      model: buildMyWorkModel({
        workFilter: {
          applyButton: {
            text: 'Go',
            classes: 'govuk-button--warning',
            attributes: { 'data-apply': '1' }
          },
          resetButton: {
            text: 'Clear',
            href: '/cleared',
            attributes: { 'data-reset': '1' }
          }
        }
      })
    }
  );
  assert.match(customButtons, /data-apply="1"/);
  assert.match(customButtons, /data-reset="1"/);
  assert.match(customButtons, /govuk-button--warning/);
  assert.match(html, /data-module="govuk-tabs"/);
  assert.match(html, /My tasks/);
  assert.match(html, /Available tasks/);
  assert.match(html, /My cases/);
  assert.match(html, /My access/);
  assert.match(html, /hmcts-ui-my-work__section-heading/);
  assert.match(html, /data-module="moj-sortable-table"/);
  assert.match(html, /aria-sort="none"/);
  assert.match(html, /class="[^"]*govuk-table/);
  assert.match(html, /You have no assigned cases/);
  assert.match(html, /Cases you have been granted access to are displayed here/);
  assert.match(html, /There are no available tasks/);
  assert.match(html, /Smith &amp; Jones|Smith & Jones/);
});

test('My work progressive enhancement keeps section headings for no-JS', () => {
  const html = renderMyWork(buildMyWorkModel());

  assert.match(html, /class="govuk-heading-l hmcts-ui-my-work__section-heading">My tasks</);
  assert.match(html, /class="govuk-heading-l hmcts-ui-my-work__section-heading">Available tasks</);
  assert.match(html, /class="govuk-heading-l hmcts-ui-my-work__section-heading">My cases</);
  assert.match(html, /class="govuk-heading-l hmcts-ui-my-work__section-heading">My access</);
});

test('My work honours heading and section overrides', () => {
  const model = buildMyWorkModel({
    heading: 'Work queue',
    workFilter: { detailsSummaryText: 'Location filter' },
    sections: [
      {
        id: 'only-tab',
        label: 'Only tab',
        table: {
          caption: 'Only tab',
          attributes: { 'data-module': 'moj-sortable-table' },
          head: [{ text: 'Name', attributes: { 'aria-sort': 'none' } }],
          rows: [[{ text: 'Alpha' }]]
        }
      }
    ]
  });
  const html = renderMyWork(model);

  assert.match(html, />\s*Work queue\s*</);
  assert.match(html, /Location filter/);
  assert.match(html, /Only tab/);
  assert.match(html, />\s*Alpha\s*</);
  assert.doesNotMatch(html, /My tasks/);
});

test('renders All work with Tasks and Cases tabs', () => {
  const html = nunjucksEnvironment.renderString(
    '{% from "all-work/macro.njk" import hmctsUiAllWork %}{{ hmctsUiAllWork(model) }}',
    {
      model: buildAllWorkModel({
        sections: [
          {
            id: 'all-tasks',
            label: 'Tasks',
            table: {
              caption: 'Tasks',
              attributes: { 'data-module': 'moj-sortable-table' },
              head: [{ text: 'Case name' }],
              rows: [[{ text: 'Williams' }]]
            }
          },
          {
            id: 'all-cases',
            label: 'Cases',
            table: {
              caption: 'Cases',
              attributes: { 'data-module': 'moj-sortable-table' },
              head: [{ text: 'Case name' }],
              rows: [],
              emptyMessage: 'There are no cases matching your filters.'
            }
          }
        ]
      })
    }
  );

  assert.match(html, />\s*All work\s*</);
  assert.match(html, /Tasks/);
  assert.match(html, /Cases/);
  assert.match(html, /Williams/);
  assert.match(html, /action="\/work\/all-work\/tasks"/);
  assert.match(html, /href="\/work\/all-work\/tasks"/);
});

test('renders Notice of change from official GOV.UK macros', () => {
  const html = nunjucksEnvironment.renderString(
    '{% from "notice-of-change/macro.njk" import hmctsUiNoticeOfChange %}{{ hmctsUiNoticeOfChange(model) }}',
    { model: buildNoticeOfChangeModel({ caseReferenceValue: '1111222233334444' }) }
  );

  assert.match(html, /class="[^"]*hmcts-ui-notice-of-change/);
  assert.match(html, />\s*Notice of change\s*</);
  assert.match(html, /id="noc-case-reference"/);
  assert.match(html, /value="1111222233334444"/);
  assert.match(html, />\s*Continue\s*</);
  assert.match(html, /action="\/noc"/);
  assert.match(html, /method="post"/);
});

test('renders workbasket filters from official GOV.UK macros', () => {
  const model = buildWorkbasketFiltersModel();
  const html = renderWorkbasketFilters(model);

  assert.match(html, /class="hmcts-ui-workbasket-filters"/);
  assert.match(html, /id="workbasket-filters"/);
  assert.match(html, /id="workbasket-filters-heading"/);
  assert.match(html, />\s*Filters\s*</);
  assert.match(html, /Hide filter/);
  assert.match(html, /Show filter/);
  assert.match(html, />\s*Apply\s*</);
  assert.match(html, />\s*Reset\s*</);
  assert.match(html, />\s*Back to top\s*</);
  assert.match(html, /class="[^"]*govuk-select/);
  assert.match(html, /class="[^"]*govuk-radios/);
  assert.match(html, /Application type/);
  assert.doesNotMatch(html, />applicationType</);
  assert.match(html, /Sole Application/);
  assert.match(html, /Joint Application/);
  assert.match(html, /name="jurisdiction"/);
  assert.match(html, /name="case-type"/);
  assert.match(html, /name="state"/);
  assert.match(html, /name="applicationType"/);
  assert.match(html, /govuk-button--secondary/);
  assert.match(html, /aria-controls="workbasket-filters"/);
  assert.match(html, /aria-expanded="true"/);
});

test('workbasket select and radios fields match official macros byte-for-byte', () => {
  const model = buildWorkbasketFiltersModel({
    fields: [
      {
        kind: 'select',
        id: 'wb-jurisdiction',
        name: 'jurisdiction',
        label: 'Jurisdiction',
        value: 'DIVORCE',
        items: [
          { value: 'DIVORCE', text: 'Family Divorce' },
          { value: 'SSCS', text: 'Social Security and Child Support' }
        ]
      },
      {
        kind: 'radios',
        id: 'wb-application-type',
        name: 'applicationType',
        label: 'Application type',
        value: 'soleApplication',
        items: [
          { value: 'soleApplication', text: 'Sole Application' },
          { value: 'jointApplication', text: 'Joint Application' }
        ]
      }
    ]
  });

  const selectField = model.fields.find((field) => field.kind === 'select');
  const radiosField = model.fields.find((field) => field.kind === 'radios');
  assert.ok(selectField?.kind === 'select');
  assert.ok(radiosField?.kind === 'radios');

  const html = renderWorkbasketFilters(model);
  assert.ok(html.includes(renderGovukSelect(selectField.select).trim()));
  assert.ok(html.includes(renderGovukRadios(radiosField.radios).trim()));
});

test('workbasket filters honour visibility and copy overrides', () => {
  const model = buildWorkbasketFiltersModel({
    visible: false,
    heading: 'Case filters',
    panelId: 'case-filters',
    hideButtonText: 'Hide filters',
    showButtonText: 'Show filters',
    applyButtonText: 'Search',
    resetButtonText: 'Clear',
    backToTopText: 'Top',
    backToTopHref: '#main',
    form: { method: 'post', action: '/search' },
    fields: []
  });
  const html = renderWorkbasketFilters(model);

  assert.match(html, /id="case-filters"/);
  assert.match(html, />\s*Case filters\s*</);
  assert.match(html, /Hide filters/);
  assert.match(html, /Show filters/);
  assert.match(html, />\s*Search\s*</);
  assert.match(html, />\s*Clear\s*</);
  assert.match(html, />\s*Top\s*</);
  assert.match(html, /href="#main"/);
  assert.match(html, /method="post"/);
  assert.match(html, /action="\/search"/);
  assert.match(html, /aria-expanded="false"/);
  assert.match(html, /id="case-filters"[^>]*hidden/);
});

test('workbasket filters can omit Back to top', () => {
  const html = renderWorkbasketFilters(
    buildWorkbasketFiltersModel({ showBackToTop: false })
  );

  assert.doesNotMatch(html, /Back to top/);
  assert.doesNotMatch(html, /hmcts-ui-workbasket-filters__footer/);
});

test('filters results page uses Design System one-third / two-thirds grid', () => {
  const model = buildFiltersResultsPageModel({
    heading: 'Case list',
    notificationBanner: {
      titleText: 'No cases found',
      text: 'Try using different filters.'
    }
  });
  const html = renderFiltersResultsPage(model);

  assert.match(html, /class="hmcts-ui-filters-results-page"/);
  assert.match(html, /class="govuk-heading-xl">\s*Case list\s*</);
  assert.match(html, /class="govuk-grid-row"/);
  assert.match(html, /class="govuk-grid-column-one-third"/);
  assert.match(html, /class="govuk-grid-column-two-thirds"/);
  assert.match(html, /class="hmcts-ui-workbasket-filters"/);
  assert.match(html, /data-module="govuk-notification-banner"/);
  assert.match(html, /No cases found/);
  assert.match(html, /Try using different filters/);
  assert.ok(
    html.includes(renderGovukNotificationBanner(model.notificationBanner).trim())
  );
});

test('filters results page renders govukTable and govukPagination for case rows', () => {
  const model = buildFiltersResultsPageModel({
    heading: 'Case list',
    notificationBanner: {
      titleText: 'No cases found',
      text: 'Try using different filters.'
    },
    resultsSummary: 'Showing 1 to 2 of 2 results',
    resultsTable: {
      caption: 'Case list results',
      captionClasses: 'govuk-table__caption--m',
      firstCellIsHeader: true,
      head: [
        { text: 'Case reference' },
        { text: 'State' }
      ],
      rows: [
        [
          {
            html: '<a class="govuk-link" href="/cases/1">1662-0175-4350-0259</a>'
          },
          { text: 'Submitted' }
        ],
        [
          {
            html: '<a class="govuk-link" href="/cases/2">1662-0175-4350-0260</a>'
          },
          { text: 'Draft' }
        ]
      ]
    },
    pagination: {
      next: { href: '/cases?page=2' },
      items: [
        { number: 1, href: '/cases?page=1', current: true },
        { number: 2, href: '/cases?page=2' }
      ]
    }
  });
  const html = renderFiltersResultsPage(model);

  assert.match(html, /Showing 1 to 2 of 2 results/);
  assert.match(html, /class="govuk-table"/);
  assert.match(html, /Case list results/);
  assert.match(html, /Case reference/);
  assert.match(html, /1662-0175-4350-0259/);
  assert.match(html, /Submitted/);
  assert.match(html, /class="govuk-pagination"/);
  assert.match(html, /href="\/cases\?page=2"/);
  assert.doesNotMatch(html, /govuk-notification-banner/);
  assert.ok(html.includes(renderGovukTable(model.resultsTable).trim()));
  assert.ok(html.includes(renderGovukPagination(model.pagination).trim()));
});

test('filters results page keeps empty banner when results table has no rows', () => {
  const model = buildFiltersResultsPageModel({
    heading: 'Case list',
    notificationBanner: {
      titleText: 'No cases found',
      text: 'Try using different filters.'
    },
    resultsTable: {
      caption: 'Case list results',
      head: [{ text: 'Case reference' }],
      rows: []
    },
    pagination: {
      items: [{ number: 1, href: '/cases?page=1', current: true }]
    }
  });
  const html = renderFiltersResultsPage(model);

  assert.match(html, /data-module="govuk-notification-banner"/);
  assert.doesNotMatch(html, /class="govuk-table"/);
  assert.doesNotMatch(html, /class="govuk-pagination"/);
});

test('Find case page model reuses filters without State or Back to top', () => {
  const model = buildFiltersResultsPageModel({
    heading: 'Search',
    filters: buildWorkbasketFiltersModel({
      form: { action: '/cases/case-search' },
      fields: DEFAULT_FIND_CASE_FILTER_FIELDS,
      showBackToTop: false
    }),
    resultsSummary: DEFAULT_CASE_RESULTS_SUMMARY,
    resultsTable: DEFAULT_CASE_RESULTS_TABLE,
    pagination: buildCaseResultsPagination('/cases/case-search')
  });
  const html = renderFiltersResultsPage(model);

  assert.match(html, /class="govuk-heading-xl">\s*Search\s*</);
  assert.match(html, /name="jurisdiction"/);
  assert.match(html, /name="case-type"/);
  assert.match(html, /name="applicationType"/);
  assert.doesNotMatch(html, /name="state"/);
  assert.doesNotMatch(html, /Back to top/);
  assert.doesNotMatch(html, /govuk-notification-banner/);
  assert.match(html, /class="govuk-grid-column-one-third"/);
  assert.match(html, /class="govuk-grid-column-two-thirds"/);
  assert.match(html, /Showing 1 to 3 of 3 results/);
  assert.match(html, /class="govuk-table"/);
  assert.match(html, /class="govuk-pagination"/);
  assert.match(html, /href="\/cases\/case-search\?page=2"/);
  assert.ok(html.includes(renderGovukTable(model.resultsTable).trim()));
  assert.ok(html.includes(renderGovukPagination(model.pagination).trim()));
});

test('renders Search cases from official GOV.UK macros in a two-thirds layout', () => {
  const model = buildSearchCasesModel();
  const html = renderSearchCases(model);

  assert.match(html, /class="hmcts-ui-search-cases"/);
  assert.match(html, /class="govuk-grid-row"/);
  assert.match(html, /class="govuk-grid-column-two-thirds"/);
  assert.match(html, /class="govuk-heading-xl">\s*Search cases\s*</);
  assert.match(html, /Using partial information to search for a case/);
  assert.match(html, /Search for at least one of the following to find a case:/);
  assert.match(html, /16-digit case reference/);
  assert.match(html, /Other reference/);
  assert.match(html, /National Insurance number/);
  assert.match(html, />\s*Name\s*</);
  assert.match(html, /First line of address/);
  assert.match(html, />\s*Postcode\s*</);
  assert.match(html, /govuk-input--width-10/);
  assert.match(html, /Email address/);
  assert.match(html, /type="email"/);
  assert.match(html, /Date of birth/);
  assert.match(html, /Date of death/);
  assert.match(html, /name="date-of-birth-day"/);
  assert.match(html, /name="date-of-death-year"/);
  assert.match(html, />\s*Services\s*</);
  assert.match(html, /selected>\s*All\s*</);
  assert.match(html, />\s*Search\s*</);
  assert.match(html, /class="govuk-details"/);
  assert.match(html, /class="[^"]*govuk-date-input/);
  assert.match(html, /class="[^"]*govuk-select/);
});

test('Search cases fields match official macros byte-for-byte', () => {
  const model = buildSearchCasesModel({
    values: {
      caseReference: '1234567890123456',
      email: 'a@example.com',
      dateOfBirth: { day: '1', month: '2', year: '1990' }
    },
    serviceValue: 'DIVORCE'
  });
  const html = renderSearchCases(model);

  assert.ok(html.includes(renderGovukDetails(model.details).trim()));
  assert.ok(html.includes(renderGovukInput(model.caseReference).trim()));
  assert.ok(html.includes(renderGovukInput(model.email).trim()));
  assert.ok(html.includes(renderGovukDateInput(model.dateOfBirth).trim()));
  assert.ok(html.includes(renderGovukSelect(model.services).trim()));
  assert.match(html, /selected>\s*Family Divorce\s*</);
});

test('Search cases honours heading, form, copy, and value overrides', () => {
  const model = buildSearchCasesModel({
    heading: 'Find cases',
    intro: 'Enter what you know.',
    detailsSummaryText: 'Tips',
    detailsText: 'Partial matches are allowed.',
    searchButtonText: 'Go',
    form: { method: 'post', action: '/cases/search' },
    serviceItems: [
      { value: '', text: 'Any' },
      { value: 'X', text: 'Example' }
    ],
    serviceValue: 'X',
    values: {
      name: 'Ada Lovelace',
      postcode: 'SW1A 1AA',
      dateOfDeath: { day: '10', month: '11', year: '1852' }
    }
  });
  const html = renderSearchCases(model);

  assert.match(html, /class="govuk-heading-xl">\s*Find cases\s*</);
  assert.match(html, /Enter what you know/);
  assert.match(html, />\s*Tips\s*</);
  assert.match(html, /Partial matches are allowed/);
  assert.match(html, />\s*Go\s*</);
  assert.match(html, /method="post"/);
  assert.match(html, /action="\/cases\/search"/);
  assert.match(html, /value="Ada Lovelace"/);
  assert.match(html, /value="SW1A 1AA"/);
  assert.match(html, /name="date-of-death-day"[^>]*value="10"/);
  assert.match(html, /selected>\s*Example\s*</);
});

test('renders Create Case from official GOV.UK macros with dependent disabled selects', () => {
  const model = buildCreateCaseModel({
    jurisdictionValue: 'DIVORCE'
  });
  const html = renderCreateCase(model);

  assert.match(html, /class="hmcts-ui-create-case"/);
  assert.match(html, /data-module="hmcts-ui-create-case"/);
  assert.match(html, /class="govuk-heading-l">\s*Create Case\s*</);
  assert.match(html, /name="jurisdiction"/);
  assert.match(html, /name="case-type"/);
  assert.match(html, /name="event"/);
  assert.match(html, /Family Divorce/);
  assert.match(html, /Simple e2e case type/);
  assert.match(html, /--Select a value--/);
  assert.match(html, />\s*Start\s*</);
  assert.match(html, /data-create-case-field="jurisdiction"/);
  assert.match(html, /data-create-case-field="case-type"/);
  assert.match(html, /data-create-case-field="event"/);
  assert.match(html, /data-create-case-cascade/);
  assert.match(html, /data-create-case-placeholder/);

  // Jurisdiction chosen → Case type enabled; Event still disabled.
  assert.equal(model.caseType.disabled, undefined);
  assert.equal(model.event.disabled, true);
  assert.match(html, /id="create-case-event"[^>]*\sdisabled/);
  assert.doesNotMatch(html, /id="create-case-case-type"[^>]*\sdisabled/);
});

test('Create Case disables Case type and Event when no jurisdiction is selected', () => {
  const model = buildCreateCaseModel();
  const html = renderCreateCase(model);

  assert.equal(model.caseType.disabled, true);
  assert.equal(model.event.disabled, true);
  assert.equal(model.caseType.items.length, 1);
  assert.equal(model.caseType.items[0].text, '--Select a value--');
  assert.match(html, /id="create-case-case-type"[^>]*\sdisabled/);
  assert.match(html, /id="create-case-event"[^>]*\sdisabled/);
});

test('Create Case enables Event once Case type is selected', () => {
  const model = buildCreateCaseModel({
    jurisdictionValue: 'DIVORCE',
    caseTypeValue: 'SIMPLE_E2E'
  });
  const html = renderCreateCase(model);

  assert.equal(model.caseType.disabled, undefined);
  assert.equal(model.event.disabled, undefined);
  assert.match(html, /Create case/);
  assert.match(html, /Create draft/);
  assert.doesNotMatch(html, /id="create-case-event"[^>]*\sdisabled/);
  assert.match(
    html,
    /selected>\s*Simple e2e case type\s*</
  );
});

test('Create Case select fields match official macros byte-for-byte', () => {
  const model = buildCreateCaseModel({
    jurisdictionValue: 'DIVORCE',
    caseTypeValue: 'SIMPLE_E2E',
    eventValue: 'createCase'
  });
  const html = renderCreateCase(model);

  assert.ok(html.includes(renderGovukSelect(model.jurisdiction).trim()));
  assert.ok(html.includes(renderGovukSelect(model.caseType).trim()));
  assert.ok(html.includes(renderGovukSelect(model.event).trim()));
});

test('Create Case honours heading, form, copy, and cascade overrides', () => {
  const model = buildCreateCaseModel({
    heading: 'Start a case',
    startButtonText: 'Continue',
    placeholderText: 'Choose…',
    form: { method: 'post', action: '/create' },
    jurisdictionId: 'jur',
    caseTypeId: 'ct',
    eventId: 'ev',
    jurisdictions: [{ value: 'X', text: 'Example' }],
    caseTypesByJurisdiction: {
      X: [{ value: 'Y', text: 'Example type' }]
    },
    eventsByCaseType: {
      Y: [{ value: 'Z', text: 'Example event' }]
    },
    jurisdictionValue: 'X',
    caseTypeValue: 'Y',
    eventValue: 'Z'
  });
  const html = renderCreateCase(model);

  assert.match(html, /class="govuk-heading-l">\s*Start a case\s*</);
  assert.match(html, /method="post"/);
  assert.match(html, /action="\/create"/);
  assert.match(html, />\s*Continue\s*</);
  assert.match(html, /Choose…/);
  assert.match(html, /id="jur"/);
  assert.match(html, /id="ct"/);
  assert.match(html, /id="ev"/);
  assert.match(html, /Example type/);
  assert.match(html, /Example event/);
  assert.deepEqual(model.cascade.caseTypesByJurisdiction.X, [
    { value: 'Y', text: 'Example type' }
  ]);
});

test('links My work cells that carry an href and leaves the rest as text', () => {
  const model = buildMyWorkModel({
    sections: [
      {
        id: 'my-tasks',
        label: 'My tasks',
        table: {
          caption: 'My tasks',
          attributes: {},
          head: [{ text: 'Case name' }, { text: 'Task' }],
          rows: [[
            { text: 'Smith & Jones', href: '/cases/case-details/1662-0175-4350-0259', attributes: { 'data-sort-value': 'Smith & Jones' } },
            { text: 'Review application' }
          ]]
        }
      }
    ]
  });
  assert.equal(model.sections[0].table.rows[0][0].href, '/cases/case-details/1662-0175-4350-0259');
  assert.equal('href' in model.sections[0].table.rows[0][1], false);

  const html = nunjucksEnvironment.renderString(
    '{% from "my-work/macro.njk" import hmctsUiMyWork %}{{ hmctsUiMyWork(model) }}',
    { model }
  );
  assert.match(
    html,
    /<td class="govuk-table__cell"\s+data-sort-value="Smith &amp; Jones"><a class="govuk-link" href="\/cases\/case-details\/1662-0175-4350-0259">Smith &amp; Jones<\/a><\/td>/
  );
  assert.match(html, /<td class="govuk-table__cell">Review application<\/td>/);
});
