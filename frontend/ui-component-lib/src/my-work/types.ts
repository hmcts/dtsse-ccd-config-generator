export type MyWorkTableHeadCell = {
  text: string;
  attributes?: Record<string, string>;
};

export type MyWorkTableBodyCell = {
  text: string;
  attributes?: Record<string, string>;
  /** When set, the template renders the text as a GOV.UK link, such as a case name to its case details page. */
  href?: string;
};

export type MyWorkTable = {
  caption: string;
  attributes: Record<string, string>;
  head: MyWorkTableHeadCell[];
  rows: MyWorkTableBodyCell[][];
  emptyMessage?: string;
  summaryHtml?: string;
};

export type MyWorkTab = {
  id: string;
  label: string;
  table: MyWorkTable;
};

export type MyWorkButton = {
  text: string;
  classes?: string;
  type?: string;
  /** When set, renders as a GOV.UK link button (preferred for Reset). */
  href?: string;
  attributes?: Record<string, string>;
};

/** Location filter shown in `govukDetails` (progressive enhancement). */
export type MyWorkFilter = {
  detailsSummaryText: string;
  form: {
    action: string;
    method: 'get';
  };
  locationSelect: {
    id: string;
    name: string;
    label: {
      text: string;
      classes: string;
    };
    items: Array<{ value: string; text: string; selected?: boolean }>;
  };
  applyButton: MyWorkButton;
  resetButton: MyWorkButton;
};

/**
 * Options for `hmctsUiMyWork`. Nested `tabs` / `table` shapes map to
 * `govukTabs` and `govukTable` (with MoJ `data-module="moj-sortable-table"`).
 */
export type MyWorkModel = {
  heading: string;
  /** When false, the work filter details panel is omitted. */
  showWorkFilter: boolean;
  workFilter?: MyWorkFilter;
  /** @deprecated Prefer `workFilter` details panel; kept empty when filter is shown. */
  showFilterButton?: MyWorkButton;
  tabs: {
    items: Array<{
      id: string;
      label: string;
      panel: {
        html: string;
      };
    }>;
  };
  /** Structured tab/table data used to build panel HTML and for tests. */
  sections: MyWorkTab[];
};

export type MyWorkFilterOverride = {
  detailsSummaryText?: string;
  form?: Partial<MyWorkFilter['form']>;
  locationSelect?: {
    id?: string;
    name?: string;
    label?: Partial<MyWorkFilter['locationSelect']['label']>;
    items?: MyWorkFilter['locationSelect']['items'];
  };
  applyButton?: Partial<MyWorkButton>;
  resetButton?: Partial<MyWorkButton>;
  /** Convenience override for `locationSelect.items`. */
  locationItems?: MyWorkFilter['locationSelect']['items'];
};

export type MyWorkContext = {
  heading?: string;
  /**
   * Maps to `workFilter.detailsSummaryText` when that override is omitted
   * (legacy name from the old toggle button).
   */
  showFilterButtonText?: string;
  showWorkFilter?: boolean;
  workFilter?: MyWorkFilterOverride;
  sections?: MyWorkTab[];
};
