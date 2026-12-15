import { DEFAULT_FOOTER_META_ITEMS } from './defaults.js';
import type { FooterContext, FooterMetaItem, FooterModel } from './types.js';
import { normaliseBaseUrl, resolveUrl } from '../urls.js';

export function resolveFooterMetaItems(
  items: readonly FooterMetaItem[],
  baseUrl?: string
): FooterMetaItem[] {
  return items.map((item) => {
    const resolved: FooterMetaItem = {
      text: item.text,
      href: baseUrl ? resolveUrl(baseUrl, item.href) : item.href
    };

    if (item.attributes) {
      resolved.attributes = { ...item.attributes };
    }

    return resolved;
  });
}

export function buildFooterModel(context: FooterContext = {}): FooterModel {
  const rawBaseUrl = context.baseUrl !== undefined
    ? context.baseUrl
    : context.xuiBaseUrl;

  const baseUrl = rawBaseUrl === undefined
    ? undefined
    : normaliseBaseUrl(
      rawBaseUrl,
      context.baseUrl !== undefined ? 'FooterContext.baseUrl' : 'FooterContext.xuiBaseUrl'
    );

  return {
    meta: { items: resolveFooterMetaItems(DEFAULT_FOOTER_META_ITEMS, baseUrl) },
    contentLicence: null
  };
}
