---
name: frontend-govuk-and-markup
description: >-
  GOV.UK Frontend and Design System usage, semantic HTML, and CSS conventions
  for ui-component-lib and Docweave. Use when adding or changing components,
  Nunjucks macros, class names, or stylesheets.
---

# GOV.UK Frontend, semantic HTML, and CSS

## Requirements

- **Mandatory, above all else:** the HTML and Nunjucks macros in `govuk-frontend` are the contract and the source of truth for any UI created from this repository. See [the contract](../../AGENTS.md#the-contract-govuk-frontend-comes-first). Nothing in this skill overrides it.
- **Mandatory:** meet public sector accessibility duties; prefer Design System components that already target WCAG 2.2 AA.
- **Mandatory:** render Design System components with official Nunjucks macros from `govuk-frontend`. Do **not** hand-write or AI-author lookalike HTML/CSS for buttons, inputs, error summaries, footers, headers, service navigation, phase banners, and other Design System components. Thin wrappers / composers that call those macros are allowed (for example `hmctsUiFooter` → `govukFooter`, or `hmctsXuiHeader` composing official macros); reinvented component markup is not.
- **Recommended:** keep host Sass/`govuk-frontend` peer wiring current so macro output stays styled by the package version you depend on.
- **Experimental:** Design System discussions and roadmap items — do not ship speculative markup without human approval.

### Why macros, not custom HTML

Custom or AI-generated “GOV.UK-looking” HTML:

- drifts from upstream and makes future `govuk-frontend` upgrades harder and riskier
- can miss accessibility behaviours the macros already encode (labels, error linking, ARIA, focus order)
- encourages duplicate CSS and inconsistent class names across packages
- breaks or weakens fixture parity checks against official component HTML
- increases review burden: every invented fragment must be re-validated instead of trusting maintained macros

## Approved patterns in this repository

### Prefer official macros (Docweave demo)

`frontend/docweave/examples/court-order/views/index.njk` extends `govuk/template.njk` and imports macros:

```njk
{% from "govuk/components/button/macro.njk" import govukButton %}
{% from "govuk/components/checkboxes/macro.njk" import govukCheckboxes %}
{% from "govuk/components/date-input/macro.njk" import govukDateInput %}
{% from "govuk/components/input/macro.njk" import govukInput %}
```

Nunjucks path setup: `examples/court-order/server/app.ts` adds `govuk-frontend/dist` to the search path — follow [Use Nunjucks](https://frontend.design-system.service.gov.uk/use-nunjucks/).

SCSS: `examples/court-order/application.scss` uses `@use "govuk-frontend/dist/govuk/index"` and Design System spacing/colour helpers.

### ui-component-lib chrome

| Piece | Implementation today | Preferred practice |
|-------|----------------------|--------------------|
| Footer | Thin `hmctsUiFooter` wrapper around official `govukFooter`; hosts supply peer `govuk-frontend` CSS | Keep peer macro + host-owned GOV.UK CSS; do not reintroduce forked footer styles |
| Header | Composes `govukSkipLink`, inverse `govukServiceNavigation`, `govukPhaseBanner`, `govukInput`, `govukButton` in light DOM (`xui-header/template.njk`) — **no** `govukHeader` crown | Keep official macros; put ExUI two-row layout tweaks in `govuk-overrides.css` loaded last |
| Filters / results | `hmctsUiWorkbasketFilters` + `hmctsUiFiltersResultsPage` (Design System one-third / two-thirds; optional `govukTable` + `govukPagination` or empty banner) | Compose official macros only; no custom column-width CSS |
| My work / Search / Create case | `hmctsUiMyWork` (tabs + MoJ sortable table), `hmctsUiSearchCases`, `hmctsUiCreateCase` | Keep ExUI-shaped SSR stubs on official macros |
| Host CSS order | `govuk-frontend` → package `ui-component-lib.css` → `govuk-overrides.css` last | Enforce in every host; PCS consumer fixture asserts the cascade order |
| Fonts | Self-hosted GDS Transport in `ui-component-lib.css` with `font-display: fallback` | Keep self-hosting; do not hotlink fonts |
| Demo CSS | `demo/application.scss` compiles `@use "govuk-frontend/dist/govuk/index"` via `sass-embedded` (`npm run build:demo-styles`) | Prefer Sass over linking release `govuk-frontend.min.css`; hosts may later import only the components they use |

Footer support links open in the **same tab**, as in the Design System footer (`footer/defaults.ts`). If a link ever has to open a new tab, follow the [links guidance](https://design-system.service.gov.uk/styles/links/#opening-links-in-a-new-tab): "(opens in new tab)" in the link text and `rel="noreferrer noopener"`.

**Header and footer scope.** The Design System says the GOV.UK header (crown) must only be used on gov.uk, service.gov.uk and blog.gov.uk domains, and scopes the GOV.UK footer to services on the GOV.UK website. Manage Cases is not on GOV.UK, which is why the header has no crown. The [Generic header](https://design-system.service.gov.uk/components/generic-header/) (6.3.0) is the GDS route for services that are not on GOV.UK. Changing to it, or changing the footer, is a design decision: see Known gaps in `frontend/AGENTS.md`.

## Semantic HTML rules

- Use the correct element for the job (`button`, `a`, `nav`, `header`, `footer`, `main`, form controls) — never clickable `div`s.
- Preserve landmark roles already present (`role="contentinfo"` on footer; service navigation / account nav in the header composer).
- Keep skip link as the first focusable control in the header surface (`govukSkipLink` / `govuk-skip-link`).
- Do not rely on CSS order to invent a reading order different from the DOM.

## CSS architecture

### How GDS says to extend GOV.UK Frontend

[Extending and modifying components](https://design-system.service.gov.uk/get-started/extending-and-modifying-components/) gives an order of preference. This repo follows it, minus the last step:

1. **Override classes first:** spacing, width, typography, display (`govuk-!-margin-bottom-4`, `govuk-!-width-two-thirds`). They are the Design System's own API and carry `!important` *inside GOV.UK Frontend*. Using the classes is fine. Writing `!important` yourself is never allowed.
2. **Your own prefix** for every new class, macro and Sass variable: `hmcts-` or a package prefix (`hmcts-xui-header`, `hmcts-ui-*`, `docweave-*`).
3. **BEM modifiers with your prefix** for small variations (`hmcts-xui-header__logo--judicial`).
4. **Do not overwrite GOV.UK selectors.** GDS warns this can break when you update. Where an override is unavoidable, it goes in `govuk-overrides`, scoped under an `hmcts-` or theme parent (`.hmcts-xui-header .govuk-service-navigation__container`), and is rechecked on every upgrade.
5. **Forking** (copying a component and renaming its prefix) is the GDS last resort. It is **not allowed here**, because it breaks the contract. A need that only a fork can meet goes back to design as a requirement change.

Recheck any modified component against WCAG 2.2 AA. Its accessibility is now ours.

**Do**

- Prefer GOV.UK Frontend classes and Sass APIs over new custom design tokens.
- Scope package-specific rules under clear prefixes (`.ui-component-lib-footer`, `.xui-header`, `.docweave-*`).
- Ship plain CSS/SCSS that works if JavaScript fails (no CSS-in-JS).
- Resolve style clashes with **standard CSS specificity** (more specific selectors, correct cascade order). That is the only way to win a clash.
- Put intentional GOV.UK / host overrides in a dedicated **`govuk-overrides`** CSS or SCSS file (`govuk-overrides.css` / `govuk-overrides.scss`), and load that file **last** so it overrides other stylesheets.

**Do not**

- Use `!important`, under any circumstances. No exceptions, approvals or temporary uses.
- Add inline styles to HTML elements, under any circumstances. That covers a `style` attribute in templates or HTML strings, `style` passed through a macro's `attributes`, and styles set from JavaScript (`element.style`, `style.cssText`, `setAttribute('style', …)`). Use a class in a stylesheet, or the `hidden` attribute.
- Scatter GOV.UK override rules across component stylesheets; keep them in `govuk-overrides`.
- Re-implement a Design System component’s entire stylesheet when the npm package can supply it.
- Introduce utility-framework-only styling (Tailwind-as-architecture, etc.) without approval.
- Widen the footer’s fixed `min-width: 1020px` pattern into new components — it is legacy desktop chrome, not a model for public transactional pages.

## Parity testing

When wrapping or replacing GOV.UK components, use official fixtures:

[Test if your HTML matches GOV.UK Frontend](https://frontend.design-system.service.gov.uk/testing-your-html/)

Fixtures live under `node_modules/govuk-frontend/dist/govuk/components/<name>/fixtures.json`.

For a full upgrade checklist (bump both packages, keep peer/dev pins aligned, and require **100% byte-for-byte** fixture parity via `test/govuk-parity.test.mjs`), follow [govuk-frontend-upgrade/SKILL.md](../govuk-frontend-upgrade/SKILL.md).

## Content design

Full pattern and content rules: [patterns-and-content/SKILL.md](../patterns-and-content/SKILL.md).

- User-facing strings in shared packages (footer links, skip link, open-in-new-window text) are product content — change only with content design review.
- Follow [Writing for GOV.UK](https://www.gov.uk/guidance/content-design/writing-for-gov-uk) and Design System content guidance on component pages.
- Prefer sentence case and clear link text; avoid “click here”.

## Common pitfalls

- Asking an AI (or a human) to invent GOV.UK-looking HTML instead of importing the current macro.
- Copy-pasting outdated GOV.UK HTML from blogs, ChatGPT snippets, or old PRs instead of current macros.
- Shipping a partial recreation of a component (missing hint/error markup, wrong `id`/`for` wiring, or incomplete ARIA).
- Styling focus outlines away on interactive chrome.
- Adding `target="_blank"` without warning text and `rel="noopener noreferrer"`.
- Reintroducing bespoke header markup instead of the official GOV.UK macros.

## References

- [GOV.UK Design System](https://design-system.service.gov.uk/)
- [GOV.UK Frontend](https://frontend.design-system.service.gov.uk/)
- [GOV.UK Frontend releases](https://github.com/alphagov/govuk-frontend/releases)
- [Footer component](https://design-system.service.gov.uk/components/footer/)
- [Skip link](https://design-system.service.gov.uk/components/skip-link/)
