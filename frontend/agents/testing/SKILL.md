---
name: frontend-testing
description: >-
  Automated and manual testing, browser and device expectations for HMCTS
  frontend packages. Use when adding tests, changing CI, or verifying
  accessibility, visual, or consumer regressions.
---

# Testing and browser compatibility

## Strategy alignment

Root `docs/testing-strategy.md` emphasises behaviour over mocks for the CCD SDK. Frontend packages add complementary gates:

| Gate | Command / location | Intent |
|------|--------------------|--------|
| ui-component-lib lint | `npm run lint` (Oxlint; also via `npm test`) | JS/TS correctness rules for package sources |
| ui-component-lib unit/contract | `./gradlew :ui-component-lib:check` → `npm test` → `test/*.test.mjs` | Model policy + Nunjucks HTML contracts |
| ui-component-lib GOV.UK fixture parity | same `npm test` → `test/govuk-parity.test.mjs` | **100%** byte-for-byte HTML match for every non-hidden `govuk-frontend` fixture |
| ui-component-lib coverage | same `npm test` via **c8 --all** (`--statements/lines/branches/functions 100`) on published `src/**/*.ts` | Fail the build if library TypeScript coverage drops below 100% on any metric, including files no test imported |
| PCS consumer render | same Gradle check (`pcsConsumerCheck`) | Real host template still renders header/footer and links `govuk-overrides.css` after package styles |
| All published macros | `test/all-macros-gate.test.mjs` (via `npm test`) | Every `package.json` `./nunjucks/*/macro.njk` export (and each `{% macro %}` it declares) renders with its default model builder |
| Docweave lint + tests | `./gradlew :docweave:check` → `npm run test:built` (Oxlint + typecheck + tests) | Editor behaviour, a11y unit coverage, package smoke |
| Docweave coverage | follow-up (not gated yet) | Same c8 100% pattern planned for `frontend/docweave/src` |
| CI | `ui-component-consumer-check.yml`, `docweave-check.yml` | Path-filtered PR protection |

Prefer extending existing contract/a11y tests over new mock-heavy suites.

## What to test when you change…

### Nunjucks / models (ui-component-lib)

- Theme selection and nav filtering by role (`contract.test.mjs`).
- Rendered markers: no `govuk-header` crown, `govuk-service-navigation`, `govuk-phase-banner`, case-ref search (`govuk-input` / `govuk-button`), logout href, stylesheet hooks (mirrored in Gradle consumer script).
- No declarative Shadow DOM on the production header (`shadowrootmode` must stay absent).
- Footer output byte-identical to the official `govukFooter` macro, with the Design System support links (same tab).

### GOV.UK wrappers

- Use [GOV.UK Frontend HTML fixtures](https://frontend.design-system.service.gov.uk/testing-your-html/) when claiming parity with official components.
- For composed chrome, assert byte-identical HTML for each official macro’s params (phase banner, footer), and assert the header has no crown, not the full shell.
- When **upgrading** `govuk-frontend`, follow [govuk-frontend-upgrade/SKILL.md](../govuk-frontend-upgrade/SKILL.md): every visible fixture must stay byte-identical via `govuk-parity.test.mjs` — do not fuzzy-match or invent lookalike HTML to clear failures.

### Docweave editor

- Accessibility **behaviour** assertions in `test/accessibility.test.ts` (not axe-core).
- axe-core today: `test/demo/docs.test.ts`, `test/template-dialog.test.ts` — **not** the court-order playground.
- Reconciliation, clipboard, keyboard, and golden HTML tests already under `frontend/docweave/test/`.
- Extend the matching gate when changing docs, dialogs, or playground markup.

## Manual testing (required for meaningful UI change)

Automated CI does **not** replace:

1. **Keyboard-only** walkthrough of header, footer, and editor.
2. **Screen reader** spot check (VoiceOver on macOS is typical for local HMCTS frontend work).
3. **No-JS** check **only for citizen / public-facing surfaces** (core journey without client JavaScript). Do **not** require a no-JS pass for Docweave, staff chrome, or solicitor **professional UI** (ExUI) — there is no no-JS expectation there.
4. **Consumer visual check** via `./gradlew :ui-component-lib:pcsConsumerRun` when chrome CSS/markup changes (solicitor / legal-representative host path).
5. **Forced colours / focus** smoke test when custom CSS changes.
6. Name **internal vs external** and the audience under test (court staff, solicitors, citizens); match device assumptions — see [users/SKILL.md](../users/SKILL.md). Do not infer audience from product nicknames such as “expert UI”.

Record in the PR if a manual item was skipped and why.

## Browser and device compatibility

Follow [browsers and devices](https://www.gov.uk/service-manual/technology/designing-for-different-browsers-and-devices) and [HMCTS frontend standards](https://hmcts.github.io/standards/practices/frontend.html). From February 2026 the Service Manual list is the latest stable versions of:

- iOS: Safari, Chrome, Edge
- Android: Chrome, Samsung Internet, Firefox
- Windows: Edge, Chrome, Firefox
- macOS: Safari, Chrome, Firefox

The bar is that users can reach and use every feature they need. Small visual differences are fine. Internal services may pick browsers from their own analytics. GOV.UK Frontend grades browsers A to C by `type="module"` support (grade X, including IE11, gets CSS but no JS), so a browser in grade X must still get a working HTML page.

Assistive technology: test the Service Manual combinations in [accessibility-and-performance/SKILL.md](../accessibility-and-performance/SKILL.md#assistive-technology-the-service-manual-expects).

Package-specific expectations by audience:

| Surface | Audience | Expectation |
|---------|----------|-------------|
| ui-component-lib | Internal court staff and external solicitors / legal professionals | Evergreen browsers used by XUI/MyHMCTS-style hosts; MyHMCTS guidance emphasises current Chrome/Edge for professionals |
| Docweave editor | Internal court staff (judicial) | **Desktop** only per `frontend/docweave/AGENTS.md`; mobile not in scope |
| Citizen hosts (consumers) | External citizens | Do not push internal desktop-only shared CSS into citizen journeys; responsive + slow-network testing required in those services |

Do not add polyfill stacks casually — weigh weight vs audience.

## Common pitfalls

- Asserting on implementation class names that GOV.UK may rename — prefer stable contracts and fixtures.
- Updating `test-projects/pcs-frontend` gitlink without intentional consumer upgrade.
- Assuming axe-clean means WCAG-complete.
- Assuming `accessibility.test.ts` or the playground is axe-covered — check the actual gate.
- Testing only internal desktops when the change affects external solicitor or citizen journeys.
- Using “expert” or an “expert UI” label instead of internal/external to decide device support.

## References

- Root `docs/testing-strategy.md`
- [Testing with assistive technologies](https://www.gov.uk/service-manual/technology/testing-with-assistive-technologies)
- [Browsers and devices](https://www.gov.uk/service-manual/technology/designing-for-different-browsers-and-devices)
