/**
 * Demo-only Manage Cases shell navigation.
 *
 * Mirrors the ExUI primary nav shape (My work → Search) and appends Gallery as
 * the GOV.UK Frontend migration inroad. Not part of production DEFAULT_MENU_CONFIG.
 */
export const SHELL_NAV_ITEMS = [
  { text: 'My work', href: '/work/my-work/list' },
  { text: 'Case list', href: '/cases' },
  { text: 'Create case', href: '/cases/case-filter' },
  { text: 'Find case', href: '/cases/case-search' },
  { text: 'Search', href: '/search' },
  { text: 'Gallery', href: '/components' }
];

export const SHELL_ROUTES = [
  {
    path: '/work/my-work/list',
    pageTitle: 'My work',
    heading: 'My work',
    body: 'Placeholder for the ExUI My work screen, rendered in the GOV.UK Frontend shell.'
  },
  {
    path: '/cases',
    pageTitle: 'Case list',
    heading: 'Case list',
    body: 'Placeholder for the ExUI Case list screen. Use Gallery to browse GOV.UK Frontend components.'
  },
  {
    path: '/cases/case-filter',
    pageTitle: 'Create case',
    heading: 'Create case',
    body: 'Placeholder for the ExUI Create case screen.'
  },
  {
    path: '/cases/case-search',
    pageTitle: 'Find case',
    heading: 'Find case',
    body: 'Placeholder for the ExUI Find case screen.'
  },
  {
    path: '/search',
    pageTitle: 'Search',
    heading: 'Search',
    body: 'Placeholder for the ExUI Search screen.'
  }
];

export function withCurrentNav(items, currentPath) {
  return items.map((item) => ({
    ...item,
    current: item.href === currentPath
  }));
}
