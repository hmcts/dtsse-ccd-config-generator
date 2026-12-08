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
 * @param {ParentNode} [root]
 * @param {{ document?: Document }} [options]
 */
export function initCreateCaseCascade(
  root = typeof document !== 'undefined' ? document : undefined,
  options = {}
) {
  if (!root) {
    return;
  }

  const doc = resolveDocument(root, options);
  if (!doc) {
    return;
  }

  const moduleRoot = root.querySelector?.('[data-module="hmcts-ui-create-case"]')
    ?? (isElement(root) && root.matches?.('[data-module="hmcts-ui-create-case"]')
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

  if (!isSelectElement(jurisdiction)
    || !isSelectElement(caseType)
    || !isSelectElement(event)) {
    throw new Error('Create case selects not found');
  }

  function setOptions(select, items, selectedValue = '') {
    select.replaceChildren();

    const placeholder = doc.createElement('option');
    placeholder.value = '';
    placeholder.textContent = placeholderText;
    if (!selectedValue) {
      placeholder.selected = true;
    }
    select.append(placeholder);

    for (const item of items) {
      const option = doc.createElement('option');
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

function resolveDocument(root, options = {}) {
  if (options.document) {
    return options.document;
  }

  if (root.ownerDocument) {
    return root.ownerDocument;
  }

  if (typeof Document !== 'undefined' && root instanceof Document) {
    return root;
  }

  if (typeof document !== 'undefined') {
    return document;
  }

  return undefined;
}

function isElement(node) {
  return Boolean(
    node
    && typeof node === 'object'
    && typeof node.matches === 'function'
    && typeof node.querySelector === 'function'
  );
}

function isSelectElement(el) {
  return Boolean(el && String(el.tagName).toUpperCase() === 'SELECT');
}

if (typeof document !== 'undefined') {
  initCreateCaseCascade(document);
}
