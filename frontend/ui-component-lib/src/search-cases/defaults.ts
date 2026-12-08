import type { SearchCasesForm } from './types.js';

export const DEFAULT_SEARCH_CASES_HEADING = 'Search cases';

export const DEFAULT_SEARCH_CASES_INTRO =
  'Search for at least one of the following to find a case:';

export const DEFAULT_SEARCH_CASES_FORM: SearchCasesForm = {
  method: 'get',
  action: '/search'
};

export const DEFAULT_SEARCH_BUTTON_TEXT = 'Search';

export const DEFAULT_DETAILS_SUMMARY =
  'Using partial information to search for a case';

export const DEFAULT_DETAILS_TEXT =
  'You can search with a full or partial case reference. Leave fields blank if you do not have that information.';

export const DEFAULT_SERVICE_ITEMS = [
  { value: '', text: 'All', selected: true },
  { value: 'DIVORCE', text: 'Family Divorce' },
  { value: 'SSCS', text: 'Social Security and Child Support' },
  { value: 'PROBATE', text: 'Probate' },
  { value: 'CIVIL', text: 'Civil' }
];
