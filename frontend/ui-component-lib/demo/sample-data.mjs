/** Demo-only sample rows/options — not part of package defaults. */

import { DEFAULT_MY_WORK_SECTIONS } from '../dist/my-work/defaults.js';

/*
 * As in ExUI, a task's case name opens the case. The demo cases are the Case list's
 * sample references; every one opens the demo case details page.
 */
export const DEMO_CASE_REFERENCES = [
  '1662-0175-4350-0259',
  '1662-0175-4350-0260',
  '1662-0175-4350-0261'
];

/** A table cell that links a case name to its case details page, sorted by the name. */
function caseNameCell(cell, caseReference) {
  return {
    ...cell,
    href: `/cases/case-details/${caseReference}`,
    attributes: { 'data-sort-value': cell.text, ...cell.attributes }
  };
}

function withCaseLinks(sections) {
  return sections.map((section) => ({
    ...section,
    table: {
      ...section.table,
      rows: section.table.rows.map(([first, ...rest], index) => [
        caseNameCell(first, DEMO_CASE_REFERENCES[index % DEMO_CASE_REFERENCES.length]),
        ...rest
      ])
    }
  }));
}

export const DEMO_MY_WORK_SECTIONS = withCaseLinks(DEFAULT_MY_WORK_SECTIONS);

export const DEMO_WORK_FILTER_LOCATIONS = [
  { value: '', text: 'All locations', selected: true },
  { value: 'london', text: 'London' },
  { value: 'manchester', text: 'Manchester' },
  { value: 'birmingham', text: 'Birmingham' }
];

const ALL_WORK_SECTIONS = [
  {
    id: 'all-tasks',
    label: 'Tasks',
    table: {
      caption: 'Tasks',
      attributes: {
        'data-module': 'moj-sortable-table'
      },
      head: [
        {
          text: 'Case name',
          attributes: { 'aria-sort': 'none' }
        },
        {
          text: 'Case category',
          attributes: { 'aria-sort': 'none' }
        },
        {
          text: 'Location',
          attributes: { 'aria-sort': 'none' }
        },
        {
          text: 'Task',
          attributes: { 'aria-sort': 'none' }
        },
        {
          text: 'Person',
          attributes: { 'aria-sort': 'none' }
        },
        {
          text: 'Due date',
          attributes: { 'aria-sort': 'none' }
        },
        { text: 'Priority' }
      ],
      rows: [
        [
          { text: 'Williams' },
          { text: 'Divorce' },
          { text: 'London' },
          { text: 'Review application' },
          { text: 'A. Caseworker' },
          { text: '18 Dec 2026', attributes: { 'data-sort-value': '2026-12-18' } },
          { text: 'High' }
        ]
      ]
    }
  },
  {
    id: 'all-cases',
    label: 'Cases',
    table: {
      caption: 'Cases',
      attributes: {
        'data-module': 'moj-sortable-table'
      },
      head: [
        { text: 'Case name' },
        { text: 'Service' },
        { text: 'Case category' },
        { text: 'State' },
        {
          text: 'Hearing date',
          attributes: { 'aria-sort': 'none' }
        },
        { text: 'Location' }
      ],
      rows: [],
      emptyMessage: 'There are no cases matching your filters.'
    }
  }
];

export const DEMO_ALL_WORK_SECTIONS = withCaseLinks(ALL_WORK_SECTIONS);

/*
 * Case details: a PCS possession claim as Manage Cases shows it to the claimant's
 * solicitor (captured from a PCS sandbox case in "Pending Case Issued").
 */
