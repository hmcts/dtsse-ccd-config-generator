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
const {
  buildCreateCaseModel,
  buildFooterModel,
  buildHeaderModel,
  buildMyWorkModel,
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

function renderMyWork(model) {
  return nunjucksEnvironment.renderString(
    '{% from "my-work/macro.njk" import hmctsUiMyWork %}{{ hmctsUiMyWork(model) }}',
    { model }
  );
}

function renderCreateCase(model) {
  return nunjucksEnvironment.renderString(
    '{% from "create-case/macro.njk" import hmctsUiCreateCase %}{{ hmctsUiCreateCase(model) }}',
    { model }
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

test('exports only the five model builders at runtime', () => {
  assert.deepEqual(
    Object.keys(packageApi).sort(),
    [
      'buildCreateCaseModel',
      'buildFooterModel',
      'buildHeaderModel',
      'buildMyWorkModel',
      'buildWorkbasketFiltersModel'
    ]
  );
});

test('provides the same reduced CommonJS API', () => {
  const commonJsApi = require('../dist/cjs/index.js');

  assert.deepEqual(
    Object.keys(commonJsApi).sort(),
    [
      'buildCreateCaseModel',
      'buildFooterModel',
      'buildHeaderModel',
      'buildMyWorkModel',
      'buildWorkbasketFiltersModel'
    ]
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

test('renders Manage Cases chrome with inverse service navigation and search', () => {
  const html = renderHeader(buildHeader(['pui-case-manager']));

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

test('footer uses official govukFooter chrome with GDS new-tab link pattern', () => {
  const model = buildFooterModel({
    xuiBaseUrl: 'https://manage-case.example'
  });
  const html = renderFooter(model);

  assert.match(html, /class="govuk-footer"/);
  assert.match(html, /govuk-footer__crown|govuk-footer__copyright-logo/);
  assert.notEqual(html, renderGovukFooter(model));
});

test('renders no client-side language action in the footer', () => {
  const html = renderFooter(buildFooterModel({
    xuiBaseUrl: 'https://manage-case.example'
  }));

  assert.doesNotMatch(html, /<button|data-footer-action|toggle-language/);
  assert.match(html, /class="govuk-footer"/);
  assert.match(html, /href="https:\/\/manage-case\.example\/accessibility"/);
  assert.match(html, /target="_blank" rel="noreferrer noopener"/);
  assert.match(html, /The following links open in a new tab/);
  assert.match(
    html,
    /Accessibility<span class="govuk-visually-hidden"> \(opens in new tab\)<\/span>/
  );
  assert.doesNotMatch(html, /Open Government Licence/);
  assert.doesNotMatch(html, /Opens in a new window/i);
  assert.doesNotMatch(html, /Accessibility \(opens in new tab\)(?!<span)/);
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
    assert.match(links[siteMapIndex - 1], /Get help<span class="govuk-visually-hidden"> \(opens in new tab\)<\/span>/);
    assert.match(links[siteMapIndex], /target="_blank" rel="noreferrer noopener"/);
    assert.match(links[siteMapIndex], /Site map<span class="govuk-visually-hidden"> \(opens in new tab\)<\/span>/);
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
  assert.doesNotMatch(globalCss, /hmcts-ui-workbasket-filters/);
  assert.doesNotMatch(shadowCss, /\.xui-header\s*\{/);
  assert.match(overridesCss, /\.hmcts-xui-header__case-reference-search/);
  assert.match(overridesCss, /\.hmcts-xui-header\.govuk-service-navigation--inverse/);
  assert.match(overridesCss, /\.hmcts-ui-workbasket-filters__panel/);
  assert.match(overridesCss, /\.hmcts-ui-my-work__section-heading/);
});

test('renders My work with GOV.UK tabs and MoJ sortable tables', () => {
  const model = buildMyWorkModel();
  const html = renderMyWork(model);

  assert.match(html, /class="hmcts-ui-my-work"/);
  assert.match(html, />\s*My work\s*</);
  assert.match(html, /Show work filter/);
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
    showFilterButtonText: 'Show filters',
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
  assert.match(html, /Show filters/);
  assert.match(html, /Only tab/);
  assert.match(html, />\s*Alpha\s*</);
  assert.doesNotMatch(html, /My tasks/);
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
