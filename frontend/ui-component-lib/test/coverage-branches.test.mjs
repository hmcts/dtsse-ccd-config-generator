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
  normaliseRequiredBaseUrl,
  resolveUrl
} from '../dist/urls.js';
import { buildHeaderModel } from '../dist/policy/model.js';
import {
  buildWorkbasketFiltersModel,
  mapWorkbasketFilterField
} from '../dist/filters/model.js';
import { buildMyWorkModel } from '../dist/my-work/model.js';
import { buildCreateCaseModel } from '../dist/create-case/model.js';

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

test('resolveUrl preserves absolute and hash hrefs', () => {
  assert.equal(
    resolveUrl('https://manage-case.example/xui/', 'https://example.com/path'),
    'https://example.com/path'
  );
  assert.equal(
    resolveUrl('https://manage-case.example/xui/', '#content'),
    '#content'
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
  assert.equal(resolveTheme({ user: { roles: [] } }).key, 'default');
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

test('buildFooterModel rejects blank xuiBaseUrl values', () => {
  assert.throws(
    () => buildFooterModel({ xuiBaseUrl: '' }),
    /is required/
  );
});

test('buildHeaderModel still builds when production menu config is selected', () => {
  const model = buildHeaderModel({
    xuiBaseUrl: 'https://manage-case.example/xui/',
    environment: 'prod',
    user: { roles: ['pui-case-manager'] }
  });

  assert.equal(model.theme.key, 'myhmcts');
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
  assert.equal(model.showFilterButton.text, 'Show work filter');
  assert.equal(model.sections.length, 4);
  assert.equal(model.tabs.items.length, 4);
  assert.equal(model.sections[0].table.rows.length, 3);
  assert.equal(model.sections[1].table.emptyMessage?.includes('available tasks'), true);
  assert.equal(model.sections[2].table.summaryHtml?.includes('0'), true);

  const overridden = buildMyWorkModel({
    heading: 'Queue',
    showFilterButtonText: 'Filters',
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
  assert.equal(overridden.showFilterButton.text, 'Filters');
  assert.equal(overridden.sections.length, 1);
  assert.equal(overridden.sections[0].table.emptyMessage, undefined);
  assert.equal(overridden.sections[0].table.summaryHtml, undefined);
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
