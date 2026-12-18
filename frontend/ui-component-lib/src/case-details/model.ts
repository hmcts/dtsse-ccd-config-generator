import {
  DEFAULT_CASE_FILE_EMPTY_FOLDER_TEXT,
  DEFAULT_CASE_FILE_SEARCH_BUTTON_TEXT,
  DEFAULT_CASE_FILE_SEARCH_LABEL,
  DEFAULT_CASE_FILE_VIEWER_TEXT,
  DEFAULT_CASE_NUMBER_LABEL,
  DEFAULT_NEXT_STEP_BUTTON_TEXT,
  DEFAULT_NEXT_STEP_LABEL,
  DEFAULT_NO_REFUNDS_TEXT,
  DEFAULT_REFUNDS_HEAD,
  DEFAULT_REFUNDS_HEADING,
  DEFAULT_SERVICE_REQUEST_MESSAGE
} from './defaults.js';
import type {
  CaseDetailsBlock,
  CaseDetailsBlockModel,
  CaseDetailsContext,
  CaseDetailsModel,
  CaseDetailsTabContext,
  CaseDetailsTabModel,
  CaseField,
  CaseFieldModel
} from './types.js';

/** 1111222233334444 → 1111-2222-3333-4444; anything that is not 16 digits is returned trimmed. */
export function formatCaseReference(reference: string): string {
  const digits = reference.replace(/[\s-]/g, '');
  return /^\d{16}$/.test(digits)
    ? digits.replace(/(\d{4})(?=\d)/g, '$1-')
    : reference.trim();
}

function kebab(label: string): string {
  return label
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-|-$/g, '');
}

function fieldModel(field: CaseField, groupHeadingLevel: number): CaseFieldModel {
  if ('groups' in field.value) {
    return {
      label: field.label,
      value: {
        groups: field.value.groups.map((group) => ({
          title: group.title,
          headingLevel: groupHeadingLevel,
          fields: group.fields.map((leaf) => ({ label: leaf.label, value: leaf.value }))
        }))
      }
    };
  }
  return { label: field.label, value: field.value };
}

/**
 * Heading levels follow the page outline: h1 case number, h2 tab panel, h3 section
 * headings. A card is one level below the latest section heading (h3 before any), and
 * a nested group one level below the card or list holding it.
 */
function blockModels(blocks: CaseDetailsBlock[]): CaseDetailsBlockModel[] {
  let cardLevel = 3;
  return blocks.map((block) => {
    if (block.type === 'heading') {
      cardLevel = 4;
      return { type: 'heading', text: block.text, headingLevel: 3 };
    }
    if (block.type === 'group') {
      return {
        type: 'group',
        title: block.title,
        headingLevel: cardLevel,
        fields: block.fields.map((field) => fieldModel(field, cardLevel + 1))
      };
    }
    return {
      type: 'fields',
      fields: block.fields.map((field) => fieldModel(field, cardLevel))
    };
  });
}

function tabModel(tab: CaseDetailsTabContext, caseReference: string): CaseDetailsTabModel {
  const id = tab.id ?? kebab(tab.label);
  const heading = tab.heading ?? tab.label;

  if (tab.kind === 'fields') {
    return { kind: 'fields', id, label: tab.label, heading, blocks: blockModels(tab.blocks) };
  }

  if (tab.kind === 'caseFile') {
    const documentCount = tab.folders.reduce(
      (count, folder) => count + (folder.documents?.length ?? 0),
      0
    );
    return {
      kind: 'caseFile',
      id,
      label: tab.label,
      heading,
      documentCount,
      search: {
        action: tab.searchAction ?? `/cases/case-details/${caseReference}#${id}`,
        input: {
          id: `${id}-search`,
          name: 'documentName',
          type: 'search',
          label: { text: DEFAULT_CASE_FILE_SEARCH_LABEL },
          ...(tab.searchValue ? { value: tab.searchValue } : {}),
          spellcheck: false,
          autocomplete: 'off'
        },
        button: {
          text: DEFAULT_CASE_FILE_SEARCH_BUTTON_TEXT,
          classes: 'govuk-button--secondary'
        }
      },
      folders: tab.folders.map((folder) => {
        const documents = folder.documents ?? [];
        return {
          summaryText: `${folder.name} (${documents.length})`,
          documents,
          emptyText: DEFAULT_CASE_FILE_EMPTY_FOLDER_TEXT
        };
      }),
      viewerText: DEFAULT_CASE_FILE_VIEWER_TEXT
    };
  }

  const refunds = tab.refunds ?? [];
  return {
    kind: 'serviceRequest',
    id,
    label: tab.label,
    heading,
    message: tab.message ?? DEFAULT_SERVICE_REQUEST_MESSAGE,
    refunds: {
      heading: DEFAULT_REFUNDS_HEADING,
      caption: DEFAULT_REFUNDS_HEADING,
      head: DEFAULT_REFUNDS_HEAD.map((text) => ({ text })),
      rows:
        refunds.length > 0
          ? refunds.map((refund) => [
              { text: refund.status },
              { text: refund.amount },
              { text: refund.date },
              { text: refund.reference },
              { text: refund.reason }
            ])
          : [[{ text: DEFAULT_NO_REFUNDS_TEXT, colspan: DEFAULT_REFUNDS_HEAD.length }]]
    }
  };
}

/**
 * Builds the Manage Cases case view (case details page) for `hmctsUiCaseDetails`:
 * the case heading, the Next step event form and the CCD tabs.
 * Field values are plain text; the macro renders every component from govuk-frontend.
 */
export function buildCaseDetailsModel(context: CaseDetailsContext): CaseDetailsModel {
  const caseReference = formatCaseReference(context.caseReference);
  const pathReference = caseReference.replace(/-/g, '');
  const events = context.events ?? [];

  return {
    caseReference,
    title: `${DEFAULT_CASE_NUMBER_LABEL}: ${caseReference}`,
    titleLines: context.titleLines ?? [],
    ...(events.length > 0
      ? {
          nextStep: {
            form: {
              action:
                context.eventFormAction ?? `/cases/case-details/${pathReference}/trigger`,
              method: 'get' as const
            },
            select: {
              id: 'next-step',
              name: 'event',
              label: { text: DEFAULT_NEXT_STEP_LABEL },
              items: events.map((event) => ({ value: event.id, text: event.name }))
            },
            button: { text: DEFAULT_NEXT_STEP_BUTTON_TEXT, type: 'submit' as const }
          }
        }
      : {}),
    tabs: (context.tabs ?? []).map((tab) => tabModel(tab, pathReference))
  };
}
