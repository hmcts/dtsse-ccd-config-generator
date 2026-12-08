export type MyWorkTableHeadCell = {
  text: string;
  attributes?: Record<string, string>;
};

export type MyWorkTableBodyCell = {
  text: string;
  attributes?: Record<string, string>;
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
  attributes?: Record<string, string>;
};

/**
 * Options for `hmctsUiMyWork`. Nested `tabs` / `table` shapes map to
 * `govukTabs` and `govukTable` (with MoJ `data-module="moj-sortable-table"`).
 */
export type MyWorkModel = {
  heading: string;
  showFilterButton: MyWorkButton;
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

export type MyWorkContext = {
  heading?: string;
  showFilterButtonText?: string;
  sections?: MyWorkTab[];
};
