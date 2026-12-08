import type { CreateCaseForm, CreateCaseSelectItem } from './types.js';

export const DEFAULT_CREATE_CASE_HEADING = 'Create Case';

export const DEFAULT_CREATE_CASE_FORM: CreateCaseForm = {
  method: 'get',
  action: '/cases/case-filter'
};

export const DEFAULT_START_BUTTON_TEXT = 'Start';

export const DEFAULT_PLACEHOLDER_TEXT = '--Select a value--';

export const DEFAULT_JURISDICTION_ID = 'create-case-jurisdiction';

export const DEFAULT_CASE_TYPE_ID = 'create-case-case-type';

export const DEFAULT_EVENT_ID = 'create-case-event';

/** Sample jurisdictions matching the ExUI Create case filter shape. */
export const DEFAULT_JURISDICTIONS: CreateCaseSelectItem[] = [
  { value: 'DIVORCE', text: 'Family Divorce' },
  { value: 'SSCS', text: 'Social Security and Child Support' },
  { value: 'PROBATE', text: 'Probate' }
];

/** Case types keyed by jurisdiction value (mock cascade). */
export const DEFAULT_CASE_TYPES_BY_JURISDICTION: Record<
  string,
  CreateCaseSelectItem[]
> = {
  DIVORCE: [
    { value: 'SIMPLE_E2E', text: 'Simple e2e case type' },
    { value: 'NFD', text: 'New Law Case' }
  ],
  SSCS: [{ value: 'BENEFIT', text: 'Benefit' }],
  PROBATE: [
    { value: 'GRANT_OF_REPRESENTATION', text: 'Grant of Representation' }
  ]
};

/** Events keyed by case type value (mock cascade). */
export const DEFAULT_EVENTS_BY_CASE_TYPE: Record<
  string,
  CreateCaseSelectItem[]
> = {
  SIMPLE_E2E: [
    { value: 'createCase', text: 'Create case' },
    { value: 'createDraft', text: 'Create draft' }
  ],
  NFD: [{ value: 'applyForDivorce', text: 'Apply for divorce' }],
  BENEFIT: [{ value: 'appealCreated', text: 'Appeal created' }],
  GRANT_OF_REPRESENTATION: [
    { value: 'solicitorCreateApplication', text: 'Apply for probate' }
  ]
};
