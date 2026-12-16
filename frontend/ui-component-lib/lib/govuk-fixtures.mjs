import { createRequire } from 'node:module';
import { readdir, readFile } from 'node:fs/promises';
import path from 'node:path';
import nunjucks from 'nunjucks';

const require = createRequire(import.meta.url);

/**
 * Resolve the installed govuk-frontend package root and component directories.
 */
export function resolveGovukPaths() {
  const packageRoot = path.dirname(require.resolve('govuk-frontend/package.json'));
  const distRoot = path.join(packageRoot, 'dist');
  const componentsRoot = path.join(distRoot, 'govuk', 'components');
  return { packageRoot, distRoot, componentsRoot };
}

/**
 * Convert a kebab-case component folder name to its official Nunjucks macro
 * name, e.g. character-count -> govukCharacterCount.
 */
export function toMacroName(component) {
  return (
    'govuk' +
    component
      .split('-')
      .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
      .join('')
  );
}

/**
 * Nunjucks environment configured the same way GOV.UK Frontend documents for
 * SSR: search path at dist/, autoescape on, block trimming enabled.
 */
export function createGovukNunjucksEnvironment(extraPaths = []) {
  const { distRoot } = resolveGovukPaths();
  return nunjucks.configure([distRoot, ...extraPaths], {
    autoescape: true,
    trimBlocks: true,
    lstripBlocks: true
  });
}

/**
 * Render one fixture through the official GOV.UK Frontend macro.
 *
 * Published fixture HTML is stored without surrounding whitespace from the
 * Nunjucks macro wrapper, so the returned string is trimmed once at the edges
 * only — the component markup itself is unchanged.
 */
export function renderGovukFixture(environment, component, options) {
  const macroName = toMacroName(component);
  const template =
    `{% from "govuk/components/${component}/macro.njk" import ${macroName} %}` +
    `{{ ${macroName}(options) }}`;
  return environment.renderString(template, { options }).trim();
}

/**
 * Stable slug for fixture namespaces, e.g. "with hint" -> "with-hint".
 */
export function slugifyFixtureName(name) {
  return name
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-|-$/g, '');
}

/**
 * Prefix ids in gallery HTML so every fixture on one page stays unique.
 * Rewrites id/for/aria-* / href="#id" / data-aria-controls references together
 * so labels and GOV.UK Frontend JS keep working.
 */
export function uniquifyFixtureHtml(html, namespace) {
  const ids = [
    ...new Set(
      [...html.matchAll(/\sid=(["'])([^"']+)\1/g)].map((match) => match[2])
    )
  ].sort((left, right) => right.length - left.length);

  if (ids.length === 0) {
    return html;
  }

  const idMap = new Map(
    ids.map((id) => [id, `${namespace}--${id}`])
  );

  let output = html.replace(/\sid=(["'])([^"']+)\1/g, (match, quote, id) => {
    const next = idMap.get(id);
    return next ? ` id=${quote}${next}${quote}` : match;
  });

  output = output.replace(/\sfor=(["'])([^"']+)\1/g, (match, quote, id) => {
    const next = idMap.get(id);
    return next ? ` for=${quote}${next}${quote}` : match;
  });

  output = output.replace(
    /\s(aria-controls|data-aria-controls)=(["'])([^"']+)\2/g,
    (match, attr, quote, id) => {
      const next = idMap.get(id);
      return next ? ` ${attr}=${quote}${next}${quote}` : match;
    }
  );

  output = output.replace(
    /\shref=(["'])#([^"']+)\1/g,
    (match, quote, id) => {
      const next = idMap.get(id);
      return next ? ` href=${quote}#${next}${quote}` : match;
    }
  );

  output = output.replace(
    /\s(aria-(?:labelledby|describedby|owns))=(["'])([^"']*)\2/g,
    (match, attr, quote, value) => {
      const next = value
        .split(/\s+/)
        .map((token) => idMap.get(token) || token)
        .join(' ');
      return ` ${attr}=${quote}${next}${quote}`;
    }
  );

  return output;
}

/**
 * Load every non-hidden fixture from govuk-frontend.
 *
 * A component folder without a fixtures.json is skipped. Any other failure,
 * such as an unreadable file or malformed JSON, throws, so the parity tests
 * fail instead of silently testing fewer components.
 */
export async function loadVisibleFixtures(
  componentsRoot = resolveGovukPaths().componentsRoot
) {
  const entries = await readdir(componentsRoot, { withFileTypes: true });
  const components = [];

  for (const entry of entries) {
    if (!entry.isDirectory()) {
      continue;
    }

    const fixturesPath = path.join(componentsRoot, entry.name, 'fixtures.json');
    let source;
    try {
      source = await readFile(fixturesPath, 'utf8');
    } catch (error) {
      if (error.code === 'ENOENT') {
        continue;
      }
      throw error;
    }

    let data;
    try {
      data = JSON.parse(source);
    } catch (error) {
      throw new Error(`Malformed GOV.UK Frontend fixtures: ${fixturesPath}`, {
        cause: error
      });
    }

    const fixtures = (data.fixtures || []).filter((fixture) => !fixture.hidden);
    if (fixtures.length === 0) {
      continue;
    }

    components.push({
      name: entry.name,
      fixtures
    });
  }

  components.sort((a, b) => a.name.localeCompare(b.name));
  return components;
}
