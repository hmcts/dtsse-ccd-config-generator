import type { MyWorkTab } from '../my-work/types.js';

export const DEFAULT_ALL_WORK_HEADING = 'All work';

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

/** Empty ExUI-shaped All work tabs (Tasks / Cases). */
export const DEFAULT_ALL_WORK_SECTIONS: MyWorkTab[] = [
  {
    id: 'all-tasks',
    label: 'Tasks',
    table: {
      caption: 'Tasks',
      attributes: {
        'data-module': 'moj-sortable-table'
      },
      head: [
        sortableHead('Case name'),
        sortableHead('Case category'),
        sortableHead('Location'),
        sortableHead('Task'),
        sortableHead('Person'),
        sortableHead('Due date'),
        plainHead('Priority')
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
        plainHead('Case name'),
        plainHead('Service'),
        plainHead('Case category'),
        plainHead('State'),
        sortableHead('Hearing date'),
        plainHead('Location')
      ],
      rows: [],
      emptyMessage: 'There are no cases matching your filters.'
    }
  }
];
