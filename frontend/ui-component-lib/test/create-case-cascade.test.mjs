import assert from 'node:assert/strict';
import test from 'node:test';
import { initCreateCaseCascade } from '../src/create-case/create-case-cascade.mjs';

function createOption() {
  return {
    tagName: 'OPTION',
    value: '',
    textContent: '',
    selected: false
  };
}

function createSelect() {
  const select = {
    tagName: 'SELECT',
    value: '',
    disabled: false,
    children: [],
    listeners: {},
    replaceChildren(...nodes) {
      this.children = nodes;
    },
    append(...nodes) {
      this.children.push(...nodes);
    },
    addEventListener(type, handler) {
      this.listeners[type] = handler;
    }
  };
  return select;
}

function createRoot({ cascade, placeholder, jurisdiction, caseType, event }) {
  const fields = {
    jurisdiction,
    'case-type': caseType,
    event
  };

  return {
    querySelector(selector) {
      if (selector === '[data-module="hmcts-ui-create-case"]') {
        return this;
      }
      if (selector === '[data-create-case-cascade]') {
        return { textContent: JSON.stringify(cascade) };
      }
      if (selector === '[data-create-case-placeholder]') {
        return { textContent: JSON.stringify(placeholder) };
      }
      const fieldMatch = selector.match(/data-create-case-field="([^"]+)"/);
      if (fieldMatch) {
        return fields[fieldMatch[1]] ?? null;
      }
      return null;
    },
    matches(selector) {
      return selector === '[data-module="hmcts-ui-create-case"]';
    }
  };
}

test('initCreateCaseCascade refreshes dependent selects on change', () => {
  const jurisdiction = createSelect();
  const caseType = createSelect();
  const event = createSelect();
  caseType.disabled = true;
  event.disabled = true;

  const root = createRoot({
    cascade: {
      caseTypesByJurisdiction: {
        DIVORCE: [{ value: 'NFD', text: 'Divorce' }]
      },
      eventsByCaseType: {
        NFD: [{ value: 'create', text: 'Create' }]
      }
    },
    placeholder: '--Select a value--',
    jurisdiction,
    caseType,
    event
  });

  const doc = {
    createElement(tagName) {
      assert.equal(tagName, 'option');
      return createOption();
    }
  };

  initCreateCaseCascade(root, { document: doc });

  jurisdiction.value = 'DIVORCE';
  jurisdiction.listeners.change();

  assert.equal(caseType.disabled, false);
  assert.equal(caseType.children.length, 2);
  assert.equal(caseType.children[1].value, 'NFD');
  assert.equal(event.disabled, true);

  caseType.value = 'NFD';
  caseType.listeners.change();

  assert.equal(event.disabled, false);
  assert.equal(event.children[1].value, 'create');
});

test('initCreateCaseCascade no-ops without a Create case root', () => {
  assert.doesNotThrow(() => initCreateCaseCascade({
    querySelector() {
      return null;
    }
  }, { document: { createElement: createOption } }));
});

test('initCreateCaseCascade uses ownerDocument when options.document is omitted', () => {
  const jurisdiction = createSelect();
  const caseType = createSelect();
  const event = createSelect();
  const root = createRoot({
    cascade: {
      caseTypesByJurisdiction: {},
      eventsByCaseType: {}
    },
    placeholder: '--Select a value--',
    jurisdiction,
    caseType,
    event
  });
  root.ownerDocument = {
    createElement(tagName) {
      assert.equal(tagName, 'option');
      return createOption();
    }
  };

  assert.doesNotThrow(() => initCreateCaseCascade(root));
  assert.equal(typeof jurisdiction.listeners.change, 'function');
});