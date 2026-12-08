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
