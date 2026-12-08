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
  showBackToTop: boolean;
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
  showBackToTop?: boolean;
  backToTopText?: string;
  backToTopHref?: string;
  fields?: WorkbasketFilterField[];
};

/** Params passed through to the official `govukNotificationBanner` macro. */
export type FiltersResultsNotificationBanner = {
  text: string;
  titleText?: string;
  type?: string;
  role?: string;
  html?: string;
  classes?: string;
  attributes?: Record<string, string>;
};

/** Params shaped for the official `govukTable` macro. */
export type FiltersResultsTableHeadCell = {
  text: string;
  classes?: string;
  format?: string;
  attributes?: Record<string, string>;
};

export type FiltersResultsTableBodyCell = {
  text?: string;
  html?: string;
  classes?: string;
  format?: string;
  attributes?: Record<string, string>;
};

export type FiltersResultsTable = {
  caption?: string;
  captionClasses?: string;
  firstCellIsHeader?: boolean;
  classes?: string;
  attributes?: Record<string, string>;
  head: FiltersResultsTableHeadCell[];
  rows: FiltersResultsTableBodyCell[][];
};

/** Params shaped for the official `govukPagination` macro. */
export type FiltersResultsPaginationItem = {
  number?: string | number;
  href?: string;
  current?: boolean;
  ellipsis?: boolean;
  visuallyHiddenText?: string;
  attributes?: Record<string, string>;
};

export type FiltersResultsPaginationLink = {
  href: string;
  text?: string;
  labelText?: string;
  attributes?: Record<string, string>;
};

export type FiltersResultsPagination = {
  items?: FiltersResultsPaginationItem[];
  previous?: FiltersResultsPaginationLink;
  next?: FiltersResultsPaginationLink;
  landmarkLabel?: string;
  classes?: string;
  attributes?: Record<string, string>;
};

/**
 * Options for `hmctsUiFiltersResultsPage`: Design System one-third / two-thirds
 * grid with workbasket filters in the left column and results on the right.
 *
 * Empty state uses `notificationBanner`. When `resultsTable` has rows, the
 * table (and optional summary / pagination) is rendered instead of the banner.
 */
export type FiltersResultsPageModel = {
  heading: string;
  filters: WorkbasketFiltersModel;
  notificationBanner?: FiltersResultsNotificationBanner;
  resultsSummary?: string;
  resultsTable?: FiltersResultsTable;
  pagination?: FiltersResultsPagination;
};

export type FiltersResultsPageContext = {
  heading: string;
  filters?: WorkbasketFiltersModel;
  filtersContext?: WorkbasketFiltersContext;
  notificationBanner?: FiltersResultsNotificationBanner;
  resultsSummary?: string;
  resultsTable?: FiltersResultsTable;
  pagination?: FiltersResultsPagination;
};
