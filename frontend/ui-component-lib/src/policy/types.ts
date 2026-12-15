export type HeaderThemeKey = 'judicial' | 'solicitor' | 'legalops';
/** Brand mark shown before the service name; `none` renders no logo. */
export type HeaderLogo = 'judicial' | 'myhmcts' | 'none';
/** Class the host adds to `<body>`; `govuk-overrides.css` colours the header from it. */
export type HeaderThemeBodyClass = `theme-${HeaderThemeKey}`;
export type HeaderNavAlign = 'left' | 'right';
export type HeaderEnvironment = 'prod' | 'aat';

export type HeaderThemeConfig = {
  rolePattern: string;
  key: HeaderThemeKey;
  logo: HeaderLogo;
  title: {
    text: string;
    href: string;
  };
};

export type HeaderAccountItem = {
  text: string;
  href: string;
};

export type HeaderNavItem = {
  text: string;
  href: string;
  /** When true, the host marks this item as the current page. */
  current?: boolean;
};

export type HeaderMenuItem = {
  text: string;
  href?: string;
  align?: HeaderNavAlign;
  roles?: string[];
  notRoles?: string[];
};

export type HeaderMenuConfig = Record<string, HeaderMenuItem[]>;

export type HeaderPhaseBanner = {
  tag: {
    text: string;
  };
  html: string;
};

export type HeaderCaseReferenceSearch = {
  action: string;
  method: 'get';
  input: {
    id: string;
    name: string;
    label: {
      text: string;
    };
  };
  button: {
    text: string;
    classes: string;
  };
};

/** Params passed through to official `govukServiceNavigation`. */
export type HeaderServiceNavigation = {
  serviceName: string;
  serviceUrl: string;
  navigation: HeaderNavItem[];
};

export type HeaderModel = {
  /** @deprecated The package always serves assets from /assets/ui-component-lib. */
  assetsPath: string;
  theme: {
    key: HeaderThemeKey;
    /** Add to the host page's `<body>` class list; the header is coloured from it. */
    bodyClass: HeaderThemeBodyClass;
    logo: HeaderLogo;
  };
  title: {
    text: string;
    href: string;
  };
  skipLink: {
    text: string;
    href: string;
  };
  accountNav: {
    label: string;
    items: HeaderAccountItem[];
  };
  primaryNav: {
    leftItems: HeaderNavItem[];
    rightItems: HeaderNavItem[];
  };
  /** Official `govukServiceNavigation` params (nav items flattened). */
  serviceNavigation: HeaderServiceNavigation;
  phaseBanner: HeaderPhaseBanner;
  caseReferenceSearch: HeaderCaseReferenceSearch;
};

export type HeaderContext = {
  /**
   * Preferred app base URL: absolute `http(s)` or a site-relative path (`/`, `/manage-cases/`).
   * Omit (or leave blank) for relative `/` — suitable for non-ExUI Nunjucks hosts.
   */
  baseUrl?: string;
  /**
   * @deprecated Use {@link HeaderContext.baseUrl}. Still accepted as an alias.
   */
  xuiBaseUrl?: string;
  environment?: HeaderEnvironment;
  /** Host feedback URL used in the phase banner; defaults to `/feedback`. */
  feedbackUrl?: string;
  user: {
    roles: string[];
  };
};
