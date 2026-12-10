import { DEFAULT_THEME_CONFIGS } from './defaults.js';
import type { HeaderContext, HeaderThemeConfig } from './types.js';

export function resolveTheme(
  context: Pick<HeaderContext, 'user'>
): HeaderThemeConfig {
  const matchedTheme = DEFAULT_THEME_CONFIGS.find((themeConfig) => {
    const rolePattern = new RegExp(themeConfig.rolePattern);
    return context.user.roles.some((role) => rolePattern.test(role));
  });

  // DEFAULT_THEME_CONFIGS always ends with the `.+` fallback theme.
  return matchedTheme ?? DEFAULT_THEME_CONFIGS.at(-1)!;
}
