import {
  DEFAULT_CASE_TYPE_ID,
  DEFAULT_CASE_TYPES_BY_JURISDICTION,
  DEFAULT_CREATE_CASE_FORM,
  DEFAULT_CREATE_CASE_HEADING,
  DEFAULT_EVENT_ID,
  DEFAULT_EVENTS_BY_CASE_TYPE,
  DEFAULT_JURISDICTION_ID,
  DEFAULT_JURISDICTIONS,
  DEFAULT_PLACEHOLDER_TEXT,
  DEFAULT_START_BUTTON_TEXT
} from './defaults.js';
import type {
  CreateCaseCascade,
  CreateCaseContext,
  CreateCaseModel,
  CreateCaseSelectItem,
  CreateCaseSelectParams
} from './types.js';

function cloneItems(items: CreateCaseSelectItem[]): CreateCaseSelectItem[] {
  return items.map((item) => ({
    value: item.value,
    text: item.text,
    ...(item.selected ? { selected: true } : {}),
    ...(item.disabled ? { disabled: true } : {})
  }));
}

function cloneCascadeMap(
  map: Record<string, CreateCaseSelectItem[]>
): Record<string, CreateCaseSelectItem[]> {
  return Object.fromEntries(
    Object.entries(map).map(([key, items]) => [key, cloneItems(items)])
  );
}

function withSelection(
  items: CreateCaseSelectItem[],
  value: string | undefined
): CreateCaseSelectItem[] {
  return items.map((item) => {
    const selected = value === undefined
      ? Boolean(item.selected)
      : item.value === value;

    return selected
      ? { value: item.value, text: item.text, selected: true }
      : { value: item.value, text: item.text };
  });
}

function withPlaceholder(
  items: CreateCaseSelectItem[],
  placeholderText: string,
  value: string | undefined
): CreateCaseSelectItem[] {
  const matched = Boolean(
    value
    && items.some((item) => item.value === value)
  );
  const placeholder: CreateCaseSelectItem = {
    value: '',
    text: placeholderText,
    ...(!matched ? { selected: true } : {})
  };

  return [
    placeholder,
    ...withSelection(items, matched ? value : undefined)
  ];
}

function buildSelect(params: {
  id: string;
  name: string;
  label: string;
  items: CreateCaseSelectItem[];
  disabled: boolean;
  attributes: Record<string, string>;
}): CreateCaseSelectParams {
  return {
    id: params.id,
    name: params.name,
    label: {
      text: params.label
    },
    items: params.items,
    attributes: params.attributes,
    ...(params.disabled ? { disabled: true } : {})
  };
}

/**
 * Builds the Create Case filter model for `hmctsUiCreateCase`.
 *
 * Case type is disabled until a jurisdiction is selected; Event is disabled
 * until a case type is selected. Cascade maps are cloned onto the model so
 * hosts (or the local demo) can refresh dependent options in the browser.
 */
export function buildCreateCaseModel(
  context: CreateCaseContext = {}
): CreateCaseModel {
  const placeholderText = context.placeholderText ?? DEFAULT_PLACEHOLDER_TEXT;
  const jurisdictions = cloneItems(
    context.jurisdictions ?? DEFAULT_JURISDICTIONS
  );
  const caseTypesByJurisdiction = cloneCascadeMap(
    context.caseTypesByJurisdiction ?? DEFAULT_CASE_TYPES_BY_JURISDICTION
  );
  const eventsByCaseType = cloneCascadeMap(
    context.eventsByCaseType ?? DEFAULT_EVENTS_BY_CASE_TYPE
  );

  const jurisdictionValue = context.jurisdictionValue;
  const caseTypeValue = context.caseTypeValue;
  const eventValue = context.eventValue;

  const hasJurisdiction = jurisdictions.some(
    (item) => item.value === jurisdictionValue
  );
  const caseTypeItems = hasJurisdiction
    ? (caseTypesByJurisdiction[jurisdictionValue as string] ?? [])
    : [];
  const hasCaseType = caseTypeItems.some(
    (item) => item.value === caseTypeValue
  );
  const eventItems = hasCaseType
    ? (eventsByCaseType[caseTypeValue as string] ?? [])
    : [];

  const cascade: CreateCaseCascade = {
    caseTypesByJurisdiction,
    eventsByCaseType
  };

  return {
    heading: context.heading ?? DEFAULT_CREATE_CASE_HEADING,
    form: {
      method: context.form?.method ?? DEFAULT_CREATE_CASE_FORM.method,
      action: context.form?.action ?? DEFAULT_CREATE_CASE_FORM.action
    },
    jurisdiction: buildSelect({
      id: context.jurisdictionId ?? DEFAULT_JURISDICTION_ID,
      name: 'jurisdiction',
      label: 'Jurisdiction',
      items: withPlaceholder(jurisdictions, placeholderText, jurisdictionValue),
      disabled: false,
      attributes: {
        'data-create-case-field': 'jurisdiction'
      }
    }),
    caseType: buildSelect({
      id: context.caseTypeId ?? DEFAULT_CASE_TYPE_ID,
      name: 'case-type',
      label: 'Case type',
      items: withPlaceholder(caseTypeItems, placeholderText, caseTypeValue),
      disabled: !hasJurisdiction,
      attributes: {
        'data-create-case-field': 'case-type'
      }
    }),
    event: buildSelect({
      id: context.eventId ?? DEFAULT_EVENT_ID,
      name: 'event',
      label: 'Event',
      items: withPlaceholder(eventItems, placeholderText, eventValue),
      disabled: !hasCaseType,
      attributes: {
        'data-create-case-field': 'event'
      }
    }),
    startButton: {
      text: context.startButtonText ?? DEFAULT_START_BUTTON_TEXT
    },
    cascade,
    placeholderText
  };
}
