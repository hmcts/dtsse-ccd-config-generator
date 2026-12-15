import assert from 'node:assert/strict';
import test from 'node:test';
import { buildFooterModel } from '../dist/footer/model.js';
import {
  linkTextForNewTab,
  resolveFooterMetaItems
} from '../dist/footer/model.js';
import { FOOTER_OPENS_IN_NEW_TAB_SUFFIX } from '../dist/footer/defaults.js';
import {
  mergeMenuConfigs,
  resolveMenuConfig,
  selectMenuItems
} from '../dist/policy/menu-config.js';
import {
  filterNavItems,
  resolveNavItems,
  splitNavItems
} from '../dist/policy/navigation.js';
import { resolveTheme } from '../dist/policy/theme.js';
import {
  normaliseBaseUrl,
  normaliseRequiredBaseUrl,
  resolveContextBaseUrl,
  resolveUrl
} from '../dist/urls.js';
import { buildHeaderModel } from '../dist/policy/model.js';
import {
  buildFiltersResultsPageModel,
  buildWorkbasketFiltersModel,
  mapWorkbasketFilterField
} from '../dist/filters/model.js';
import {
  DEFAULT_CASE_RESULTS_SUMMARY,
  DEFAULT_CASE_RESULTS_TABLE,
  DEFAULT_FIND_CASE_FILTER_FIELDS,
  buildCaseResultsPagination
} from '../dist/filters/defaults.js';
import { buildMyWorkModel } from '../dist/my-work/model.js';
import { buildAllWorkModel } from '../dist/all-work/model.js';
import { buildSearchCasesModel } from '../dist/search-cases/model.js';
import { buildCreateCaseModel } from '../dist/create-case/model.js';
import { buildNoticeOfChangeModel } from '../dist/notice-of-change/model.js';

test('normaliseRequiredBaseUrl rejects empty and whitespace values', () => {
  assert.throws(
    () => normaliseRequiredBaseUrl('', 'HeaderContext.xuiBaseUrl'),
    /is required/
  );
  assert.throws(
    () => normaliseRequiredBaseUrl('   ', 'FooterContext.xuiBaseUrl'),
    /is required/
  );
});

test('normaliseRequiredBaseUrl appends a trailing slash when missing', () => {
  assert.equal(
    normaliseRequiredBaseUrl('https://manage-case.example/xui', 'HeaderContext.xuiBaseUrl'),
    'https://manage-case.example/xui/'
  );
});

test('normaliseBaseUrl accepts relative and absolute bases and rejects blank or protocol-relative', () => {
  assert.equal(normaliseBaseUrl('/', 'HeaderContext.baseUrl'), '/');
  assert.equal(normaliseBaseUrl('/manage-cases', 'HeaderContext.baseUrl'), '/manage-cases/');
  assert.equal(normaliseBaseUrl('/manage-cases/', 'HeaderContext.baseUrl'), '/manage-cases/');
  assert.equal(
    normaliseBaseUrl('https://manage-case.example/xui', 'HeaderContext.baseUrl'),
    'https://manage-case.example/xui/'
  );
  assert.throws(
    () => normaliseBaseUrl(undefined, 'HeaderContext.baseUrl'),
    /HeaderContext\.baseUrl is required/
  );
  assert.throws(
    () => normaliseBaseUrl('  ', 'HeaderContext.baseUrl'),
    /HeaderContext\.baseUrl is required/
  );
  assert.throws(
    () => normaliseBaseUrl('//other.example', 'HeaderContext.baseUrl'),
    /absolute http\(s\) URL or a site-relative path/
  );
  assert.throws(
    () => normaliseBaseUrl('not a url', 'HeaderContext.baseUrl'),
    /absolute http\(s\) URL or a site-relative path/
  );
  assert.throws(
    () => normaliseBaseUrl('file:///tmp/xui', 'HeaderContext.baseUrl'),
    /must use http or https/
  );
});

