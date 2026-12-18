/**
 * Mounts the Docweave fixtures on the component gallery (/components).
 *
 * Docweave editing needs JavaScript by design (judicial users on court
 * devices), so these fixtures are mounted here rather than rendered on the
 * server. The GOV.UK inputs beside them are rendered by govuk-frontend macros
 * in components.njk; facts in the document name those inputs as their source.
 */
import {
  buildDoc,
  createDocEditor,
  parseTemplateFragment,
  renderHtml,
  TemplateRequestError
} from '/assets/docweave/docweave.js';

function buildOrder({ address, deadline }) {
  return buildDoc((doc) => {
    doc.paragraph('heading', 'IT IS ORDERED THAT:');
    doc.orderedList('clauses', (list) => {
      list.item('possession', (content) => {
        content
          .text('The defendant must give up possession of the property on or before ')
          .fact('deadline', deadline, { sourceId: 'docweave-deadline' })
          .text('.');
      });
      list.item('costs', "The defendant must pay the claimant's costs:", (item) => {
        item.orderedList('costs-terms', (terms) => {
          terms.item('costs-fixed', 'fixed costs of £300;');
          terms.item('costs-when', 'payable within 14 days.');
        });
      });
    });
    // Ends with a fact, so Chrome and Safari add ProseMirror's separator image.
    doc.paragraph('address', (content) => {
      content
        .text('Property: ')
        .fact('address', address, { sourceId: 'docweave-address' });
    });
  });
}

/** Holds templates in memory, so the gallery needs no template service. */
function createGalleryTemplateProvider() {
  const templates = new Map();
  const conflict = () =>
    new TemplateRequestError('This template was changed elsewhere. Reload it before saving.', 409);

  function store(id, input, revision) {
    parseTemplateFragment(input.content);
    const template = {
      id,
      title: input.title,
      revision,
      updatedAt: new Date().toISOString(),
      content: structuredClone(input.content)
    };
    templates.set(id, template);
    return structuredClone(template);
  }

  store('adjournment', {
    title: 'Adjournment',
    content: {
      schema: 'docweave-template',
      version: 1,
      content: {
        type: 'doc',
        content: [{
          type: 'paragraph',
          content: [{
            type: 'text',
            text: 'The hearing is adjourned to a date to be fixed, with a time estimate of 2 hours.'
          }]
        }]
      }
    }
  }, 1);

  return {
    async search(query) {
      const wanted = query.trim().toLocaleLowerCase();
      return {
        items: [...templates.values()]
          .filter((template) => template.title.toLocaleLowerCase().includes(wanted))
          .sort((left, right) => left.title.localeCompare(right.title))
          .map((template) => structuredClone(template))
      };
    },
    async create(input) {
      return store(crypto.randomUUID(), input, 1);
    },
    async update(id, input) {
      const current = templates.get(id);
      if (!current || current.revision !== input.expectedRevision) throw conflict();
      return store(id, input, current.revision + 1);
    },
    async delete(id, expectedRevision) {
      const current = templates.get(id);
      if (!current || current.revision !== expectedRevision) throw conflict();
      templates.delete(id);
    }
  };
}

function mountOrder() {
  const mount = document.querySelector('[data-docweave-fixture="order"]');
  const output = document.querySelector('[data-docweave-output="order"]');
  const deadline = document.querySelector('#docweave-deadline');
  const address = document.querySelector('#docweave-address');
  if (!mount || !output || !deadline || !address) return;

  const controller = createDocEditor({
    mount,
    label: 'Order',
    onChange(snapshot) {
      output.innerHTML = renderHtml(snapshot, { changes: true });
    }
  });
  const render = () =>
    controller.render(buildOrder({ address: address.value, deadline: deadline.value }));
  deadline.addEventListener('input', render);
  address.addEventListener('input', render);
  render();
}

function mountTemplates() {
  const mount = document.querySelector('[data-docweave-fixture="templates"]');
  if (!mount) return;

  const controller = createDocEditor({
    mount,
    label: 'Directions',
    templates: { provider: createGalleryTemplateProvider() }
  });
  controller.render(buildDoc((doc) => {
    doc.paragraph('heading', 'DIRECTIONS');
    doc.paragraph('intro', 'Put the cursor below and choose Insert template from the toolbar.');
  }));
}

mountOrder();
mountTemplates();
