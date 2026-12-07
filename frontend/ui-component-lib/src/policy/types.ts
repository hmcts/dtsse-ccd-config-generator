export type HeaderThemeKey = 'judicial' | 'myhmcts' | 'default';
export type HeaderLogo = 'judicial' | 'myhmcts' | 'none';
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

/** Params passed through to official `govukHeader`. */
export type HeaderGovukHeader = {
  homepageUrl: string;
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
  /** Official `govukHeader` params. */
  header: HeaderGovukHeader;
  /** Official `govukServiceNavigation` params (nav items flattened). */
  serviceNavigation: HeaderServiceNavigation;
  phaseBanner: HeaderPhaseBanner;
  caseReferenceSearch: HeaderCaseReferenceSearch;
};

export type HeaderContext = {
  xuiBaseUrl: string;
  environment?: HeaderEnvironment;
  /** Host feedback URL used in the phase banner; defaults to `/feedback`. */
  feedbackUrl?: string;
  user: {
    roles: string[];
  };
};
