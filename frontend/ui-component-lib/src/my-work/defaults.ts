import type { MyWorkFilter, MyWorkTab } from './types.js';

export const DEFAULT_MY_WORK_HEADING = 'My work';

export const DEFAULT_SHOW_WORK_FILTER_TEXT = 'Show work filter';

export const DEFAULT_WORK_FILTER: MyWorkFilter = {
  detailsSummaryText: 'Work filter',
  form: {
    action: '/work/my-work/list',
    method: 'get'
  },
  locationSelect: {
    id: 'work-filter-location',
    name: 'location',
    label: {
      text: 'Location',
      classes: 'govuk-label--s'
    },
    // Hosts/demo supply real location options; keep only the empty “all” choice here.
    items: [
      { value: '', text: 'All locations', selected: true }
    ]
  },
  applyButton: {
    text: 'Apply',
    type: 'submit'
  },
  resetButton: {
    text: 'Reset',
    classes: 'govuk-button--secondary',
    // Link clears query filters by navigating to the unfiltered form action.
    href: '/work/my-work/list'
  }
};

function sortableHead(text: string, sort: 'none' | 'ascending' | 'descending' = 'none') {
  return {
    text,
    attributes: {
      'aria-sort': sort
    }
  };
}

function plainHead(text: string) {
  return { text };
}

/** Empty ExUI-shaped My work tabs (My tasks includes sample rows for sorting demos). */
export const DEFAULT_MY_WORK_SECTIONS: MyWorkTab[] = [
  {
    id: 'my-tasks',
    label: 'My tasks',
    table: {
      caption: 'My tasks',
      attributes: {
        'data-module': 'moj-sortable-table'
      },
      head: [
        sortableHead('Case name'),
        sortableHead('Case category'),
        sortableHead('Location'),
        sortableHead('Task'),
        sortableHead('Due date'),
        sortableHead('Hearing date'),
        plainHead('Priority')
      ],
      rows: [
        [
          { text: 'Smith & Jones' },
          { text: 'Divorce' },
          { text: 'London' },
          { text: 'Review application' },
          { text: '12 Dec 2026', attributes: { 'data-sort-value': '2026-12-12' } },
          { text: '20 Jan 2027', attributes: { 'data-sort-value': '2027-01-20' } },
          { text: 'High' }
        ],
        [
          { text: 'Patel' },
          { text: 'Private Law' },
          { text: 'Manchester' },
          { text: 'Issue directions' },
          { text: '5 Nov 2026', attributes: { 'data-sort-value': '2026-11-05' } },
          { text: '2 Feb 2027', attributes: { 'data-sort-value': '2027-02-02' } },
          { text: 'Medium' }
        ],
        [
          { text: 'Nguyen' },
          { text: 'Public Law' },
          { text: 'Birmingham' },
          { text: 'Allocate judge' },
          { text: '1 Jan 2027', attributes: { 'data-sort-value': '2027-01-01' } },
          { text: '15 Mar 2027', attributes: { 'data-sort-value': '2027-03-15' } },
          { text: 'Low' }
        ]
      ]
    }
  },
  {
    id: 'available-tasks',
    label: 'Available tasks',
    table: {
      caption: 'Available tasks',
      attributes: {
        'data-module': 'moj-sortable-table'
      },
      head: [
        sortableHead('Case name'),
        sortableHead('Case category'),
        sortableHead('Location'),
        sortableHead('Task'),
        sortableHead('Due date'),
        sortableHead('Hearing date'),
        plainHead('Priority')
      ],
      rows: [],
      emptyMessage:
        'There are no available tasks. Use the location filter to view available tasks at other locations.'
    }
  },
  {
    id: 'my-cases',
    label: 'My cases',
    table: {
      caption: 'My cases',
      attributes: {
        'data-module': 'moj-sortable-table'
      },
      head: [
        plainHead('Case name'),
        plainHead('Service'),
        plainHead('Case category'),
        plainHead('Case role'),
        sortableHead('Hearing date'),
        plainHead('Start'),
        plainHead('End')
      ],
      rows: [],
      emptyMessage: 'You have no assigned cases.',
      summaryHtml: 'Showing <strong>0</strong> results<br><strong>0</strong> cases'
    }
  },
  {
    id: 'my-access',
    label: 'My access',
    table: {
      caption: 'My access',
      attributes: {
        'data-module': 'moj-sortable-table'
      },
      head: [
        plainHead('Case name'),
        plainHead('Service'),
        plainHead('Case category'),
        plainHead('Date submitted'),
        plainHead('Access'),
        plainHead('Start'),
        plainHead('End')
      ],
      rows: [],
      emptyMessage: 'Cases you have been granted access to are displayed here.'
    }
  }
];
