import assert from 'node:assert/strict';
import path from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';
import nunjucks from 'nunjucks';
import { resolveGovukPaths } from '../lib/govuk-fixtures.mjs';
import { buildCaseDetailsModel } from '../dist/index.js';
import { formatCaseReference } from '../dist/case-details/model.js';

const packageRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const nunjucksEnvironment = nunjucks.configure(
  [path.join(packageRoot, 'src', 'nunjucks'), resolveGovukPaths().distRoot],
  { autoescape: true }
);

function render(model) {
  return nunjucksEnvironment.renderString(
    '{% from "case-details/macro.njk" import hmctsUiCaseDetails %}{{ hmctsUiCaseDetails(model) }}',
    { model }
  );
}

const ADDRESS = [
  { label: 'Building and Street', value: { text: '1 Second Avenue' } },
  { label: 'Postcode/Zipcode', value: { text: 'W3 7RX' } }
];

const CONTEXT = {
  caseReference: '1796 7445 9053 5240',
  titleLines: ['Property address: 1 Second Avenue, London, W3 7RX'],
  events: [
    { id: 'deleteDraft', name: 'Delete this case' },
    { id: 'addNote', name: 'Add a case note' }
  ],
  tabs: [
    {
      kind: 'fields',
      label: 'Case Details',
      blocks: [
        {
          type: 'group',
          title: 'Grounds for possession',
          fields: [{ label: 'Grounds', value: { lines: ['Ground 1', 'Ground <9>'] } }]
        },
        { type: 'fields', fields: [{ label: 'Date claim Submitted', value: { text: '8 December 2026' } }] },
        { type: 'heading', text: 'Defendant details' },
        {
          type: 'group',
          title: 'Defendant 1',
          fields: [
            {
              label: 'Address for service',
              value: { groups: [{ title: 'Defendant 1 address for service', fields: ADDRESS }] }
            }
          ]
        },
        {
          type: 'fields',
          fields: [
            {
              label: 'How the notice was served',
              value: { groups: [{ title: 'How the notice was served 1', fields: [{ label: 'Method of service', value: { text: 'By email' } }] }] }
            }
          ]
        }
      ]
    },
    {
      kind: 'caseFile',
      label: 'Case File View',
      heading: 'Case file',
      folders: [
        { name: 'Evidence', documents: [{ name: 'Photo.jpg', href: '/documents/1' }] },
        { name: 'Appeals' }
      ]
    },
    {
      kind: 'caseFile',
      id: 'documents',
      label: 'Documents',
      folders: [],
      searchAction: '/search-documents',
      searchValue: 'photo'
    },
    { kind: 'serviceRequest', label: 'Service Request' },
    {
      kind: 'serviceRequest',
      label: 'Payments',
      message: 'Custom message',
      refunds: [
        { status: 'Accepted', amount: '£355.00', date: '9 Dec 2026', reference: 'RF-1', reason: 'Overpaid' }
      ]
    }
  ]
};

test('formatCaseReference dashes 16 digits and leaves anything else trimmed', () => {
  assert.equal(formatCaseReference('1796744590535240'), '1796-7445-9053-5240');
  assert.equal(formatCaseReference('1796-7445-9053-5240'), '1796-7445-9053-5240');
  assert.equal(formatCaseReference(' 123 '), '123');
});

test('buildCaseDetailsModel defaults to a heading with no events or tabs', () => {
  const model = buildCaseDetailsModel({ caseReference: '1796744590535240' });
  assert.equal(model.title, 'Case number: 1796-7445-9053-5240');
  assert.deepEqual(model.titleLines, []);
  assert.equal(model.nextStep, undefined);
  assert.deepEqual(model.tabs, []);

  const html = render(model);
  assert.doesNotMatch(html, /govuk-tabs/);
  assert.doesNotMatch(html, /next-step/);
});

test('buildCaseDetailsModel builds Next step from events', () => {
  const model = buildCaseDetailsModel(CONTEXT);
  assert.equal(model.nextStep.form.action, '/cases/case-details/1796744590535240/trigger');
  assert.deepEqual(model.nextStep.select.items, [
    { value: 'deleteDraft', text: 'Delete this case' },
    { value: 'addNote', text: 'Add a case note' }
  ]);

  const custom = buildCaseDetailsModel({ ...CONTEXT, eventFormAction: '/events' });
  assert.equal(custom.nextStep.form.action, '/events');
});