test('resolveContextBaseUrl prefers baseUrl over xuiBaseUrl', () => {
  assert.equal(
    resolveContextBaseUrl(
      { baseUrl: '/app', xuiBaseUrl: 'https://manage-case.example/' },
      'HeaderContext.baseUrl',
      'HeaderContext.xuiBaseUrl'
    ),
    '/app/'
  );
  assert.equal(
    resolveContextBaseUrl(
      { xuiBaseUrl: 'https://manage-case.example/xui' },
      'HeaderContext.baseUrl',
      'HeaderContext.xuiBaseUrl'
    ),
    'https://manage-case.example/xui/'
  );
  assert.throws(
    () => resolveContextBaseUrl(
      { baseUrl: '', xuiBaseUrl: 'https://manage-case.example/' },
      'HeaderContext.baseUrl',
      'HeaderContext.xuiBaseUrl'
    ),
    /HeaderContext\.baseUrl is required/
  );
  assert.throws(
    () => resolveContextBaseUrl({}, 'HeaderContext.baseUrl', 'HeaderContext.xuiBaseUrl'),
    /HeaderContext\.baseUrl is required/
  );
});

test('resolveUrl preserves absolute and hash hrefs', () => {
  assert.equal(
    resolveUrl('https://manage-case.example/xui/', 'https://example.com/path'),
    'https://example.com/path'
  );
  assert.equal(
    resolveUrl('https://manage-case.example/xui/', '#content'),
    '#content'
  );
  assert.equal(
    resolveUrl('/manage-cases/', 'work/my-work/list'),
    '/manage-cases/work/my-work/list'
  );
  assert.equal(
    resolveUrl('/manage-cases', '/cases'),
    '/manage-cases/cases'
  );
});

test('filterNavItems applies roles and notRoles', () => {
  const items = [
    { text: 'Open', href: '/open' },
    { text: 'Restricted', href: '/restricted', roles: ['alpha'] },
    { text: 'Empty roles', href: '/empty-roles', roles: [] },
    { text: 'Hidden', href: '/hidden', notRoles: ['beta'] },
    { text: 'Empty notRoles', href: '/empty-not', notRoles: [] }
  ];

  assert.deepEqual(
    filterNavItems(items, ['alpha']).map((item) => item.text),
    ['Open', 'Restricted', 'Empty roles', 'Hidden', 'Empty notRoles']
  );
  assert.deepEqual(
    filterNavItems(items, ['beta']).map((item) => item.text),
    ['Open', 'Empty roles', 'Empty notRoles']
  );
});

test('splitNavItems separates right-aligned items', () => {
  assert.deepEqual(
    splitNavItems([
      { text: 'Left', href: '/left' },
      { text: 'Right', href: '/right', align: 'right' }
    ]),
    {
      leftItems: [{ text: 'Left', href: '/left' }],
      rightItems: [{ text: 'Right', href: '/right', align: 'right' }]
    }
  );
});

test('resolveNavItems resolves hrefs and rejects missing ones', () => {
  assert.deepEqual(
    resolveNavItems(
      [{ text: 'Case list', href: '/cases' }],
      'https://manage-case.example/xui/'
    ),
    [
      {
        text: 'Case list',
        href: 'https://manage-case.example/xui/cases'
      }
    ]
  );

  assert.throws(
    () => resolveNavItems([{ text: 'Broken' }], 'https://manage-case.example/xui/'),
    /must have an href/
  );
});

test('mergeMenuConfigs covers new patterns, new items, role merges and notRoles clones', () => {
  const merged = mergeMenuConfigs(
    {
      '.+': [
        {
          text: 'Case list',
          href: '/cases',
          roles: ['caseworker'],
          notRoles: ['judge']
        },
        {
          text: 'Search',
          href: '/search',
          roles: ['caseworker']
        }
      ]
    },
    {
      'special-role': [
        { text: 'Special', href: '/special' }
      ],
      '.+': [
        {
          text: 'Case list',
          roles: ['solicitor']
        },
        {
          text: 'Search'
        },
        {
          text: 'Brand new',
          href: '/brand-new'
        }
      ]
    }
  );

  assert.deepEqual(merged['special-role'], [
    { text: 'Special', href: '/special' }
  ]);
  assert.deepEqual(
    merged['.+'].find((item) => item.text === 'Case list')?.roles?.sort(),
    ['caseworker', 'solicitor']
  );
  assert.deepEqual(
    merged['.+'].find((item) => item.text === 'Case list')?.notRoles,
    ['judge']
  );
  assert.deepEqual(
    merged['.+'].find((item) => item.text === 'Search')?.roles,
    ['caseworker']
  );
  assert.equal(
    merged['.+'].some((item) => item.text === 'Brand new'),
    true
  );
});

