import {
  DEFAULT_FOOTER_META_ITEMS,
  FOOTER_OPENS_IN_NEW_TAB_SUFFIX
} from './defaults.js';
import type { FooterContext, FooterMetaItem, FooterModel } from './types.js';
import { normaliseRequiredBaseUrl, resolveUrl } from '../urls.js';

export function linkTextForNewTab(
  text: string,
  attributes?: FooterMetaItem['attributes']
): string {
  if (attributes?.target !== '_blank') {
    return text;
  }

  // GDS: include “opens in new tab” as part of the link text (not “new window”).
  // https://design-system.service.gov.uk/styles/links/#opening-links-in-a-new-tab
  return text.endsWith(FOOTER_OPENS_IN_NEW_TAB_SUFFIX)
    ? text
    : `${text}${FOOTER_OPENS_IN_NEW_TAB_SUFFIX}`;
}

export function resolveFooterMetaItems(
  items: readonly FooterMetaItem[],
  xuiBaseUrl?: string
): FooterMetaItem[] {
  return items.map((item) => {
    const resolved: FooterMetaItem = {
      text: linkTextForNewTab(item.text, item.attributes),
      href: xuiBaseUrl ? resolveUrl(xuiBaseUrl, item.href) : item.href
    };

    if (item.attributes) {
      resolved.attributes = { ...item.attributes };
    }

    return resolved;
  });
}

export function buildFooterModel(context: FooterContext = {}): FooterModel {
  const xuiBaseUrl = context.xuiBaseUrl === undefined
    ? undefined
    : normaliseRequiredBaseUrl(
        context.xuiBaseUrl,
        'FooterContext.xuiBaseUrl'
      );

  return {
    meta: { items: resolveFooterMetaItems(DEFAULT_FOOTER_META_ITEMS, xuiBaseUrl) },
    contentLicence: null
  };
}
