export type SearchCasesForm = {
  method: string;
  action: string;
};

export type SearchCasesButton = {
  text: string;
  type?: string;
  attributes?: Record<string, string>;
};

/** Params passed through to the official `govukDetails` macro. */
export type SearchCasesDetailsParams = {
  summaryText: string;
  text: string;
  id?: string;
};

/** Params passed through to the official `govukInput` macro. */
export type SearchCasesInputParams = {
  id: string;
  name: string;
  label: {
    text: string;
    classes?: string;
  };
  hint?: {
    text: string;
  };
  classes?: string;
  type?: string;
  autocomplete?: string;
  spellcheck?: boolean;
  value?: string;
  attributes?: Record<string, string>;
};

/** Params passed through to the official `govukDateInput` macro. */
export type SearchCasesDateInputParams = {
  id: string;
  namePrefix: string;
  fieldset: {
    legend: {
      text: string;
      classes?: string;
    };
  };
  items: Array<{
    name: string;
    label?: string;
    classes?: string;
    value?: string;
  }>;
};

/** Params passed through to the official `govukSelect` macro. */
export type SearchCasesSelectParams = {
  id: string;
  name: string;
  label: {
    text: string;
    classes?: string;
  };
  items: Array<{
    value: string;
    text: string;
    selected?: boolean;
  }>;
};

/**
 * Options passed to the `hmctsUiSearchCases` Nunjucks macro.
 * Nested objects match official GOV.UK Frontend macro params.
 */
export type SearchCasesModel = {
  heading: string;
  intro: string;
  form: SearchCasesForm;
  details: SearchCasesDetailsParams;
  caseReference: SearchCasesInputParams;
  otherReference: SearchCasesInputParams;
  name: SearchCasesInputParams;
  addressLine1: SearchCasesInputParams;
  postcode: SearchCasesInputParams;
  email: SearchCasesInputParams;
  dateOfBirth: SearchCasesDateInputParams;
  dateOfDeath: SearchCasesDateInputParams;
  services: SearchCasesSelectParams;
  searchButton: SearchCasesButton;
};

export type SearchCasesContext = {
  heading?: string;
  intro?: string;
  form?: {
    method?: string;
    action?: string;
  };
  detailsSummaryText?: string;
  detailsText?: string;
  searchButtonText?: string;
  serviceItems?: Array<{
    value: string;
    text: string;
    selected?: boolean;
  }>;
  serviceValue?: string;
  values?: {
    caseReference?: string;
    otherReference?: string;
    name?: string;
    addressLine1?: string;
    postcode?: string;
    email?: string;
    dateOfBirth?: {
      day?: string;
      month?: string;
      year?: string;
    };
    dateOfDeath?: {
      day?: string;
      month?: string;
      year?: string;
    };
  };
};
