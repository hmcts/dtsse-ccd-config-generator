import {
  DEFAULT_DETAILS_SUMMARY,
  DEFAULT_DETAILS_TEXT,
  DEFAULT_SEARCH_BUTTON_TEXT,
  DEFAULT_SEARCH_CASES_FORM,
  DEFAULT_SEARCH_CASES_HEADING,
  DEFAULT_SEARCH_CASES_INTRO,
  DEFAULT_SERVICE_ITEMS
} from './defaults.js';
import type {
  SearchCasesContext,
  SearchCasesDateInputParams,
  SearchCasesModel,
  SearchCasesSelectParams
} from './types.js';

function buildDateInput(
  id: string,
  namePrefix: string,
  legend: string,
  values?: { day?: string; month?: string; year?: string }
): SearchCasesDateInputParams {
  return {
    id,
    namePrefix,
    fieldset: {
      legend: {
        text: legend
      }
    },
    items: [
      {
        name: 'day',
        classes: 'govuk-input--width-2',
        ...(values?.day ? { value: values.day } : {})
      },
      {
        name: 'month',
        classes: 'govuk-input--width-2',
        ...(values?.month ? { value: values.month } : {})
      },
      {
        name: 'year',
        classes: 'govuk-input--width-4',
        ...(values?.year ? { value: values.year } : {})
      }
    ]
  };
}

function buildServicesSelect(
  items: Array<{ value: string; text: string; selected?: boolean }>,
  value?: string
): SearchCasesSelectParams {
  return {
    id: 'search-services',
    name: 'services',
    label: {
      text: 'Services'
    },
    items: items.map((item) => {
      const selected = value === undefined
        ? Boolean(item.selected)
        : item.value === value;

      return selected
        ? { value: item.value, text: item.text, selected: true }
        : { value: item.value, text: item.text };
    })
  };
}

/**
 * Builds the Search cases page model for `hmctsUiSearchCases`.
 *
 * Field objects are shaped for official GOV.UK Frontend macros (`govukInput`,
 * `govukDateInput`, `govukSelect`, `govukDetails`, `govukButton`).
 */
export function buildSearchCasesModel(
  context: SearchCasesContext = {}
): SearchCasesModel {
  const values = context.values ?? {};

  return {
    heading: context.heading ?? DEFAULT_SEARCH_CASES_HEADING,
    intro: context.intro ?? DEFAULT_SEARCH_CASES_INTRO,
    form: {
      method: context.form?.method ?? DEFAULT_SEARCH_CASES_FORM.method,
      action: context.form?.action ?? DEFAULT_SEARCH_CASES_FORM.action
    },
    details: {
      summaryText: context.detailsSummaryText ?? DEFAULT_DETAILS_SUMMARY,
      text: context.detailsText ?? DEFAULT_DETAILS_TEXT
    },
    caseReference: {
      id: 'search-case-reference',
      name: 'case-reference',
      label: {
        text: '16-digit case reference'
      },
      ...(values.caseReference ? { value: values.caseReference } : {}),
      attributes: {
        inputmode: 'numeric',
        spellcheck: 'false'
      }
    },
    otherReference: {
      id: 'search-other-reference',
      name: 'other-reference',
      label: {
        text: 'Other reference'
      },
      hint: {
        text: 'Any other reference to identify a case, for example National Insurance number or system reference.'
      },
      ...(values.otherReference ? { value: values.otherReference } : {})
    },
    name: {
      id: 'search-name',
      name: 'name',
      label: {
        text: 'Name'
      },
      hint: {
        text: 'For example, name of a party or solicitor.'
      },
      autocomplete: 'name',
      ...(values.name ? { value: values.name } : {})
    },
    addressLine1: {
      id: 'search-address-line-1',
      name: 'address-line-1',
      label: {
        text: 'First line of address'
      },
      autocomplete: 'address-line1',
      ...(values.addressLine1 ? { value: values.addressLine1 } : {})
    },
    postcode: {
      id: 'search-postcode',
      name: 'postcode',
      label: {
        text: 'Postcode'
      },
      classes: 'govuk-input--width-10',
      autocomplete: 'postal-code',
      ...(values.postcode ? { value: values.postcode } : {})
    },
    email: {
      id: 'search-email',
      name: 'email',
      type: 'email',
      label: {
        text: 'Email address'
      },
      autocomplete: 'email',
      spellcheck: false,
      ...(values.email ? { value: values.email } : {})
    },
    dateOfBirth: buildDateInput(
      'search-date-of-birth',
      'date-of-birth',
      'Date of birth',
      values.dateOfBirth
    ),
    dateOfDeath: buildDateInput(
      'search-date-of-death',
      'date-of-death',
      'Date of death',
      values.dateOfDeath
    ),
    services: buildServicesSelect(
      context.serviceItems ?? DEFAULT_SERVICE_ITEMS,
      context.serviceValue
    ),
    searchButton: {
      text: context.searchButtonText ?? DEFAULT_SEARCH_BUTTON_TEXT
    }
  };
}
