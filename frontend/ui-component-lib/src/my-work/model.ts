import {
  DEFAULT_MY_WORK_HEADING,
  DEFAULT_MY_WORK_SECTIONS,
  DEFAULT_SHOW_WORK_FILTER_TEXT
} from './defaults.js';
import type { MyWorkContext, MyWorkModel, MyWorkTab } from './types.js';

function cloneSections(sections: MyWorkTab[]): MyWorkTab[] {
  return sections.map((section) => ({
    id: section.id,
    label: section.label,
    table: {
      caption: section.table.caption,
      attributes: { ...section.table.attributes },
      head: section.table.head.map((cell) => ({
        text: cell.text,
        ...(cell.attributes ? { attributes: { ...cell.attributes } } : {})
      })),
      rows: section.table.rows.map((row) =>
        row.map((cell) => ({
          text: cell.text,
          ...(cell.attributes ? { attributes: { ...cell.attributes } } : {})
        }))
      ),
      ...(section.table.emptyMessage
        ? { emptyMessage: section.table.emptyMessage }
        : {}),
      ...(section.table.summaryHtml
        ? { summaryHtml: section.table.summaryHtml }
        : {})
    }
  }));
}

/**
 * Builds the My work page model for `hmctsUiMyWork`.
 *
 * Panel HTML is filled by the Nunjucks template from `sections` so hosts do not
 * need to pre-render table markup. The `tabs.items[].panel.html` placeholders
 * are left empty for the template to replace.
 */
export function buildMyWorkModel(context: MyWorkContext = {}): MyWorkModel {
  const sections = cloneSections(context.sections ?? DEFAULT_MY_WORK_SECTIONS);

  return {
    heading: context.heading ?? DEFAULT_MY_WORK_HEADING,
    showFilterButton: {
      text: context.showFilterButtonText ?? DEFAULT_SHOW_WORK_FILTER_TEXT,
      classes: 'govuk-button--secondary',
      type: 'button',
      attributes: {
        'data-module': 'govuk-button'
      }
    },
    tabs: {
      items: sections.map((section) => ({
        id: section.id,
        label: section.label,
        panel: {
          html: ''
        }
      }))
    },
    sections
  };
}
