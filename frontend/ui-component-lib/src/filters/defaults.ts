import type { WorkbasketFilterField, WorkbasketFiltersForm } from './types.js';

export const DEFAULT_FILTERS_HEADING = 'Filters';

export const DEFAULT_FILTERS_PANEL_ID = 'workbasket-filters';

export const DEFAULT_FILTERS_FORM: WorkbasketFiltersForm = {
  method: 'get',
  action: '/cases'
};

export const DEFAULT_HIDE_FILTER_TEXT = 'Hide filter';

export const DEFAULT_SHOW_FILTER_TEXT = 'Show filter';

export const DEFAULT_APPLY_TEXT = 'Apply';

export const DEFAULT_RESET_TEXT = 'Reset';

export const DEFAULT_BACK_TO_TOP_TEXT = 'Back to top';

export const DEFAULT_BACK_TO_TOP_HREF = '#content';

/** Sample Case list fields matching the ExUI workbasket shape (NFD-like). */
export const DEFAULT_WORKBASKET_FILTER_FIELDS: WorkbasketFilterField[] = [
  {
    kind: 'select',
    id: 'wb-jurisdiction',
    name: 'jurisdiction',
    label: 'Jurisdiction',
    value: 'DIVORCE',
    items: [
      { value: 'DIVORCE', text: 'Family Divorce' },
      { value: 'SSCS', text: 'Social Security and Child Support' },
      { value: 'PROBATE', text: 'Probate' }
    ]
  },
  {
    kind: 'select',
    id: 'wb-case-type',
    name: 'case-type',
    label: 'Case type',
    value: 'NFD',
    items: [
      { value: 'NFD', text: 'New Law Case' },
      { value: 'CIVIL', text: 'Civil' }
    ]
  },
  {
    kind: 'select',
    id: 'wb-case-state',
    name: 'state',
    label: 'State',
    value: '',
    items: [
      { value: '', text: 'Any' },
      { value: 'Draft', text: 'Draft' },
      { value: 'Submitted', text: 'Submitted' }
    ]
  },
  {
    kind: 'radios',
    id: 'wb-application-type',
    name: 'applicationType',
    label: 'Application type',
    items: [
      { value: 'soleApplication', text: 'Sole Application' },
      { value: 'jointApplication', text: 'Joint Application' }
    ]
  }
];

/**
 * Sample Find case / Search fields (ExUI case search shape).
 * Same Jurisdiction / Case type / Application type controls as Case list, without State.
 */
export const DEFAULT_FIND_CASE_FILTER_FIELDS: WorkbasketFilterField[] = [
  {
    kind: 'select',
    id: 'find-jurisdiction',
    name: 'jurisdiction',
    label: 'Jurisdiction',
    value: 'DIVORCE',
    items: [
      { value: 'DIVORCE', text: 'Family Divorce' },
      { value: 'SSCS', text: 'Social Security and Child Support' },
      { value: 'PROBATE', text: 'Probate' }
    ]
  },
  {
    kind: 'select',
    id: 'find-case-type',
    name: 'case-type',
    label: 'Case type',
    value: 'NFD',
    items: [
      { value: 'NFD', text: 'New Law Case' },
      { value: 'CIVIL', text: 'Civil' }
    ]
  },
  {
    kind: 'radios',
    id: 'find-application-type',
    name: 'applicationType',
    label: 'Application type',
    items: [
      { value: 'soleApplication', text: 'Sole Application' },
      { value: 'jointApplication', text: 'Joint Application' }
    ]
  }
];

export const DEFAULT_CASE_LIST_EMPTY_BANNER = {
  titleText: 'No cases found',
  text: 'Try using different filters.'
};

/**
 * Shared “Showing x to y of z results” copy for Case list / Find case demos.
 * Hosts replace with counts from CCD search.
 */
export const DEFAULT_CASE_RESULTS_SUMMARY = 'Showing 1 to 3 of 3 results';

/**
 * Shared ExUI-shaped case results table for Case list and Find case demos.
 * Same columns/rows; hosts replace with CCD search results.
 */
export const DEFAULT_CASE_RESULTS_TABLE = {
  caption: 'Cases',
  captionClasses: 'govuk-table__caption--m',
  firstCellIsHeader: true,
  head: [
    { text: 'Case reference' },
    { text: 'Parties' },
    { text: 'Type' },
    { text: 'State' },
    { text: 'Created date' }
  ],
  rows: [
    [
      {
        html: '<a class="govuk-link" href="/cases/case-details/1662-0175-4350-0259">1662-0175-4350-0259</a>'
      },
      { text: 'Applicant vs Respondent' },
      { text: 'New Law Case' },
      { text: 'Submitted' },
      { text: '8 Dec 2026' }
    ],
    [
      {
        html: '<a class="govuk-link" href="/cases/case-details/1662-0175-4350-0260">1662-0175-4350-0260</a>'
      },
      { text: 'Alex Example vs Jordan Example' },
      { text: 'New Law Case' },
      { text: 'Draft' },
      { text: '7 Dec 2026' }
    ],
    [
      {
        html: '<a class="govuk-link" href="/cases/case-details/1662-0175-4350-0261">1662-0175-4350-0261</a>'
      },
      { text: 'Sam Example vs Taylor Example' },
      { text: 'New Law Case' },
      { text: 'Submitted' },
      { text: '6 Dec 2026' }
    ]
  ]
};

/**
 * Sample pagination for Case list / Find case demos.
 * Pass the page path so Case list and Find case share one builder.
 */
export function buildCaseResultsPagination(basePath: string) {
  return {
    next: {
      href: `${basePath}?page=2`
    },
    items: [
      {
        number: 1,
        href: `${basePath}?page=1`,
        current: true
      },
      {
        number: 2,
        href: `${basePath}?page=2`
      }
    ]
  };
}
