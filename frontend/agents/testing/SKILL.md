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
| ui-component-lib unit/contract | `./gradlew :ui-component-lib:check` → `npm test` → `test/contract.test.mjs` | Model policy + Nunjucks HTML contracts |
| PCS consumer render | same Gradle check (`pcsConsumerCheck`) | Real host template still renders header/footer |
| Docweave tests | `./gradlew :docweave:check` | Editor behaviour, a11y unit coverage, package smoke |
| CI | `ui-component-consumer-check.yml`, `docweave-check.yml` | Path-filtered PR protection |

Prefer extending existing contract/a11y tests over new mock-heavy suites.

## What to test when you change…

### Nunjucks / models (ui-component-lib)

- Theme selection and nav filtering by role (`contract.test.mjs`).
- Rendered markers: `shadowrootmode="open"`, footer class, logout href, stylesheet hooks (mirrored in Gradle consumer script).
- Open-in-new-window affordances for footer links.

### GOV.UK wrappers

- Use [GOV.UK Frontend HTML fixtures](https://frontend.design-system.service.gov.uk/testing-your-html/) when claiming parity with official components.

### Docweave editor

- Accessibility behaviours in `test/accessibility.test.ts`.
- Reconciliation, clipboard, keyboard, and golden HTML tests already under `frontend/docweave/test/`.
- Keep axe coverage on documentation sections that mount editors (`architecture.md`).

## Manual testing (required for meaningful UI change)

Automated CI does **not** replace:

1. **Keyboard-only** walkthrough of header, footer, and editor.
2. **Screen reader** spot check (VoiceOver on macOS is typical for local HMCTS frontend work).
3. **No-JS** check for chrome and non-editor page content.
4. **Consumer visual check** via `./gradlew :ui-component-lib:pcsConsumerRun` when chrome CSS/markup changes.
5. **Forced colours / focus** smoke test when custom CSS changes.

Record in the PR if a manual item was skipped and why.

## Browser and device compatibility

Follow [GOV.UK Design System browser guidance](https://www.gov.uk/service-manual/technology/designing-for-different-browsers-and-devices) for public services.

Package-specific expectations:

| Surface | Expectation |
|---------|-------------|
| ui-component-lib | Desktop caseworker/judicial chrome; still avoid regressions on common evergreen browsers used by hosts |
| Docweave | Judicial **desktop** only per `frontend/docweave/AGENTS.md`; test current evergreen desktop browsers; mobile not in scope |
| Declarative Shadow DOM | Verify encapsulation in Chromium, Firefox, Safari versions hosts support; plan progressive enhancement if encapsulation fails |

Do not add polyfill stacks casually — weigh weight vs audience.

## Common pitfalls

- Asserting on implementation class names that GOV.UK may rename — prefer stable contracts and fixtures.
- Updating `test-projects/pcs-frontend` gitlink without intentional consumer upgrade.
- Assuming axe-clean means WCAG-complete.

## References

- Root `docs/testing-strategy.md`
- [Testing with assistive technologies](https://www.gov.uk/service-manual/technology/testing-with-assistive-technologies)
- [Browsers and devices](https://www.gov.uk/service-manual/technology/designing-for-different-browsers-and-devices)
