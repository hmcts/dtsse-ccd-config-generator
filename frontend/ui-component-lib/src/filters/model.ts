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
    backToTop: {
      text: context.backToTopText ?? DEFAULT_BACK_TO_TOP_TEXT,
      href: context.backToTopHref ?? DEFAULT_BACK_TO_TOP_HREF
    },
    fields
  };
}
