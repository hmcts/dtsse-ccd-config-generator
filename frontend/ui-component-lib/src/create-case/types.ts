export type CreateCaseSelectItem = {
  value: string;
  text: string;
  selected?: boolean;
  disabled?: boolean;
};

export type CreateCaseForm = {
  method: string;
  action: string;
};

export type CreateCaseButton = {
  text: string;
  disabled?: boolean;
  type?: string;
  attributes?: Record<string, string>;
};

/** Params passed through to the official `govukSelect` macro. */
export type CreateCaseSelectParams = {
  id: string;
  name: string;
  label: {
    text: string;
  };
  disabled?: boolean;
  items: CreateCaseSelectItem[];
  attributes?: Record<string, string>;
};

export type CreateCaseCascade = {
  caseTypesByJurisdiction: Record<string, CreateCaseSelectItem[]>;
  eventsByCaseType: Record<string, CreateCaseSelectItem[]>;
};

/**
 * Options passed to the `hmctsUiCreateCase` Nunjucks macro.
 * Nested select/button objects match official GOV.UK Frontend macro params.
 */
export type CreateCaseModel = {
  heading: string;
  form: CreateCaseForm;
  jurisdiction: CreateCaseSelectParams;
  caseType: CreateCaseSelectParams;
  event: CreateCaseSelectParams;
  startButton: CreateCaseButton;
  cascade: CreateCaseCascade;
  placeholderText: string;
};

export type CreateCaseContext = {
  heading?: string;
  form?: {
    method?: string;
    action?: string;
  };
  startButtonText?: string;
  placeholderText?: string;
  jurisdictionId?: string;
  caseTypeId?: string;
  eventId?: string;
  jurisdictionValue?: string;
  caseTypeValue?: string;
  eventValue?: string;
  jurisdictions?: CreateCaseSelectItem[];
  caseTypesByJurisdiction?: Record<string, CreateCaseSelectItem[]>;
  eventsByCaseType?: Record<string, CreateCaseSelectItem[]>;
};
