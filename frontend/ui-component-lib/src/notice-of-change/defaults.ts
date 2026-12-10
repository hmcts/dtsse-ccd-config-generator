export const DEFAULT_NOC_HEADING = 'Notice of change';

export const DEFAULT_NOC_INTRO =
  'Use this service to get access to a case or remove yourself from a case.';

export const DEFAULT_NOC_CASE_REFERENCE = {
  id: 'noc-case-reference',
  name: 'caseReference',
  label: {
    text: 'Enter the 16-digit case reference',
    classes: 'govuk-label--m'
  },
  hint: {
    text: 'This is the 16-digit number from the case, for example 1111-2222-3333-4444'
  },
  classes: 'govuk-input--width-20',
  autocomplete: 'off',
  inputmode: 'numeric',
  spellcheck: false
} as const;

export const DEFAULT_NOC_CONTINUE_TEXT = 'Continue';
export const DEFAULT_NOC_FORM_ACTION = '/noc';
