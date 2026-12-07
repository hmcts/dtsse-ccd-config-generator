import {
  DEFAULT_ACCOUNT_ITEMS,
  DEFAULT_ACCOUNT_NAV_LABEL,
  DEFAULT_ASSETS_PATH,
  DEFAULT_CASE_REFERENCE_SEARCH,
  DEFAULT_CASE_REFERENCE_SEARCH_PATH,
  DEFAULT_FEEDBACK_URL,
  DEFAULT_PHASE_BANNER_TAG,
  DEFAULT_SKIP_LINK
} from './defaults.js';
import {
  filterNavItems,
  splitNavItems
} from './navigation.js';
import { resolveMenuConfig, selectMenuItems } from './menu-config.js';
import { resolveTheme } from './theme.js';
import {
  normaliseRequiredBaseUrl,
  resolveUrl
} from '../urls.js';
import type {
  HeaderCaseReferenceSearch,
  HeaderContext,
  HeaderMenuItem,
  HeaderModel,
  HeaderNavItem,
  HeaderPhaseBanner
} from './types.js';

export function buildHeaderModel(context: HeaderContext): HeaderModel {
  const xuiBaseUrl = normaliseRequiredBaseUrl(
    context.xuiBaseUrl,
    'HeaderContext.xuiBaseUrl'
  );
  const theme = resolveTheme(context);
  const menuConfig = resolveMenuConfig(context.environment ?? 'aat');

  let navItems = context.user.roles.length > 0
    ? selectMenuItems(context.user.roles, menuConfig)
    : [];
  navItems = filterNavItems(navItems, context.user.roles);
  const { leftItems, rightItems } = splitNavItems(navItems);
  const resolvedLeft = resolveNavItems(leftItems, xuiBaseUrl);
  const resolvedRight = resolveNavItems(rightItems, xuiBaseUrl);
  const title = resolveTitle(theme.title, xuiBaseUrl);
  const navigation = [...resolvedLeft, ...resolvedRight];

  return {
    assetsPath: DEFAULT_ASSETS_PATH,
    theme: {
      key: theme.key,
      logo: theme.logo
    },
    title,
    skipLink: {
      ...DEFAULT_SKIP_LINK
    },
    accountNav: {
      label: DEFAULT_ACCOUNT_NAV_LABEL,
      items: buildAccountItems(context.user.roles)
    },
    primaryNav: {
      leftItems: resolvedLeft,
      rightItems: resolvedRight
    },
    header: {
      homepageUrl: title.href
    },
    serviceNavigation: {
      serviceName: title.text,
      serviceUrl: title.href,
      navigation
    },
    phaseBanner: buildPhaseBanner(context.feedbackUrl),
    caseReferenceSearch: buildCaseReferenceSearch(xuiBaseUrl)
  };
}

function buildAccountItems(roles: string[]): HeaderModel['accountNav']['items'] {
  if (roles.length === 0) {
    return [];
  }

  return DEFAULT_ACCOUNT_ITEMS.map((item) => ({ ...item }));
}

function buildPhaseBanner(feedbackUrl = DEFAULT_FEEDBACK_URL): HeaderPhaseBanner {
  const href = escapeHtmlAttribute(feedbackUrl.trim() || DEFAULT_FEEDBACK_URL);

  return {
    tag: {
      text: DEFAULT_PHASE_BANNER_TAG
    },
    // govukPhaseBanner renders `html` with `| safe`, so escape before interpolation.
    html: `This is a new service – your <a class="govuk-link" href="${href}">feedback</a> will help us to improve it.`
  };
}

function escapeHtmlAttribute(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;');
}

function buildCaseReferenceSearch(xuiBaseUrl: string): HeaderCaseReferenceSearch {
  return {
    action: resolveXuiUrl(xuiBaseUrl, DEFAULT_CASE_REFERENCE_SEARCH_PATH),
    method: DEFAULT_CASE_REFERENCE_SEARCH.method,
    input: {
      id: DEFAULT_CASE_REFERENCE_SEARCH.input.id,
      name: DEFAULT_CASE_REFERENCE_SEARCH.input.name,
      label: {
        text: DEFAULT_CASE_REFERENCE_SEARCH.input.label.text
      }
    },
    button: {
      text: DEFAULT_CASE_REFERENCE_SEARCH.button.text,
      classes: DEFAULT_CASE_REFERENCE_SEARCH.button.classes
    }
  };
}

function resolveTitle(title: HeaderModel['title'], xuiBaseUrl: string): HeaderModel['title'] {
  return {
    ...title,
    href: resolveXuiUrl(xuiBaseUrl, title.href)
  };
}

function resolveNavItems(items: HeaderMenuItem[], xuiBaseUrl: string): HeaderNavItem[] {
  return items.map((item) => {
    if (!item.href) {
      throw new Error(`Header menu item "${item.text}" must have an href.`);
    }

    return {
      text: item.text,
      href: resolveXuiUrl(xuiBaseUrl, item.href)
    };
  });
}

function resolveXuiUrl(xuiBaseUrl: string, href: string): string {
  return resolveUrl(xuiBaseUrl, href);
}