test('selectMenuItems falls back to an empty list when the pattern is missing', () => {
  assert.deepEqual(selectMenuItems(['unknown-role'], {}), []);
});

test('resolveTheme falls back when no roles match a theme pattern', () => {
  assert.equal(resolveTheme({ user: { roles: [] } }).key, 'legalops');
});

test('linkTextForNewTab keeps visible labels without appending the new-tab suffix', () => {
  assert.equal(linkTextForNewTab('Cookies'), 'Cookies');
  assert.equal(
    linkTextForNewTab('Cookies', { target: '_self' }),
    'Cookies'
  );
  assert.equal(
    linkTextForNewTab('Cookies', { target: '_blank' }),
    'Cookies'
  );
  assert.equal(FOOTER_OPENS_IN_NEW_TAB_SUFFIX, ' (opens in new tab)');
});

test('resolveFooterMetaItems keeps items without attributes', () => {
  assert.deepEqual(
    resolveFooterMetaItems([
      { text: 'Plain', href: '/plain' },
      {
        text: 'Blank',
        href: 'https://example.com/blank',
        attributes: { target: '_blank', rel: 'noreferrer noopener' }
      }
    ], 'https://manage-case.example/xui/'),
    [
      { text: 'Plain', href: 'https://manage-case.example/xui/plain' },
      {
        text: 'Blank',
        href: 'https://example.com/blank',
        attributes: { target: '_blank', rel: 'noreferrer noopener' }
      }
    ]
  );
});

test('buildFooterModel resolves optional baseUrl and rejects blank values', () => {
  const relative = buildFooterModel();
  assert.equal(relative.meta.items[0]?.href, '/accessibility');

  const viaBaseUrl = buildFooterModel({ baseUrl: '/manage-cases' });
  assert.equal(viaBaseUrl.meta.items[0]?.href, '/manage-cases/accessibility');

  assert.throws(
    () => buildFooterModel({ xuiBaseUrl: '' }),
    /FooterContext\.xuiBaseUrl is required/
  );
  assert.throws(
    () => buildFooterModel({ baseUrl: '  ' }),
    /FooterContext\.baseUrl is required/
  );
});

test('buildHeaderModel still builds when production menu config is selected', () => {
  const model = buildHeaderModel({
    xuiBaseUrl: 'https://manage-case.example/xui/',
    environment: 'prod',
    user: { roles: ['pui-case-manager'] }
  });

  assert.equal(model.theme.key, 'solicitor');
  assert.equal(
    model.primaryNav.rightItems.some((item) => item.text === 'Find case'),
    true
  );
  assert.equal(resolveMenuConfig('prod')['.+']?.[0]?.text, 'My work');
});

test('buildWorkbasketFiltersModel uses defaults and maps selected values', () => {
  const model = buildWorkbasketFiltersModel();

  assert.equal(model.heading, 'Filters');
  assert.equal(model.panelId, 'workbasket-filters');
  assert.equal(model.visible, true);
  assert.equal(model.showBackToTop, true);
  assert.equal(model.form.method, 'get');
  assert.equal(model.form.action, '/cases');
  assert.equal(model.fields.length, 4);

  const jurisdiction = model.fields[0];
  assert.equal(jurisdiction.kind, 'select');
  assert.equal(
    jurisdiction.select.items.find((item) => item.value === 'DIVORCE')?.selected,
    true
  );
  assert.equal(
    jurisdiction.select.items.find((item) => item.value === 'SSCS')?.selected,
    undefined
  );

  const withoutBackToTop = buildWorkbasketFiltersModel({ showBackToTop: false });
  assert.equal(withoutBackToTop.showBackToTop, false);

  const findCase = buildWorkbasketFiltersModel({
    fields: DEFAULT_FIND_CASE_FILTER_FIELDS,
    showBackToTop: false
  });
  assert.equal(findCase.fields.length, 3);
  assert.equal(findCase.fields.some((field) => (
    field.kind === 'select' && field.select.name === 'state'
  )), false);
});

