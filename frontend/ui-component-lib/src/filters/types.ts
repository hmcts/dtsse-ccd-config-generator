export type WorkbasketFilterSelectItem = {
  value: string;
  text: string;
  selected?: boolean;
};

export type WorkbasketFilterRadioItem = {
  value: string;
  text: string;
  checked?: boolean;
};

export type WorkbasketFilterSelectField = {
  kind: 'select';
  id: string;
  name: string;
  label: string;
  items: WorkbasketFilterSelectItem[];
  value?: string;
};

export type WorkbasketFilterRadiosField = {
  kind: 'radios';
  id: string;
  name: string;
  label: string;
  items: WorkbasketFilterRadioItem[];
  value?: string;
};

export type WorkbasketFilterField =
  | WorkbasketFilterSelectField
  | WorkbasketFilterRadiosField;

export type WorkbasketFiltersForm = {
  method: string;
  action: string;
};

export type WorkbasketFiltersButton = {
  text: string;
  classes?: string;
  type?: string;
  href?: string;
  attributes?: Record<string, string>;
};

export type WorkbasketFiltersSelectParams = {
  id: string;
  name: string;
  label: {
    text: string;
    classes: string;
  };
  items: WorkbasketFilterSelectItem[];
};

export type WorkbasketFiltersRadiosParams = {
  idPrefix: string;
  name: string;
  fieldset: {
    legend: {
      text: string;
      classes: string;
    };
  };
  items: WorkbasketFilterRadioItem[];
};

export type WorkbasketFiltersModelField =
  | { kind: 'select'; select: WorkbasketFiltersSelectParams }
  | { kind: 'radios'; radios: WorkbasketFiltersRadiosParams };

/**
 * Options passed to the `hmctsUiWorkbasketFilters` Nunjucks macro.
 * Nested select/radios/button objects match official GOV.UK Frontend macro params.
 */
export type WorkbasketFiltersModel = {
  form: WorkbasketFiltersForm;
  heading: string;
  headingId: string;
  panelId: string;
  visible: boolean;
  hideButton: WorkbasketFiltersButton;
  showButton: WorkbasketFiltersButton;
  applyButton: WorkbasketFiltersButton;
  resetButton: WorkbasketFiltersButton;
  backToTop: WorkbasketFiltersButton;
  fields: WorkbasketFiltersModelField[];
};

export type WorkbasketFiltersContext = {
  form?: {
    method?: string;
    action?: string;
  };
  heading?: string;
  panelId?: string;
  visible?: boolean;
  hideButtonText?: string;
  showButtonText?: string;
  applyButtonText?: string;
  resetButtonText?: string;
  backToTopText?: string;
  backToTopHref?: string;
  fields?: WorkbasketFilterField[];
};
