import { DEFAULT_FOOTER_META_ITEMS } from './defaults.js';
import type { FooterContext, FooterMetaItem, FooterModel } from './types.js';
import { normaliseRequiredBaseUrl, resolveUrl } from '../urls.js';

export function buildFooterModel(context: FooterContext = {}): FooterModel {
  const xuiBaseUrl = context.xuiBaseUrl === undefined
    ? undefined
    : normaliseRequiredBaseUrl(
        context.xuiBaseUrl,
        'FooterContext.xuiBaseUrl'
      );

  const items: FooterMetaItem[] = DEFAULT_FOOTER_META_ITEMS.map((item) => {
    const resolved: FooterMetaItem = {
      text: item.text,
      href: xuiBaseUrl ? resolveUrl(xuiBaseUrl, item.href) : item.href
    };

    if (item.attributes) {
      resolved.attributes = { ...item.attributes };
    }

    return resolved;
  });

  return {
    meta: { items },
    contentLicence: null
  };
}