test('buildCaseDetailsModel sets heading levels from the page outline', () => {
  const [fieldsTab] = buildCaseDetailsModel(CONTEXT).tabs;
  assert.equal(fieldsTab.id, 'case-details');
  assert.equal(fieldsTab.heading, 'Case Details');
  const [beforeHeading, plain, heading, afterHeading, plainAfterHeading] = fieldsTab.blocks;
  assert.equal(beforeHeading.headingLevel, 3);
  assert.equal(plain.type, 'fields');
  assert.equal(heading.headingLevel, 3);
  assert.equal(afterHeading.headingLevel, 4);
  assert.equal(afterHeading.fields[0].value.groups[0].headingLevel, 5);
  assert.equal(plainAfterHeading.fields[0].value.groups[0].headingLevel, 4);
});

test('buildCaseDetailsModel counts case file documents and applies search options', () => {
  const [, caseFile, documents] = buildCaseDetailsModel(CONTEXT).tabs;
  assert.equal(caseFile.heading, 'Case file');
  assert.equal(caseFile.documentCount, 1);
  assert.equal(caseFile.search.action, '/cases/case-details/1796744590535240#case-file-view');
  assert.equal(caseFile.search.input.value, undefined);
  assert.deepEqual(caseFile.folders.map((folder) => folder.summaryText), ['Evidence (1)', 'Appeals (0)']);

  assert.equal(documents.id, 'documents');
  assert.equal(documents.documentCount, 0);
  assert.equal(documents.search.action, '/search-documents');
  assert.equal(documents.search.input.value, 'photo');
});

test('buildCaseDetailsModel fills the refunds table or says there are none', () => {
  const [, , , empty, payments] = buildCaseDetailsModel(CONTEXT).tabs;
  assert.match(empty.message, /expecting to pay/);
  assert.deepEqual(empty.refunds.rows, [[{ text: 'No refunds recorded', colspan: 5 }]]);
  assert.equal(payments.message, 'Custom message');
  assert.equal(payments.refunds.rows[0][1].text, '£355.00');
});

test('renders case details from official GOV.UK macros', () => {
  const html = render(buildCaseDetailsModel(CONTEXT));

  assert.match(html, /class="hmcts-ui-case-details"/);
  assert.match(html, /<h1 class="govuk-heading-l[^"]*">Case number: 1796-7445-9053-5240<\/h1>/);
  assert.match(html, /Property address: 1 Second Avenue, London, W3 7RX/);
  // Next step: govukSelect and govukButton
  assert.match(html, /<select class="govuk-select" id="next-step" name="event">/);
  assert.match(html, /<button type="submit" class="govuk-button" data-module="govuk-button">\s*Go\s*<\/button>/);
  // govukTabs with one panel per tab
  assert.match(html, /class="govuk-tabs" data-module="govuk-tabs"/);
  for (const id of ['case-details', 'case-file-view', 'documents', 'service-request', 'payments']) {
    assert.match(html, new RegExp(`class="govuk-tabs__panel[^"]*" id="${id}"`));
  }
  // Groups are summary cards; nested groups are cards inside a row's value
  assert.match(html, /<h3 class="govuk-summary-card__title">\s*Grounds for possession/);
  assert.match(html, /<h4 class="govuk-summary-card__title">\s*Defendant 1\s*</);
  assert.match(html, /<h5 class="govuk-summary-card__title">\s*Defendant 1 address for service/);
  assert.match(html, /<h3 class="govuk-heading-m">Defendant details<\/h3>/);
  // Lines are escaped and joined with line breaks
  assert.match(html, /Ground 1<br>Ground &lt;9&gt;/);
  // Case file: govukInput search, govukDetails folders, govukInsetText viewer
  assert.match(html, /<input[^>]*id="case-file-view-search"[^>]*type="search"/);
  assert.match(html, /<details class="govuk-details">/);
  assert.match(html, /Evidence \(1\)/);
  assert.match(html, /<a class="govuk-link" href="\/documents\/1">Photo.jpg<\/a>/);
  assert.match(html, /No documents in this folder\./);
  assert.match(html, /class="govuk-inset-text"/);
  // Service request: govukTable
  assert.match(html, /<caption class="govuk-table__caption govuk-table__caption--m">Refunds<\/caption>/);
  assert.match(html, /<td class="govuk-table__cell" colspan="5">No refunds recorded<\/td>/);
  // No inline styles
  assert.doesNotMatch(html, /style=/);
});
