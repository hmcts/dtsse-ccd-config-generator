/**
 * All-macros render gate — every published Nunjucks macro must render with its
 * default model builder. Keeps page shells from regressing unnoticed.
 *
 * Coverage is checked against package.json "./nunjucks/.../macro.njk" exports
 * (and the macro names those files declare), so new published macros fail CI
 * until they are added here — even when they reuse an existing builder.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';
import nunjucks from 'nunjucks';
import { resolveGovukPaths } from '../lib/govuk-fixtures.mjs';
import * as packageApi from '../dist/index.js';

const packageRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const packageJson = JSON.parse(
  readFileSync(path.join(packageRoot, 'package.json'), 'utf8')
);
const { distRoot: govukDistRoot } = resolveGovukPaths();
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
      baseUrl: 'https://manage-case.example/',
      user: { roles: ['caseworker-civil'] }
    }),
    mustMatch: [/govuk-service-navigation--inverse/, /hmcts-xui-header/]
  },
  {
    name: 'hmctsManageCasesHeader',
    importPath: 'manage-cases-header/macro.njk',
    build: () => packageApi.buildHeaderModel({
      baseUrl: 'https://manage-case.example/',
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
    name: 'hmctsUiCaseDetails',
    importPath: 'case-details/macro.njk',
    build: () => packageApi.buildCaseDetailsModel({ caseReference: '1796744590535240' }),
    mustMatch: [/hmcts-ui-case-details/, /Case number: 1796-7445-9053-5240/]
  },
  {
    name: 'hmctsUiNoticeOfChange',
    importPath: 'notice-of-change/macro.njk',
    build: () => packageApi.buildNoticeOfChangeModel(),
    mustMatch: [/hmcts-ui-notice-of-change/, /Notice of change/]
  }
];

function publishedNunjucksExportPaths() {
  return Object.keys(packageJson.exports ?? {})
    .filter((key) => key.startsWith('./nunjucks/') && key.endsWith('/macro.njk'))
    .map((key) => key.slice('./nunjucks/'.length))
    .sort();
}

function declaredMacroNames(importPath) {
  const source = readFileSync(
    path.join(packageRoot, 'src', 'nunjucks', importPath),
    'utf8'
  );
  return [...source.matchAll(/\{%\s*macro\s+([A-Za-z0-9_]+)\s*\(/g)]
    .map((match) => match[1])
    .sort();
}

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

test('all-macros gate covers every package.json nunjucks export', () => {
  const exportPaths = publishedNunjucksExportPaths();
  const coveredPaths = [...new Set(PUBLISHED_MACROS.map((macro) => macro.importPath))]
    .sort();

  assert.deepEqual(
    coveredPaths,
    exportPaths,
    'PUBLISHED_MACROS importPath list must match package.json ./nunjucks/*/macro.njk exports'
  );

  for (const exportPath of exportPaths) {
    const declared = declaredMacroNames(exportPath);
    const gated = PUBLISHED_MACROS
      .filter((macro) => macro.importPath === exportPath)
      .map((macro) => macro.name)
      .sort();

    assert.deepEqual(
      gated,
      declared,
      `${exportPath} declares macros ${declared.join(', ')} but gate covers ${gated.join(', ') || '(none)'}`
    );
  }
});

test('all-macros gate lists every published package export builder', () => {
  const builders = Object.keys(packageApi).filter((key) => key.startsWith('build')).sort();
  assert.deepEqual(builders, [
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
  ]);
});
