const ABSOLUTE_URL_PATTERN = /^[a-zA-Z][a-zA-Z\d+.-]*:\/\//;

/**
 * Normalise an app base URL for resolving relative nav hrefs.
 *
 * Accepts:
 * - absolute `http:` / `https:` URLs (trailing slash ensured)
 * - site-relative paths such as `/` or `/manage-cases/` (trailing slash ensured)
 *
 * Missing or blank values throw — hosts that want a relative root must pass
 * `baseUrl: '/'` explicitly.
 */
export function normaliseBaseUrl(
  value: string | undefined,
  fieldName: string
): string {
  if (value === undefined || value.trim().length === 0) {
    throw new Error(`${fieldName} is required.`);
  }

  const trimmed = value.trim();

  // Protocol-relative hosts (`//other.example`) look site-relative but are not.
  if (trimmed.startsWith('//')) {
    throw new Error(
      `${fieldName} must be an absolute http(s) URL or a site-relative path.`
    );
  }

  if (trimmed.startsWith('/')) {
    return trimmed.endsWith('/') ? trimmed : `${trimmed}/`;
  }

  let parsedBaseUrl: URL;
  try {
    parsedBaseUrl = new URL(trimmed);
  } catch {
    throw new Error(`${fieldName} must be an absolute http(s) URL or a site-relative path.`);
  }

  if (parsedBaseUrl.protocol !== 'http:' && parsedBaseUrl.protocol !== 'https:') {
    throw new Error(`${fieldName} must use http or https.`);
  }

  if (!parsedBaseUrl.pathname.endsWith('/')) {
    parsedBaseUrl.pathname = `${parsedBaseUrl.pathname}/`;
  }

  return parsedBaseUrl.toString();
}

/**
 * @deprecated Prefer {@link normaliseBaseUrl}. Kept for callers that still require a non-empty value;
 * blank input still throws. Absolute http(s) and site-relative paths are accepted.
 */
export function normaliseRequiredBaseUrl(value: string, fieldName: string): string {
  return normaliseBaseUrl(value, fieldName);
}

export function resolveUrl(baseUrl: string, href: string): string {
  if (ABSOLUTE_URL_PATTERN.test(href) || href.startsWith('#')) {
    return href;
  }

  const path = href.replace(/^\/+/, '');

  if (baseUrl.startsWith('/')) {
    const basePath = baseUrl.endsWith('/') ? baseUrl : `${baseUrl}/`;
    return `${basePath}${path}`;
  }

  return new URL(path, baseUrl).toString();
}

/** Resolve `baseUrl` with deprecated `xuiBaseUrl` alias. */
export function resolveContextBaseUrl(
  context: { baseUrl?: string; xuiBaseUrl?: string },
  preferredFieldName: string,
  legacyFieldName: string
): string {
  if (context.baseUrl !== undefined) {
    return normaliseBaseUrl(context.baseUrl, preferredFieldName);
  }

  if (context.xuiBaseUrl !== undefined) {
    return normaliseBaseUrl(context.xuiBaseUrl, legacyFieldName);
  }

  throw new Error(`${preferredFieldName} is required.`);
}
