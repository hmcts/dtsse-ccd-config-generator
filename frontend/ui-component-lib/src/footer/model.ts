import { DEFAULT_FOOTER_META_ITEMS } from './defaults.js';
import type { FooterContext, FooterMetaItem, FooterModel } from './types.js';
import { normaliseBaseUrl, resolveUrl } from '../urls.js';

/**
 * Visible link label only. New-tab warning is added as visually hidden text in
 * the footer Nunjucks (GDS “lots of links” pattern) — do not append it here.
 */
export function linkTextForNewTab(
  text: string,
  _attributes?: FooterMetaItem['attributes']
): string {
  return text;
}

export function resolveFooterMetaItems(
  items: readonly FooterMetaItem[],
  baseUrl?: string
): FooterMetaItem[] {
  return items.map((item) => {
    const resolved: FooterMetaItem = {
      text: linkTextForNewTab(item.text, item.attributes),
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
