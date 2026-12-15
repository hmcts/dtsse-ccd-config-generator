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

## Audience changes the performance bar (not the WCAG bar)

WCAG 2.2 AA applies to everyone. Device assumptions follow **internal vs external** (hardware HMCTS can control), not whether someone is an “expert”:

| Audience | Accessibility | Performance / device |
|----------|---------------|----------------------|
| Court staff (internal) | Full AT/keyboard support on managed desktops | Desktop-first products may be approved (Docweave) |
| Solicitors / legal professionals (external) | Same WCAG bar; corporate AT still occurs | Own / firm devices; professional UI (ExUI) may require JS; public-facing journeys use the citizen PE bar |
| Citizens (external) | Same WCAG bar; widest AT diversity | Strictest performance and responsive expectations |

See [users/SKILL.md](../users/SKILL.md). Never weaken **external** resilience because an **internal** tool is desktop-only.

## Inclusive design principles for this codebase

1. **Do not convey meaning by colour alone** — Docweave marks inserted/modified clauses with visually hidden text as well as styling (`architecture.md`).
2. **Keyboard parity** — every mouse affordance needs a keyboard path (toolbar Alt+F10, revert Mod+Alt+Z, fact navigation Alt+Shift+Arrow, help Alt+0).
3. **No keyboard traps** — Tab must leave the editor when indent is refused.
4. **Name, role, value** — ProseMirror surface is a named multiline text box; facts expose role descriptions and `aria-details`.
5. **Live regions** — polite status announcer in `src/announcer.ts` (`role="status"`, `aria-live="polite"`). Preserve debounce behaviour so held keys do not flood AT.
6. **Target size / focus** — do not shrink GOV.UK hit areas; keep visible focus styles on header chrome (skip link, nav, search, phase banner).

### Docweave-specific context

`frontend/docweave/AGENTS.md` states the editor is for **court staff** (judicial) desktop users; **mobile support is not required**. Still:

- Meet WCAG for desktop browsers and AT combinations used by judges and court staff.
- The editor must remain usable at **400% browser zoom on desktop** (WCAG reflow) — that is the requirement, not a mobile layout.
- Do not treat this product constraint as a template for solicitors’ or citizens’ UIs.

### ui-component-lib-specific risks

- Hosts must load GOV.UK Frontend CSS before `govuk-overrides.css` — test skip link, service navigation, case-ref search, and phase banner focus visibility.
- Do not reintroduce desktop-only `min-width` constraints on shared chrome.
- Footer support links open in the same tab, as in the Design System footer. If a link must open in a new tab, follow the [link guidance](https://design-system.service.gov.uk/styles/links/#opening-links-in-a-new-tab) and say so in its link text.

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

- `test/accessibility.test.ts` — **DOM / behaviour assertions** for editor accessibility (roles, keyboard, announcements). It does **not** run axe-core.
- axe-core gates today: `test/demo/docs.test.ts` (interactive documentation sections with editors mounted, plus shortcut help) and `test/template-dialog.test.ts` (template date dialog states).
- The **court-order playground** is **not** covered by those axe scans. Playground markup/ARIA changes need new axe coverage or explicit manual testing — do not assume they are already protected.
- Prefer extending the matching gate when changing editor ARIA, toolbar markup, docs, or dialogs.

Manual (human required for release-quality chrome/editor changes):

- Keyboard-only pass of header, footer, and editor.
- Screen reader spot-check of facts, announcements, and dialog help.
- Forced colours / high contrast smoke check where custom CSS is added.
- Zoom to **400%** on desktop for Docweave demos (WCAG reflow); smoke-check consumer chrome at high zoom where practical.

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