test('buildFiltersResultsPageModel wraps filters and optional banner', () => {
  const withBanner = buildFiltersResultsPageModel({
    heading: 'Case list',
    notificationBanner: {
      titleText: 'No cases found',
      text: 'Try using different filters.'
    }
  });
  assert.equal(withBanner.heading, 'Case list');
  assert.equal(withBanner.filters.fields.length, 4);
  assert.equal(withBanner.notificationBanner?.titleText, 'No cases found');

  const suppliedFilters = buildWorkbasketFiltersModel({
    fields: DEFAULT_FIND_CASE_FILTER_FIELDS,
    showBackToTop: false
  });
  const findCase = buildFiltersResultsPageModel({
    heading: 'Search',
    filters: suppliedFilters
  });
  assert.equal(findCase.heading, 'Search');
  assert.equal(findCase.filters, suppliedFilters);
  assert.equal(findCase.notificationBanner, undefined);

  const fromContext = buildFiltersResultsPageModel({
    heading: 'Search',
    filtersContext: {
      fields: DEFAULT_FIND_CASE_FILTER_FIELDS,
      showBackToTop: false,
      form: { action: '/cases/case-search' }
    }
  });
  assert.equal(fromContext.filters.form.action, '/cases/case-search');
  assert.equal(fromContext.filters.showBackToTop, false);
});

test('buildCaseResultsPagination shares sample pages across Case list and Find case', () => {
  const caseList = buildCaseResultsPagination('/cases');
  const findCase = buildCaseResultsPagination('/cases/case-search');

  assert.equal(caseList.next?.href, '/cases?page=2');
  assert.equal(caseList.items?.[0].href, '/cases?page=1');
  assert.equal(caseList.items?.[0].current, true);
  assert.equal(caseList.items?.[1].href, '/cases?page=2');

  assert.equal(findCase.next?.href, '/cases/case-search?page=2');
  assert.equal(findCase.items?.[0].href, '/cases/case-search?page=1');
  assert.equal(findCase.items?.[1].number, 2);

  assert.equal(DEFAULT_CASE_RESULTS_SUMMARY, 'Showing 1 to 3 of 3 results');
  assert.equal(DEFAULT_CASE_RESULTS_TABLE.caption, 'Cases');
  assert.equal(DEFAULT_CASE_RESULTS_TABLE.rows.length, 3);
});

