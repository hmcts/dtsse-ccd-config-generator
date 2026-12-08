import type { FooterMetaItem } from './types.js';

/** Attributes for links that must open in a new tab (GDS: rel + target). */
export const FOOTER_NEW_TAB_ATTRIBUTES = {
  target: '_blank',
  rel: 'noreferrer noopener'
} as const;

/**
 * Accessible new-tab suffix. Rendered visually hidden in the footer template
 * when many meta links open in a new tab (GDS “lots of links” pattern).
 * @see https://design-system.service.gov.uk/styles/links/#opening-links-in-a-new-tab
 */
export const FOOTER_OPENS_IN_NEW_TAB_SUFFIX = ' (opens in new tab)';

export const DEFAULT_FOOTER_META_ITEMS: FooterMetaItem[] = [
  { text: 'Accessibility', href: '/accessibility', attributes: { ...FOOTER_NEW_TAB_ATTRIBUTES } },
  { text: 'Terms and conditions', href: '/terms-and-conditions', attributes: { ...FOOTER_NEW_TAB_ATTRIBUTES } },
  { text: 'Cookies', href: '/cookies', attributes: { ...FOOTER_NEW_TAB_ATTRIBUTES } },
  { text: 'Privacy policy', href: '/privacy-policy', attributes: { ...FOOTER_NEW_TAB_ATTRIBUTES } },
  { text: 'Get help', href: '/get-help', attributes: { ...FOOTER_NEW_TAB_ATTRIBUTES } },
  { text: 'Site map', href: '/sitemap', attributes: { ...FOOTER_NEW_TAB_ATTRIBUTES } }
];
