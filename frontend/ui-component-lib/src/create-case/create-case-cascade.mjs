/**
 * Progressive enhancement for Create case dependent selects.
 *
 * Expects the SSR markup from `hmctsUiCreateCase`:
 * - `[data-module="hmcts-ui-create-case"]` root
 * - JSON in `[data-create-case-cascade]` and `[data-create-case-placeholder]`
 * - selects marked with `data-create-case-field`
 *
 * Hosts can copy this module or load it from the package path
 * `src/create-case/create-case-cascade.mjs`.
 *
 * @param {ParentNode} [root=document]
 */
export function initCreateCaseCascade(root = document) {
  const moduleRoot = root.querySelector?.('[data-module="hmcts-ui-create-case"]')
    ?? (root instanceof Element && root.matches?.('[data-module="hmcts-ui-create-case"]')
      ? root
      : null);

  if (!moduleRoot) {
    return;
  }

  const cascadeEl = moduleRoot.querySelector('[data-create-case-cascade]');
  const placeholderEl = moduleRoot.querySelector('[data-create-case-placeholder]');
  if (!cascadeEl?.textContent || !placeholderEl?.textContent) {
    throw new Error('Create case cascade data not found');
  }

  const cascade = JSON.parse(cascadeEl.textContent);
  const placeholderText = JSON.parse(placeholderEl.textContent);

  const jurisdiction = moduleRoot.querySelector('[data-create-case-field="jurisdiction"]');
  const caseType = moduleRoot.querySelector('[data-create-case-field="case-type"]');
  const event = moduleRoot.querySelector('[data-create-case-field="event"]');

  if (!(jurisdiction instanceof HTMLSelectElement)
    || !(caseType instanceof HTMLSelectElement)
    || !(event instanceof HTMLSelectElement)) {
    throw new Error('Create case selects not found');
  }

  function setOptions(select, items, selectedValue = '') {
    select.replaceChildren();

    const placeholder = document.createElement('option');
    placeholder.value = '';
    placeholder.textContent = placeholderText;
    if (!selectedValue) {
      placeholder.selected = true;
    }
    select.append(placeholder);

    for (const item of items) {
      const option = document.createElement('option');
      option.value = item.value;
      option.textContent = item.text;
      if (item.value === selectedValue) {
        option.selected = true;
      }
      select.append(option);
    }
  }

  function refreshCaseType() {
    const jurisdictionValue = jurisdiction.value;
    const items = jurisdictionValue
      ? (cascade.caseTypesByJurisdiction[jurisdictionValue] ?? [])
      : [];

    setOptions(caseType, items);
    caseType.disabled = !jurisdictionValue;
    refreshEvent();
  }

  function refreshEvent() {
    const caseTypeValue = caseType.value;
    const items = caseTypeValue
      ? (cascade.eventsByCaseType[caseTypeValue] ?? [])
      : [];

    setOptions(event, items);
    event.disabled = !caseTypeValue;
  }

  jurisdiction.addEventListener('change', refreshCaseType);
  caseType.addEventListener('change', refreshEvent);
}

if (typeof document !== 'undefined') {
  initCreateCaseCascade(document);
}