test('buildFiltersResultsPageModel clones results table and pagination', () => {
  const table = {
    caption: 'Results',
    captionClasses: 'govuk-table__caption--m',
    firstCellIsHeader: true,
    classes: 'app-table',
    attributes: { 'data-module': 'case-list' },
    head: [{ text: 'Ref', classes: 'govuk-!-width-one-half' }],
    rows: [[{ text: '1', html: undefined }]]
  };
  const pagination = {
    landmarkLabel: 'Case pages',
    classes: 'app-pagination',
    attributes: { 'data-module': 'pagination' },
    previous: { href: '/cases?page=1', text: 'Previous' },
    next: { href: '/cases?page=3', labelText: 'Page 3' },
    items: [
      { number: 1, href: '/cases?page=1' },
      { ellipsis: true },
      { number: 2, href: '/cases?page=2', current: true }
    ]
  };

  const model = buildFiltersResultsPageModel({
    heading: 'Case list',
    resultsSummary: 'Showing 1 to 1 of 1 results',
    resultsTable: table,
    pagination
  });

  assert.equal(model.resultsSummary, 'Showing 1 to 1 of 1 results');
  assert.equal(model.resultsTable?.caption, 'Results');
  assert.equal(model.resultsTable?.captionClasses, 'govuk-table__caption--m');
  assert.equal(model.resultsTable?.firstCellIsHeader, true);
  assert.equal(model.resultsTable?.classes, 'app-table');
  assert.equal(model.resultsTable?.attributes?.['data-module'], 'case-list');
  assert.equal(model.resultsTable?.rows[0][0].text, '1');
  assert.equal(model.pagination?.landmarkLabel, 'Case pages');
  assert.equal(model.pagination?.previous?.href, '/cases?page=1');
  assert.equal(model.pagination?.next?.labelText, 'Page 3');
  assert.equal(model.pagination?.items?.[1].ellipsis, true);

  table.rows[0][0].text = 'mutated';
  pagination.items[0].number = 99;
  assert.equal(model.resultsTable?.rows[0][0].text, '1');
  assert.equal(model.pagination?.items?.[0].number, 1);

  const minimal = buildFiltersResultsPageModel({
    heading: 'Case list',
    resultsTable: {
      head: [{ text: 'A' }],
      rows: [[{ text: 'B' }]]
    },
    pagination: {
      items: [{ number: 1, href: '/cases', current: true }]
    }
  });
  assert.equal(minimal.resultsTable?.caption, undefined);
  assert.equal(minimal.pagination?.previous, undefined);
  assert.equal(minimal.pagination?.next, undefined);

  const nextOnly = buildFiltersResultsPageModel({
    heading: 'Case list',
    pagination: {
      next: { href: '/cases?page=2' }
    }
  });
  assert.equal(nextOnly.pagination?.next?.href, '/cases?page=2');
  assert.equal(nextOnly.pagination?.items, undefined);
});

test('mapWorkbasketFilterField keeps explicit selected and checked flags', () => {
  const selectField = mapWorkbasketFilterField({
    kind: 'select',
    id: 'state',
    name: 'state',
    label: 'State',
    items: [
      { value: '', text: 'Any', selected: true },
      { value: 'Draft', text: 'Draft' }
    ]
  });
  assert.equal(selectField.kind, 'select');
  assert.equal(selectField.select.items[0].selected, true);
  assert.equal(selectField.select.items[1].selected, undefined);

  const radiosField = mapWorkbasketFilterField({
    kind: 'radios',
    id: 'application-type',
    name: 'applicationType',
    label: 'Application type',
    items: [
      { value: 'soleApplication', text: 'Sole Application' },
      { value: 'jointApplication', text: 'Joint Application', checked: true }
    ]
  });
  assert.equal(radiosField.kind, 'radios');
  assert.equal(radiosField.radios.items[0].checked, undefined);
  assert.equal(radiosField.radios.items[1].checked, true);
});

test('buildWorkbasketFiltersModel applies value overrides on radios', () => {
  const model = buildWorkbasketFiltersModel({
    fields: [
      {
        kind: 'radios',
        id: 'application-type',
        name: 'applicationType',
        label: 'Application type',
        value: 'jointApplication',
        items: [
          { value: 'soleApplication', text: 'Sole Application', checked: true },
          { value: 'jointApplication', text: 'Joint Application' }
        ]
      }
    ]
  });

  const radiosField = model.fields[0];
  assert.equal(radiosField.kind, 'radios');
  assert.equal(radiosField.radios.items[0].checked, undefined);
  assert.equal(radiosField.radios.items[1].checked, true);
});

