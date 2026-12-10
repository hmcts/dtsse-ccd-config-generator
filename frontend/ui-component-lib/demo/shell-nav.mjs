/**
 * Demo-only Manage Cases shell navigation.
 *
 * Mirrors the ExUI primary nav shape and appends Gallery as the GOV.UK Frontend
 * migration inroad. Not part of production DEFAULT_MENU_CONFIG.
 */
export const SHELL_NAV_ITEMS = [
  { text: 'My work', href: '/work/my-work/list' },
  { text: 'All work', href: '/work/all-work/tasks' },
  { text: 'Case list', href: '/cases' },
  { text: 'Create case', href: '/cases/case-filter' },
  { text: 'Find case', href: '/cases/case-search' },
  { text: 'Search', href: '/search' },
  { text: 'Notice of change', href: '/noc' },
  { text: 'Gallery', href: '/components' }
];

export const SHELL_ROUTES = [
  {
    path: '/work/my-work/list',
    pageTitle: 'My work',
    heading: 'My work',
    body: 'My work with GOV.UK tabs, MoJ sortable tables, and work filter details.'
  },
  {
    path: '/work/all-work/tasks',
    pageTitle: 'All work',
    heading: 'All work',
    body: 'All work with Tasks and Cases tabs.'
  },
  {
    path: '/cases',
    pageTitle: 'Case list',
    heading: 'Case list',
    body: 'Case list with filters, results table, and pagination in a Design System grid.'
  },
  {
    path: '/cases/case-filter',
    pageTitle: 'Create Case',
    heading: 'Create Case',
    body: 'Create Case with dependent Jurisdiction, Case type, and Event selects.'
  },
  {
    path: '/cases/case-search',
    pageTitle: 'Find case',
    heading: 'Search',
    body: 'Find case / Search with shared filters, results table, and pagination.'
  },
  {
    path: '/search',
    pageTitle: 'Search cases',
    heading: 'Search cases',
    body: 'Search cases with GOV.UK Frontend form macros.'
  },
  {
    path: '/noc',
    pageTitle: 'Notice of change',
    heading: 'Notice of change',
    body: 'Notice of change start page with case reference input.'
  }
];

export function withCurrentNav(items, currentPath) {
  return items.map((item) => ({
    ...item,
    current: item.href === currentPath
  }));
}
