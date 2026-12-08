export type FooterMetaItemAttributes = {
  target?: string;
  rel?: string;
  [attribute: string]: string | undefined;
};

export type FooterMetaItem = {
  text: string;
  href: string;
  attributes?: FooterMetaItemAttributes;
};

export type FooterMeta = {
  items: FooterMetaItem[];
  visuallyHiddenTitle?: string;
  text?: string;
  html?: string;
};

/**
 * Options passed straight through to GOV.UK Frontend's `govukFooter` macro.
 * Shape matches the "with only meta links" fixture (`meta.items` + no OGL).
 */
export type FooterModel = {
  meta: FooterMeta;
  contentLicence: null;
};

export type FooterContext = {
  /** Preferred app base URL (absolute http(s) or site-relative). */
  baseUrl?: string;
  /** @deprecated Use {@link FooterContext.baseUrl}. */
  xuiBaseUrl?: string;
};