test('buildMyWorkModel clones defaults and optional section metadata', () => {
  const model = buildMyWorkModel();

  assert.equal(model.heading, 'My work');
  assert.equal(model.showWorkFilter, true);
  assert.equal(model.workFilter?.detailsSummaryText, 'Work filter');
  assert.equal(model.workFilter?.locationSelect.items.length, 1);
  assert.equal(model.workFilter?.resetButton.href, '/work/my-work/list');
  assert.equal(model.showFilterButton?.text, 'Work filter');
  assert.equal(model.showFilterButton?.type, 'button');
  assert.equal(model.sections.length, 4);
  assert.equal(model.tabs.items.length, 4);
  assert.equal(model.sections[0].table.rows.length, 3);
  assert.equal(model.sections[1].table.emptyMessage?.includes('available tasks'), true);
  assert.equal(model.sections[2].table.summaryHtml?.includes('0'), true);

  const legacySummary = buildMyWorkModel({
    showFilterButtonText: 'Legacy filter label'
  });
  assert.equal(legacySummary.workFilter?.detailsSummaryText, 'Legacy filter label');

  const overridden = buildMyWorkModel({
    heading: 'Queue',
    showWorkFilter: false,
    sections: [
      {
        id: 'a',
        label: 'A',
        table: {
          caption: 'A',
          attributes: { 'data-module': 'moj-sortable-table' },
          head: [{ text: 'Col' }],
          rows: []
        }
      }
    ]
  });

  assert.equal(overridden.heading, 'Queue');
  assert.equal(overridden.showWorkFilter, false);
  assert.equal(overridden.workFilter, undefined);
  assert.equal(overridden.sections.length, 1);
  assert.equal(overridden.sections[0].table.emptyMessage, undefined);
  assert.equal(overridden.sections[0].table.summaryHtml, undefined);

  const customFilter = buildMyWorkModel({
    workFilter: {
      detailsSummaryText: 'Filter tasks',
      form: { action: '/custom', method: 'get' },
      locationSelect: {
        id: 'loc',
        name: 'loc',
        label: { text: 'Loc', classes: 'govuk-label--s' },
        items: [{ value: 'x', text: 'X', selected: true }]
      },
      applyButton: {
        text: 'Go',
        classes: 'govuk-button--warning',
        attributes: { 'data-apply': '1' }
      },
      resetButton: {
        text: 'Clear',
        classes: 'govuk-button--secondary',
        href: '/cleared',
        type: 'button',
        attributes: { 'data-reset': '1' }
      }
    }
  });
  assert.equal(customFilter.workFilter?.detailsSummaryText, 'Filter tasks');
  assert.equal(customFilter.workFilter?.form.action, '/custom');
  assert.equal(customFilter.workFilter?.locationSelect.id, 'loc');
  assert.equal(customFilter.workFilter?.locationSelect.label.classes, 'govuk-label--s');
  assert.equal(customFilter.workFilter?.locationSelect.items[0]?.text, 'X');
  assert.equal(customFilter.workFilter?.applyButton.text, 'Go');
  assert.equal(customFilter.workFilter?.applyButton.classes, 'govuk-button--warning');
  assert.equal(customFilter.workFilter?.applyButton.attributes?.['data-apply'], '1');
  assert.equal(customFilter.workFilter?.resetButton.text, 'Clear');
  assert.equal(customFilter.workFilter?.resetButton.href, '/cleared');
  assert.equal(customFilter.workFilter?.resetButton.type, 'button');
  assert.equal(customFilter.workFilter?.resetButton.attributes?.['data-reset'], '1');
  assert.equal(customFilter.showFilterButton?.text, 'Filter tasks');

  const locationItemsOnly = buildMyWorkModel({
    workFilter: {
      locationItems: [{ value: 'y', text: 'Y' }],
      locationSelect: {
        id: 'from-items',
        name: 'from-items',
        label: { text: 'From items' }
      }
    }
  });
  assert.equal(locationItemsOnly.workFilter?.locationSelect.items[0]?.value, 'y');
  assert.equal(locationItemsOnly.workFilter?.locationSelect.label.text, 'From items');
});