const text = (value) => ({ text: value });
const field = (label, value = '') => ({ label, value: text(value) });
const address = (line1, town, postcode) => [
  field('Building and Street', line1),
  field('Town or City', town),
  field('Postcode/Zipcode', postcode)
];
const PROPERTY = address('1 Second Avenue', 'London', 'W3 7RX');
const GROUNDS = {
  label: 'Grounds',
  value: {
    lines: [
      'Occupation by landlord or family (Ground 1)',
      'Suitable alternative accommodation (Ground 9)'
    ]
  }
};
const DATE_SUBMITTED = field('Date claim Submitted', '8 December 2026, 4:07:52PM');
const DEFENDANT_1 = {
  type: 'group',
  title: 'Defendant 1',
  fields: [
    field('Defendant 1’s name known?', 'Yes'),
    field('First name', 'Alex'),
    field('Last name', 'Tenant'),
    field('Defendant 1’s address for service known?', 'Yes'),
    {
      label: 'Defendant 1 address for service',
      value: { groups: [{ title: 'Defendant 1 address for service', fields: PROPERTY }] }
    }
  ]
};

export const DEMO_CASE_DETAILS = {
  titleLines: ['Property address: 1 Second Avenue, London, W3 7RX'],
  events: [{ id: 'deleteDraft', name: 'Delete this case' }],
  tabs: [
    {
      kind: 'fields',
      label: 'Case Parties',
      blocks: [
        {
          type: 'group',
          title: 'Claimant',
          fields: [
            field('Name', 'Alex Tenant'),
            {
              label: 'Service address',
              value: { groups: [{ title: 'Service address', fields: PROPERTY }] }
            },
            field('Email address', 'claimant@example.com')
          ]
        },
        {
          type: 'group',
          title: 'Defendant',
          fields: [
            field('Defendant’s first name', 'Alex'),
            field('Defendant’s last name', 'Tenant'),
            {
              label: 'Service address',
              value: { groups: [{ title: 'Service address', fields: PROPERTY }] }
            }
          ]
        }
      ]
    },
    {
      kind: 'fields',
      label: 'Case Details',
      blocks: [
        {
          type: 'group',
          title: 'Claim details',
          fields: [
            field('Claimant type', 'Private landlord'),
            field('Is your claim a trespass claim?', 'No'),
            field('Language used to complete the claim', 'English')
          ]
        },
        { type: 'group', title: 'Address of property to be repossessed', fields: PROPERTY },
        { type: 'group', title: 'Grounds for possession', fields: [GROUNDS] },
        { type: 'fields', fields: [DATE_SUBMITTED] },
        {
          type: 'group',
          title: 'Tenancy, occupation contract or licence details',
          fields: [
            field('Tenancy, occupation contract or licence agreement type', 'Assured or assured periodic tenancy'),
            field('Tenancy, occupation contract or licence start date', '1 January 2020'),
            field('Do you have a copy of the tenancy or licence agreement?', 'No'),
            field('Details of why you do not have a copy', 'Test details')
          ]
        },
        {
          type: 'group',
          title: 'Notice details',
          fields: [
            field('Has notice been served?', 'Yes'),
            field('Type of notice served'),
            field('Date and time notice served (if applicable)', '1 March 2026'),
            {
              label: 'How the notice was served',
              value: {
                groups: [
                  {
                    title: 'How the notice was served 1',
                    fields: [
                      field('Method of service', 'By first class post or other service which provides for delivery on the next business day'),
                      field('Date notice served', '1 March 2026')
                    ]
                  },
                  {
                    title: 'How the notice was served 2',
                    fields: [
                      field('Method of service', 'By personally handing it to or leaving it with someone'),
                      field('Date notice served', '2 March 2026'),
                      field('Details', 'J Smith')
                    ]
                  },
                  {
                    title: 'How the notice was served 3',
                    fields: [
                      field('Method of service', 'By email'),
                      field('Date notice served', '3 March 2026'),
                      field('Details', 'tenant@example.com')
                    ]
                  }
                ]
              }
            },
            field('Are you able to upload a copy of the notice you served?', 'No'),
            field('Details of why you cannot upload a copy', 'The tenant kept the only copy')
          ]
        },
        {
          type: 'group',
          title: 'Actions already taken',
          fields: [field('Mediation attempted?'), field('Settlement attempted?')]
        },
        {
          type: 'group',
          title: 'Reasons for possession',
          fields: [
            field('Reasons for claiming possession under ground 1', 'Test details'),
            field('Reasons for claiming possession under ground 9', 'Test details'),
            field('Do you have any additional reasons for possession?', 'No')
          ]
        },
        {
          type: 'group',
          title: 'Applications',
          fields: [field('Are you planning to make an application at the same time as your claim?', 'No')]
        },
        { type: 'heading', text: 'Claimant details' },
        { type: 'group', title: 'Claimant', fields: [field('Claimant name', 'Alex Tenant')] },
        { type: 'group', title: 'Claimant address for service', fields: PROPERTY },
        {
          type: 'group',
          title: 'Claimant contact details',
          fields: [
            field('Email address for notifications', 'claimant@example.com'),
            field('Do you want to provide a phone number for urgent updates about your case?', 'No'),
            field('Contact by email', 'Yes'),
            field('Contact by post', 'Yes'),
            field('Contact by text message', 'No')
          ]
        },
        {
          type: 'group',
          title: 'Claimant circumstances',
          fields: [
            field('Is there any information you’d like to provide about the claimant’s circumstances?', 'Yes'),
            field('Claimant circumstances', 'Test details')
          ]
        },
        { type: 'heading', text: 'Defendant details' },
        DEFENDANT_1,
        {
          type: 'group',
          title: 'Defendant circumstances',
          fields: [
            field('Is there any information you’re required to provide, or you want to provide, about the defendants’ circumstances?', 'Yes'),
            field('Details of defendants’ circumstances', 'Test details')
          ]
        },
        {
          type: 'group',
          title: 'Statement of truth',
          fields: [field('Full name', 'Explore Tester B'), field('Date signed', '8 December 2026')]
        }
      ]
    },
    {
      kind: 'caseFile',
      label: 'Case File View',
      heading: 'Case file',
      folders: [
        'Statements of case',
        'Property documents',
        'Evidence',
        'Hearing documents',
        'Orders and Notice of Hearings',
        'Applications',
        'Appeals',
        'Correspondence',
        'Enforcement',
        'Uncategorised documents'
      ].map((name) => ({ name, documents: [] }))
    },
    {
      kind: 'fields',
      label: 'Summary',
      blocks: [
        { type: 'group', title: 'Address of property to be repossessed', fields: PROPERTY },
        { type: 'group', title: 'Grounds for possession', fields: [GROUNDS] },
        {
          type: 'group',
          title: 'Reasons for possession',
          fields: [
            field('Reasons for claiming possession under ground 1', 'Test details'),
            field('Reasons for claiming possession under ground 9', 'Test details')
          ]
        },
        { type: 'fields', fields: [DATE_SUBMITTED] },
        { type: 'heading', text: 'Claimant details' },
        { type: 'group', title: 'Claimant', fields: [field('Claimant name', 'Alex Tenant')] },
        { type: 'heading', text: 'Defendant details' },
        DEFENDANT_1,
        { type: 'heading', text: 'Tenancy, occupation contract or licence' },
        {
          type: 'group',
          title: 'Tenancy, occupation contract or licence details',
          fields: [
            field('Tenancy, occupation contract or licence agreement type', 'Assured or assured periodic tenancy'),
            field('Tenancy, occupation contract or licence agreement start date', '01/01/2020')
          ]
        },
        { type: 'heading', text: 'Notice' },
        {
          type: 'group',
          title: 'Notice details',
          fields: [
            field('Date notice was served', '01/03/2026'),
            field('Method of service', 'By first class post or other service which provides for delivery on the next business day, By personally handing it to or leaving it with someone, By email')
          ]
        }
      ]
    },
    { kind: 'serviceRequest', label: 'Service Request', heading: 'Service requests' }
  ]
};
