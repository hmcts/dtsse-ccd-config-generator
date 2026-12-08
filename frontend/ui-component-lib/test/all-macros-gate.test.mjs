/**
 * All-macros render gate — every published Nunjucks macro must render with its
 * default model builder. Keeps page shells from regressing unnoticed.
 */
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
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

const PUBLISHED_MACROS = [
  {
    name: 'hmctsXuiHeader',
    importPath: 'xui-header/macro.njk',
    build: () => packageApi.buildHeaderModel({
      xuiBaseUrl: 'https://manage-case.example/',
      user: { roles: ['caseworker-civil'] }
    }),
    mustMatch: [/govuk-service-navigation--inverse/, /hmcts-xui-header/]
  },
  {
    name: 'hmctsManageCasesHeader',
    importPath: 'manage-cases-header/macro.njk',
    build: () => packageApi.buildHeaderModel({
      baseUrl: '/',
      user: { roles: ['caseworker-civil'] }
    }),
    mustMatch: [/govuk-service-navigation--inverse/, /hmcts-xui-header/]
  },
  {
    name: 'hmctsUiFooter',
    importPath: 'footer/macro.njk',
    build: () => packageApi.buildFooterModel(),
    mustMatch: [/govuk-footer/, /Accessibility/]
  },
  {
    name: 'hmctsUiWorkbasketFilters',
    importPath: 'workbasket-filters/macro.njk',
    build: () => packageApi.buildWorkbasketFiltersModel(),
    mustMatch: [/hmcts-ui-workbasket-filters/, /Filters/]
  },
  {
    name: 'hmctsUiFiltersResultsPage',
    importPath: 'filters-results-page/macro.njk',
    build: () => packageApi.buildFiltersResultsPageModel({
      heading: 'Case list',
      resultsSummary: 'Showing 1 to 1 of 1 results',
      resultsTable: {
        head: [{ text: 'Case name' }],
        rows: [[{ text: 'Example' }]]
      }
    }),
    mustMatch: [/hmcts-ui-filters-results-page/, /govuk-table/, /Example/]
  },
  {
    name: 'hmctsUiMyWork',
    importPath: 'my-work/macro.njk',
    build: () => packageApi.buildMyWorkModel(),
    mustMatch: [/hmcts-ui-my-work/, /Work filter/, /My tasks/]
  },
  {
    name: 'hmctsUiAllWork',
    importPath: 'all-work/macro.njk',
    build: () => packageApi.buildAllWorkModel(),
    mustMatch: [/hmcts-ui-my-work/, /All work/, /Tasks/]
  },
  {
    name: 'hmctsUiSearchCases',
    importPath: 'search-cases/macro.njk',
    build: () => packageApi.buildSearchCasesModel(),
    mustMatch: [/hmcts-ui-search-cases/, /Search cases/]
  },
  {
    name: 'hmctsUiCreateCase',
    importPath: 'create-case/macro.njk',
    build: () => packageApi.buildCreateCaseModel(),
    mustMatch: [/hmcts-ui-create-case/, /data-create-case-cascade/]
  },
  {
    name: 'hmctsUiNoticeOfChange',
    importPath: 'notice-of-change/macro.njk',
    build: () => packageApi.buildNoticeOfChangeModel(),
    mustMatch: [/hmcts-ui-notice-of-change/, /Notice of change/]
  }
];

for (const macro of PUBLISHED_MACROS) {
  test(`all-macros gate: ${macro.name} renders with default builder`, () => {
    const model = macro.build();
    const html = nunjucksEnvironment.renderString(
      `{% from "${macro.importPath}" import ${macro.name} %}{{ ${macro.name}(model) }}`,
      { model }
    );

    assert.ok(html.length > 0, `${macro.name} produced empty HTML`);
    for (const pattern of macro.mustMatch) {
      assert.match(html, pattern, `${macro.name} missing ${pattern}`);
    }
  });
}

test('all-macros gate lists every published package export builder', () => {
  const builders = Object.keys(packageApi).filter((key) => key.startsWith('build')).sort();
  assert.deepEqual(builders, [
    'buildAllWorkModel',
    'buildCreateCaseModel',
    'buildFiltersResultsPageModel',
    'buildFooterModel',
    'buildHeaderModel',
    'buildMyWorkModel',
    'buildNoticeOfChangeModel',
    'buildSearchCasesModel',
    'buildWorkbasketFiltersModel'
  ]);
});