test('buildAllWorkModel and buildNoticeOfChangeModel apply defaults', () => {
  const allWork = buildAllWorkModel();
  assert.equal(allWork.heading, 'All work');
  assert.equal(allWork.sections.length, 2);
  assert.equal(allWork.sections[0].table.rows.length, 0);
  assert.equal(allWork.workFilter?.form.action, '/work/all-work/tasks');
  assert.equal(allWork.workFilter?.resetButton.href, '/work/all-work/tasks');

  const defaultNoc = buildNoticeOfChangeModel();
  assert.equal(defaultNoc.form.method, 'post');

  const allWorkOverrides = buildAllWorkModel({
    showFilterButtonText: 'legacy',
    showWorkFilter: false,
    sections: [
      {
        id: 'x',
        label: 'X',
        table: {
          caption: 'X',
          attributes: { 'data-module': 'moj-sortable-table' },
          head: [{ text: 'Col' }],
          rows: []
        }
      }
    ]
  });
  assert.equal(allWorkOverrides.showWorkFilter, false);
  assert.equal(allWorkOverrides.sections.length, 1);

  const noc = buildNoticeOfChangeModel({
    heading: 'NoC',
    introText: 'Intro',
    formAction: '/custom-noc',
    formMethod: 'post',
    continueButtonText: 'Next'
  });
  assert.equal(noc.heading, 'NoC');
  assert.equal(noc.introText, 'Intro');
  assert.equal(noc.form.action, '/custom-noc');
  assert.equal(noc.form.method, 'post');
  assert.equal(noc.continueButton.text, 'Next');
});

test('buildSearchCasesModel applies defaults and value overrides', () => {
  const model = buildSearchCasesModel();

  assert.equal(model.heading, 'Search cases');
  assert.equal(model.form.action, '/search');
  assert.equal(model.searchButton.text, 'Search');
  assert.equal(model.services.items[0].selected, true);
  assert.equal(model.dateOfBirth.items.length, 3);
  assert.equal(model.postcode.classes, 'govuk-input--width-10');
  assert.equal(model.email.type, 'email');

  const filled = buildSearchCasesModel({
    heading: 'Case search',
    intro: 'Try these fields.',
    detailsSummaryText: 'Help',
    detailsText: 'Use what you know.',
    searchButtonText: 'Find',
    form: { method: 'post', action: '/find' },
    serviceValue: 'PROBATE',
    values: {
      caseReference: '1111222233334444',
      otherReference: 'NI123',
      name: 'Test User',
      addressLine1: '1 Street',
      postcode: 'AA1 1AA',
      email: 'test@example.com',
      dateOfBirth: { day: '01', month: '02', year: '2000' },
      dateOfDeath: { day: '03', month: '04', year: '2020' }
    }
  });

  assert.equal(filled.heading, 'Case search');
  assert.equal(filled.intro, 'Try these fields.');
  assert.equal(filled.details.summaryText, 'Help');
  assert.equal(filled.details.text, 'Use what you know.');
  assert.equal(filled.searchButton.text, 'Find');
  assert.equal(filled.form.method, 'post');
  assert.equal(filled.form.action, '/find');
  assert.equal(filled.caseReference.value, '1111222233334444');
  assert.equal(filled.otherReference.value, 'NI123');
  assert.equal(filled.name.value, 'Test User');
  assert.equal(filled.addressLine1.value, '1 Street');
  assert.equal(filled.postcode.value, 'AA1 1AA');
  assert.equal(filled.email.value, 'test@example.com');
  assert.equal(filled.dateOfBirth.items[0].value, '01');
  assert.equal(filled.dateOfDeath.items[2].value, '2020');
  assert.equal(
    filled.services.items.find((item) => item.value === 'PROBATE')?.selected,
    true
  );
  assert.equal(
    filled.services.items.find((item) => item.value === '')?.selected,
    undefined
  );

  const customServices = buildSearchCasesModel({
    serviceItems: [
      { value: 'A', text: 'Alpha', selected: true },
      { value: 'B', text: 'Beta' }
    ]
  });
  assert.equal(customServices.services.items[0].selected, true);
  assert.equal(customServices.services.items[1].selected, undefined);
});

