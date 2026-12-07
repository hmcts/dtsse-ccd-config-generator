import type { FooterMetaItem } from './types.js';

export const FOOTER_NEW_WINDOW_ATTRIBUTES = {
  target: '_blank',
  rel: 'noopener noreferrer'
} as const;

export const DEFAULT_FOOTER_META_ITEMS: FooterMetaItem[] = [
  { text: 'Accessibility', href: '/accessibility', attributes: { ...FOOTER_NEW_WINDOW_ATTRIBUTES } },
  { text: 'Terms and conditions', href: '/terms-and-conditions', attributes: { ...FOOTER_NEW_WINDOW_ATTRIBUTES } },
  { text: 'Cookies', href: '/cookies', attributes: { ...FOOTER_NEW_WINDOW_ATTRIBUTES } },
  { text: 'Privacy policy', href: '/privacy-policy', attributes: { ...FOOTER_NEW_WINDOW_ATTRIBUTES } },
  { text: 'Get help', href: '/get-help', attributes: { ...FOOTER_NEW_WINDOW_ATTRIBUTES } },
  { text: 'Site map', href: '/sitemap', attributes: { ...FOOTER_NEW_WINDOW_ATTRIBUTES } }
];
