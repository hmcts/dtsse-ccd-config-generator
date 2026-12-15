import type { FooterMetaItem } from './types.js';

/**
 * Support links, as in the Design System "Footer with links" example: plain
 * `meta.items` that open in the same tab. Link text follows the footer
 * guidance ("Privacy", "Accessibility", "Cookies", "Terms and conditions").
 * @see https://design-system.service.gov.uk/components/footer/
 */
export const DEFAULT_FOOTER_META_ITEMS: FooterMetaItem[] = [
  { text: 'Accessibility', href: '/accessibility' },
  { text: 'Terms and conditions', href: '/terms-and-conditions' },
  { text: 'Cookies', href: '/cookies' },
  { text: 'Privacy', href: '/privacy-policy' },
  { text: 'Get help', href: '/get-help' },
  { text: 'Site map', href: '/sitemap' }
];