test('buildCreateCaseModel applies cascade disabled states and clones maps', () => {
  const empty = buildCreateCaseModel();
  assert.equal(empty.heading, 'Create Case');
  assert.equal(empty.caseType.disabled, true);
  assert.equal(empty.event.disabled, true);
  assert.equal(empty.jurisdiction.items[0].text, '--Select a value--');
  assert.equal(empty.jurisdiction.items[0].selected, true);

  const withJurisdiction = buildCreateCaseModel({
    jurisdictionValue: 'DIVORCE'
  });
  assert.equal(withJurisdiction.caseType.disabled, undefined);
  assert.equal(withJurisdiction.event.disabled, true);
  assert.equal(
    withJurisdiction.jurisdiction.items.find((item) => item.value === 'DIVORCE')?.selected,
    true
  );
  assert.equal(
    withJurisdiction.caseType.items.some((item) => item.value === 'SIMPLE_E2E'),
    true
  );

  const complete = buildCreateCaseModel({
    jurisdictionValue: 'DIVORCE',
    caseTypeValue: 'SIMPLE_E2E',
    eventValue: 'createCase'
  });
  assert.equal(complete.event.disabled, undefined);
  assert.equal(
    complete.event.items.find((item) => item.value === 'createCase')?.selected,
    true
  );

  // Unknown child values fall back to the placeholder selection.
  const unknownChild = buildCreateCaseModel({
    jurisdictionValue: 'DIVORCE',
    caseTypeValue: 'MISSING'
  });
  assert.equal(unknownChild.caseType.items[0].selected, true);
  assert.equal(unknownChild.event.disabled, true);

  // Unknown jurisdiction keeps Case type and Event disabled.
  const unknownJurisdiction = buildCreateCaseModel({
    jurisdictionValue: 'MISSING'
  });
  assert.equal(unknownJurisdiction.caseType.disabled, true);
  assert.equal(unknownJurisdiction.caseType.items.length, 1);
  assert.equal(unknownJurisdiction.event.disabled, true);

  // Known jurisdiction with no mapped case types still enables an empty Case type.
  const emptyCaseTypes = buildCreateCaseModel({
    jurisdictions: [{ value: 'EMPTY', text: 'Empty jurisdiction' }],
    caseTypesByJurisdiction: {},
    jurisdictionValue: 'EMPTY'
  });
  assert.equal(emptyCaseTypes.caseType.disabled, undefined);
  assert.equal(emptyCaseTypes.caseType.items.length, 1);
  assert.equal(emptyCaseTypes.event.disabled, true);

  // Known case type with no mapped events still enables an empty Event list.
  const emptyEvents = buildCreateCaseModel({
    jurisdictions: [{ value: 'A', text: 'Alpha' }],
    caseTypesByJurisdiction: {
      A: [{ value: 'B', text: 'Beta' }]
    },
    eventsByCaseType: {},
    jurisdictionValue: 'A',
    caseTypeValue: 'B'
  });
  assert.equal(emptyEvents.event.disabled, undefined);
  assert.equal(emptyEvents.event.items.length, 1);

  const custom = buildCreateCaseModel({
    heading: 'New case',
    startButtonText: 'Go',
    placeholderText: 'Pick one',
    form: { method: 'post', action: '/go' },
    jurisdictions: [
      { value: 'A', text: 'Alpha', selected: true, disabled: true }
    ],
    caseTypesByJurisdiction: {
      A: [{ value: 'B', text: 'Beta', selected: true, disabled: true }]
    },
    eventsByCaseType: {
      B: [{ value: 'C', text: 'Gamma', selected: true }]
    },
    jurisdictionValue: 'A',
    caseTypeValue: 'B'
  });
  assert.equal(custom.heading, 'New case');
  assert.equal(custom.startButton.text, 'Go');
  assert.equal(custom.placeholderText, 'Pick one');
  assert.equal(custom.form.method, 'post');
  assert.equal(custom.form.action, '/go');
  assert.equal(custom.cascade.caseTypesByJurisdiction.A[0].text, 'Beta');
  assert.equal(custom.event.disabled, undefined);
  assert.equal(custom.event.items.some((item) => item.value === 'C'), true);

  // Mutating the returned cascade must not change the next default build.
  custom.cascade.caseTypesByJurisdiction.A.push({ value: 'Z', text: 'Zed' });
  assert.equal(
    buildCreateCaseModel().cascade.caseTypesByJurisdiction.DIVORCE.length,
    2
  );
});
