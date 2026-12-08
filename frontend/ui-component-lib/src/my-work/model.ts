import {
  DEFAULT_MY_WORK_HEADING,
  DEFAULT_MY_WORK_SECTIONS,
  DEFAULT_WORK_FILTER
} from './defaults.js';
import type {
  MyWorkContext,
  MyWorkFilter,
  MyWorkModel,
  MyWorkTab
} from './types.js';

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

function buildWorkFilter(
  override: MyWorkContext['workFilter']
): MyWorkFilter {
  const locationItems = override?.locationItems
    ?? override?.locationSelect?.items
    ?? DEFAULT_WORK_FILTER.locationSelect.items;

  return {
    detailsSummaryText:
      override?.detailsSummaryText ?? DEFAULT_WORK_FILTER.detailsSummaryText,
    form: {
      action: override?.form?.action ?? DEFAULT_WORK_FILTER.form.action,
      method: override?.form?.method ?? DEFAULT_WORK_FILTER.form.method
    },
    locationSelect: {
      id: override?.locationSelect?.id ?? DEFAULT_WORK_FILTER.locationSelect.id,
      name: override?.locationSelect?.name ?? DEFAULT_WORK_FILTER.locationSelect.name,
      label: {
        text:
          override?.locationSelect?.label?.text
          ?? DEFAULT_WORK_FILTER.locationSelect.label.text,
        classes: override?.locationSelect?.label?.classes
          ? override.locationSelect.label.classes
          : DEFAULT_WORK_FILTER.locationSelect.label.classes
      },
      items: locationItems.map((item) => ({ ...item }))
    },
    applyButton: {
      ...DEFAULT_WORK_FILTER.applyButton,
      ...override?.applyButton
    },
    resetButton: {
      ...DEFAULT_WORK_FILTER.resetButton,
      ...override?.resetButton
    }
  };
}

/**
 * Builds the My work page model for `hmctsUiMyWork`.
 *
 * Panel HTML is filled by the Nunjucks template from `sections` so hosts do not
 * need to pre-render table markup. Work filter uses `govukDetails` + form macros
 * (progressive enhancement) instead of a dead toggle button.
 */
export function buildMyWorkModel(context: MyWorkContext = {}): MyWorkModel {
  const sections = cloneSections(context.sections ?? DEFAULT_MY_WORK_SECTIONS);
  const showWorkFilter = context.showWorkFilter !== false;
  const workFilter = showWorkFilter ? buildWorkFilter(context.workFilter) : undefined;

  return {
    heading: context.heading ?? DEFAULT_MY_WORK_HEADING,
    showWorkFilter,
    ...(workFilter ? { workFilter } : {}),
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
