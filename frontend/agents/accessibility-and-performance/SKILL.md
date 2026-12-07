---
name: frontend-accessibility-and-performance
description: >-
  WCAG 2.2 AA, inclusive design, and web performance guidance for HMCTS
  frontend packages. Use when changing interaction, markup semantics, media,
  focus management, live regions, fonts, or asset loading.
---

# Accessibility, inclusive design, and web performance

## Mandatory bar

- Meet [WCAG 2.2 Level AA](https://www.w3.org/TR/WCAG22/).
- Comply with [public sector accessibility requirements](https://www.gov.uk/guidance/accessibility-requirements-for-public-sector-websites-and-apps).
- Automated tools are necessary but **not sufficient** — manual keyboard and assistive technology checks remain required ([Service Manual](https://www.gov.uk/service-manual/technology/accessibility-for-developers-an-introduction)).

Using GOV.UK Frontend helps, but custom chrome (XUI header) and Docweave’s editor are **service-owned** accessibility surfaces.

## Inclusive design principles for this codebase

1. **Do not convey meaning by colour alone** — Docweave marks inserted/modified clauses with visually hidden text as well as styling (`architecture.md`).
2. **Keyboard parity** — every mouse affordance needs a keyboard path (toolbar Alt+F10, revert Mod+Alt+Z, fact navigation Alt+Shift+Arrow, help Alt+0).
3. **No keyboard traps** — Tab must leave the editor when indent is refused.
4. **Name, role, value** — ProseMirror surface is a named multiline text box; facts expose role descriptions and `aria-details`.
5. **Live regions** — polite status announcer in `src/announcer.ts` (`role="status"`, `aria-live="polite"`). Preserve debounce behaviour so held keys do not flood AT.
6. **Target size / focus** — do not shrink GOV.UK hit areas; keep visible focus inside Shadow DOM header styles.

### Docweave-specific context

`frontend/docweave/AGENTS.md` states the editor is for judicial desktop users; mobile is not required. Still:

- Meet WCAG for desktop browsers and AT combinations used by judges.
- Do not remove responsive-friendly GOV.UK patterns from demos without cause.
- Zoom and text resize still apply on desktop.

### ui-component-lib-specific risks

- Shadow DOM can break host-page CSS assumptions — test skip link and focus visibility inside the shadow root.
- Footer packaged CSS currently sets large `min-width` values — poor for smaller viewports; do not spread that constraint. Prefer GOV.UK footer layout when modernising.
- New-window footer links must keep the visually hidden open-in-new-window announcement.

## Performance as inclusion

Performance failures exclude users on constrained networks and devices ([web.dev](https://web.dev/), Service Manual performance guidance).

### Critical rendering path — practical rules here

| Do | Do not |
|----|--------|
| Self-host fonts with `font-display: fallback` (already in footer CSS) | Add webfont families without need |
| Keep ui-component-lib free of runtime JS bundles | Ship a JS SDK for static chrome |
| Tree-shake / avoid new heavy editor plugins | Add moment.js-scale libraries casually |
| Serve GOV.UK assets from the host efficiently | Duplicate full GOV.UK CSS inside the component lib when peer dependency suffices |
| Measure before “optimising” Docweave | Inline large base64 assets into templates |

Docweave’s ProseMirror stack is inherently heavier than chrome components. Contain cost by:

- not loading the editor on pages that only display `renderHtml` output
- avoiding extra client frameworks on top
- keeping demo Vite bundles split from the publishable library (`build:lib` vs `build:demo`)

## Verification (accessibility)

Automated (already in tree):

- Docweave docs/demo paths run axe-core (`test/accessibility.test.ts` and interactive docs guidance in `architecture.md`).
- Prefer extending those tests when changing editor ARIA or toolbar markup.

Manual (human required for release-quality chrome/editor changes):

- Keyboard-only pass of header, footer, and editor.
- Screen reader spot-check of facts, announcements, and dialog help.
- Forced colours / high contrast smoke check where custom CSS is added.
- Zoom to 200% on desktop for Docweave demos and consumer pages.

## Verification (performance)

- No new blocking scripts in header macros.
- Check packaged CSS size when adding rules to `ui-component-lib.css` or shadow CSS.
- For Docweave, run existing unit tests after editor changes; profile only when user-facing lag is reported.

## References

- [Making your frontend accessible](https://www.gov.uk/service-manual/technology/accessibility-for-developers-an-introduction)
- [Design System accessibility strategy](https://design-system.service.gov.uk/accessibility/accessibility-strategy/)
- [WCAG 2.2](https://www.w3.org/TR/WCAG22/)
- `frontend/docweave/architecture.md` (Accessibility section)
- `frontend/docweave/src/announcer.ts`
