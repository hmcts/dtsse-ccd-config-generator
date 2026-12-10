import {
  DEFAULT_APPLY_TEXT,
  DEFAULT_BACK_TO_TOP_HREF,
  DEFAULT_BACK_TO_TOP_TEXT,
  DEFAULT_FILTERS_FORM,
  DEFAULT_FILTERS_HEADING,
  DEFAULT_FILTERS_PANEL_ID,
  DEFAULT_HIDE_FILTER_TEXT,
  DEFAULT_RESET_TEXT,
  DEFAULT_SHOW_FILTER_TEXT,
  DEFAULT_WORKBASKET_FILTER_FIELDS
} from './defaults.js';
import type {
  FiltersResultsPageContext,
  FiltersResultsPageModel,
  WorkbasketFilterField,
  WorkbasketFilterRadioItem,
  WorkbasketFilterSelectItem,
  WorkbasketFiltersContext,
  WorkbasketFiltersModel,
  WorkbasketFiltersModelField
} from './types.js';

function mapSelectItems(
  items: WorkbasketFilterSelectItem[],
  value?: string
): WorkbasketFilterSelectItem[] {
  return items.map((item) => {
    const selected = value === undefined
      ? Boolean(item.selected)
      : item.value === value;

    return selected
      ? { value: item.value, text: item.text, selected: true }
      : { value: item.value, text: item.text };
  });
}

function mapRadioItems(
  items: WorkbasketFilterRadioItem[],
  value?: string
): WorkbasketFilterRadioItem[] {
  return items.map((item) => {
    const checked = value === undefined
      ? Boolean(item.checked)
      : item.value === value;

    return checked
      ? { value: item.value, text: item.text, checked: true }
      : { value: item.value, text: item.text };
  });
}

export function mapWorkbasketFilterField(
  field: WorkbasketFilterField
): WorkbasketFiltersModelField {
  if (field.kind === 'select') {
    return {
      kind: 'select',
      select: {
        id: field.id,
        name: field.name,
        label: {
          text: field.label,
          classes: 'govuk-label--s'
        },
        items: mapSelectItems(field.items, field.value)
      }
    };
  }

  return {
    kind: 'radios',
    radios: {
      idPrefix: field.id,
      name: field.name,
      fieldset: {
        legend: {
          text: field.label,
          classes: 'govuk-fieldset__legend--s'
        }
      },
      items: mapRadioItems(field.items, field.value)
    }
  };
}

export function buildWorkbasketFiltersModel(
  context: WorkbasketFiltersContext = {}
): WorkbasketFiltersModel {
  const panelId = context.panelId ?? DEFAULT_FILTERS_PANEL_ID;
  const heading = context.heading ?? DEFAULT_FILTERS_HEADING;
  const visible = context.visible ?? true;
  const fields = (context.fields ?? DEFAULT_WORKBASKET_FILTER_FIELDS)
    .map(mapWorkbasketFilterField);

  return {
    form: {
      method: context.form?.method ?? DEFAULT_FILTERS_FORM.method,
      action: context.form?.action ?? DEFAULT_FILTERS_FORM.action
    },
    heading,
    headingId: `${panelId}-heading`,
    panelId,
    visible,
    hideButton: {
      text: context.hideButtonText ?? DEFAULT_HIDE_FILTER_TEXT,
      classes: 'govuk-button--secondary',
      type: 'button',
      attributes: {
        'aria-controls': panelId,
        'aria-expanded': visible ? 'true' : 'false',
        'data-workbasket-filters-toggle': 'hide'
      }
    },
    showButton: {
      text: context.showButtonText ?? DEFAULT_SHOW_FILTER_TEXT,
      classes: 'govuk-button--secondary',
      type: 'button',
      attributes: {
        'aria-controls': panelId,
        'aria-expanded': visible ? 'true' : 'false',
        'data-workbasket-filters-toggle': 'show'
      }
    },
    applyButton: {
      text: context.applyButtonText ?? DEFAULT_APPLY_TEXT
    },
    resetButton: {
      text: context.resetButtonText ?? DEFAULT_RESET_TEXT,
      classes: 'govuk-button--secondary',
      type: 'reset'
    },
    showBackToTop: context.showBackToTop ?? true,
    backToTop: {
      text: context.backToTopText ?? DEFAULT_BACK_TO_TOP_TEXT,
      href: context.backToTopHref ?? DEFAULT_BACK_TO_TOP_HREF
    },
    fields
  };
}

function cloneResultsTable(
  table: NonNullable<FiltersResultsPageContext['resultsTable']>
): NonNullable<FiltersResultsPageModel['resultsTable']> {
  return {
    ...(table.caption ? { caption: table.caption } : {}),
    ...(table.captionClasses ? { captionClasses: table.captionClasses } : {}),
    ...(table.firstCellIsHeader !== undefined
      ? { firstCellIsHeader: table.firstCellIsHeader }
      : {}),
    ...(table.classes ? { classes: table.classes } : {}),
    ...(table.attributes ? { attributes: { ...table.attributes } } : {}),
    head: table.head.map((cell) => ({ ...cell })),
    rows: table.rows.map((row) => row.map((cell) => ({ ...cell })))
  };
}

function clonePagination(
  pagination: NonNullable<FiltersResultsPageContext['pagination']>
): NonNullable<FiltersResultsPageModel['pagination']> {
  return {
    ...(pagination.landmarkLabel
      ? { landmarkLabel: pagination.landmarkLabel }
      : {}),
    ...(pagination.classes ? { classes: pagination.classes } : {}),
    ...(pagination.attributes
      ? { attributes: { ...pagination.attributes } }
      : {}),
    ...(pagination.previous
      ? { previous: { ...pagination.previous } }
      : {}),
    ...(pagination.next ? { next: { ...pagination.next } } : {}),
    ...(pagination.items
      ? {
          items: pagination.items.map((item) => ({ ...item }))
        }
      : {})
  };
}

/**
 * Builds a Case list / Find case page model for `hmctsUiFiltersResultsPage`.
 *
 * Layout uses the Design System grid (`govuk-grid-column-one-third` filters +
 * `govuk-grid-column-two-thirds` results) — no custom column widths.
 *
 * Prefer `resultsTable` (+ optional `pagination` / `resultsSummary`) when there
 * are cases to show. Use `notificationBanner` for the empty state.
 */
export function buildFiltersResultsPageModel(
  context: FiltersResultsPageContext
): FiltersResultsPageModel {
  return {
    heading: context.heading,
    filters: context.filters ?? buildWorkbasketFiltersModel(context.filtersContext),
    ...(context.notificationBanner
      ? { notificationBanner: { ...context.notificationBanner } }
      : {}),
    ...(context.resultsSummary
      ? { resultsSummary: context.resultsSummary }
      : {}),
    ...(context.resultsTable
      ? { resultsTable: cloneResultsTable(context.resultsTable) }
      : {}),
    ...(context.pagination
      ? { pagination: clonePagination(context.pagination) }
      : {})
  };
}
