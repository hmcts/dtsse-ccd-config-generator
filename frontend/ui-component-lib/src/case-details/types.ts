/** A field's value: one line of text, several lines, or groups of nested fields (CCD complex and collection fields). */
export type CaseFieldValue =
  | { text: string }
  | { lines: string[] }
  | { groups: CaseFieldGroup[] };

/** A field that sits inside a nested group. Nested groups go one level deep. */
export type CaseLeafField = {
  label: string;
  value: { text: string } | { lines: string[] };
};

export type CaseFieldGroup = {
  title: string;
  fields: CaseLeafField[];
};

export type CaseField = {
  label: string;
  value: CaseFieldValue;
};

/**
 * One block of a fields tab, in page order:
 * a heading (for example "Claimant details"), a titled group of fields (a summary card),
 * or fields without a group title.
 */
export type CaseDetailsBlock =
  | { type: 'heading'; text: string }
  | { type: 'group'; title: string; fields: CaseField[] }
  | { type: 'fields'; fields: CaseField[] };

export type CaseDocument = {
  name: string;
  href: string;
};

export type CaseFileFolder = {
  name: string;
  documents?: CaseDocument[];
};

export type CaseRefund = {
  status: string;
  amount: string;
  date: string;
  reference: string;
  reason: string;
};

type TabContextBase = {
  /** The tab's label, as CCD's tab definition names it. */
  label: string;
  /** Panel id; defaults to the label in kebab case. */
  id?: string;
  /** The panel's heading; defaults to the label. */
  heading?: string;
};

export type CaseDetailsTabContext =
  | (TabContextBase & { kind: 'fields'; blocks: CaseDetailsBlock[] })
  | (TabContextBase & {
      kind: 'caseFile';
      folders: CaseFileFolder[];
      searchAction?: string;
      searchValue?: string;
    })
  | (TabContextBase & {
      kind: 'serviceRequest';
      message?: string;
      refunds?: CaseRefund[];
    });

export type CaseDetailsEvent = {
  id: string;
  name: string;
};

export type CaseDetailsContext = {
  /** The 16-digit case reference, with or without dashes or spaces. */
  caseReference: string;
  /** Lines under the case number, for example "Property address: 1 Second Avenue". */
  titleLines?: string[];
  /** Events the user can start, in the order ExUI lists them under Next step. */
  events?: CaseDetailsEvent[];
  /** Where the Next step form goes; defaults to /cases/case-details/<reference>/trigger. */
  eventFormAction?: string;
  tabs?: CaseDetailsTabContext[];
};

type SummaryValueModel = { text: string } | { lines: string[] };

export type CaseFieldModel = {
  label: string;
  value:
    | SummaryValueModel
    | {
        groups: {
          title: string;
          headingLevel: number;
          fields: { label: string; value: SummaryValueModel }[];
        }[];
      };
};

export type CaseDetailsBlockModel =
  | { type: 'heading'; text: string; headingLevel: number }
  | { type: 'group'; title: string; headingLevel: number; fields: CaseFieldModel[] }
  | { type: 'fields'; fields: CaseFieldModel[] };

export type CaseDetailsTabModel =
  | { kind: 'fields'; id: string; label: string; heading: string; blocks: CaseDetailsBlockModel[] }
  | {
      kind: 'caseFile';
      id: string;
      label: string;
      heading: string;
      documentCount: number;
      search: {
        action: string;
        input: {
          id: string;
          name: string;
          type: 'search';
          label: { text: string };
          value?: string;
          spellcheck: false;
          autocomplete: 'off';
        };
        button: { text: string; classes: string };
      };
      folders: {
        summaryText: string;
        documents: CaseDocument[];
        emptyText: string;
      }[];
      viewerText: string;
    }
  | {
      kind: 'serviceRequest';
      id: string;
      label: string;
      heading: string;
      message: string;
      refunds: {
        heading: string;
        caption: string;
        head: { text: string }[];
        rows: { text: string; colspan?: number }[][];
      };
    };

export type CaseDetailsModel = {
  caseReference: string;
  title: string;
  titleLines: string[];
  nextStep?: {
    form: { action: string; method: 'get' };
    select: {
      id: string;
      name: string;
      label: { text: string };
      items: { value: string; text: string }[];
    };
    button: { text: string; type: 'submit' };
  };
  tabs: CaseDetailsTabModel[];
};
