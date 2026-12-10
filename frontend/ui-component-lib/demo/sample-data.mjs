/** Demo-only sample rows/options — not part of package defaults. */

export const DEMO_WORK_FILTER_LOCATIONS = [
  { value: '', text: 'All locations', selected: true },
  { value: 'london', text: 'London' },
  { value: 'manchester', text: 'Manchester' },
  { value: 'birmingham', text: 'Birmingham' }
];

export const DEMO_ALL_WORK_SECTIONS = [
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
