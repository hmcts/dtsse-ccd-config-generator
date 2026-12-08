---
name: frontend-architecture
description: >-
  Architecture for HMCTS frontend packages (ui-component-lib and Docweave):
  Nunjucks library contracts, model builders, consumer integration, and what
  not to rewrite. Use when changing package structure, templates, Express
  demos, or host integration.
---

# Service architecture and application structure

## Scope

Apply when changing layout under `frontend/`, package exports, Nunjucks macros, model builders, or how PCS/other hosts consume the libraries.

Audience first: **internal vs external** (can HMCTS control the hardware?), then court staff / solicitors / citizens — see [users/SKILL.md](../users/SKILL.md). Do not treat “expert UI” as a user type. Host apps may follow HMCTS citizen-SSR vs professional-SPA conventions. Code in `frontend/` stays **Nunjucks libraries without application frameworks**; that package contract is separate from whether a staff host page must work without JavaScript.

## Package map

```text
frontend/
  AGENTS.md                 ← non-negotiables and entry point
  agents/                   ← progressive disclosure skills
  ui-component-lib/         ← @hmcts-cft/cft-ui-component-lib
    src/
      index.ts              ← model builders (header, footer, filters, my-work, search, create-case)
      policy/               ← theme + navigation rules from roles
      footer/               ← footer model + defaults
      filters/              ← workbasket + filters/results page models
      my-work/ search-cases/ create-case/
      nunjucks/
        xui-header/         ← Manage Cases header (service navigation, no crown)
        footer/             ← govukFooter wrapper
        workbasket-filters/ filters-results-page/
        my-work/ search-cases/ create-case/
      styles/               ← fonts + govuk-overrides.css (+ empty xui-header.css shim)
      demo/                 ← ExUI-shaped migration shell (port 3001)
    test/                   ← contract + GOV.UK fixture parity
  docweave/                 ← @hmcts-cft/docweave
    src/                    ← editor, reconciliation, renderHtml
    examples/court-order/   ← Nunjucks + Express + GOV.UK Frontend demo
    architecture.md         ← canonical editor design notes
```

Gradle modules: `:ui-component-lib`, `:docweave` (see root `settings.gradle`).

## Rendering model

**Package contract (preserve):** `ui-component-lib` and Docweave demos ship **Nunjucks** macros/templates and model builders. Do not rewrite those libraries onto a frontend application framework or replace their published Nunjucks contracts with client-only templating.

**Host pages (audience-scoped):**

- **Citizen-facing / public-facing** hosts: server-render pages, chrome, and form controls with Nunjucks (or equivalent HTML) so core journeys work without client JavaScript.
- **Staff / judicial** hosts and **solicitor professional UIs** (ExUI / MyHMCTS-style, including Docweave): may rely on JavaScript. Prefer reusing the Nunjucks chrome libraries where they fit; do not invent a no-JS page fallback for those surfaces.

### ui-component-lib pattern (approved)

1. Host builds models in Node/TypeScript:

```ts
import { buildHeaderModel, buildFooterModel } from '@hmcts-cft/cft-ui-component-lib';

const headerModel = buildHeaderModel({
  xuiBaseUrl: process.env.XUI_BASE_URL,
  environment: process.env.NODE_ENV === 'production' ? 'prod' : 'aat',
  user: { roles: ['caseworker-civil'] },
});
const footerModel = buildFooterModel();
```

2. Host copies `src/styles` and `src/nunjucks` into its asset/view trees at build time (see package `README.md`).
3. Host CSS cascade: `govuk-frontend` → `ui-component-lib.css` → `govuk-overrides.css` last (hard contract).
4. Templates import macros and render models — no client hydration step. `test/all-macros-gate.test.mjs` must stay green when adding macros.

Evidence: `frontend/ui-component-lib/README.md`, consumer check in `frontend/ui-component-lib/build.gradle` (`pcsConsumerCheck`).

### Docweave hosting pattern (approved)

- Demo app: `examples/court-order/server/app.ts` configures Nunjucks with GOV.UK Frontend `dist` on the search path and extends `govuk/template.njk`.
- Library can serialise review HTML without a DOM via `renderHtml(snapshot)` (`architecture.md`).
- Demo mounts the editor on a Nunjucks page (`views/index.njk`); production Docweave hosts may rely on JavaScript and need no no-JS path.

## Routing, controllers, middleware

These packages are libraries, not full casework apps:

| Concern | Where it lives | Guidance |
|---------|----------------|----------|
| Demo HTTP routes | `docweave/examples/court-order/server/app.ts` | Keep demos thin; disable `x-powered-by`; static GOV.UK assets from `govuk-frontend` |
| Template search API | `docweave/src/templates/express.ts` | JSON API for template proxy — not a substitute for HTML forms |
| Session / auth | Host services (e.g. PCS); demo has `local-auth.ts` | Do not invent auth inside ui-component-lib |
| Form posts | Host / demo | For **citizen / public-facing** hosts: prefer standard form POST + SSR error pages over XHR-only submits. Docweave, staff-only, and solicitor professional UIs (ExUI) have no no-JS POST requirement |

## Established decisions (preserve until approved otherwise)

- **Policy centralisation** — header theme and XUI links are computed in `ui-component-lib/src/policy/`, not in each host.
- **Fixed host contracts** — asset mount `/assets/ui-component-lib` and logout `/logout` are fixed for the header package.
- **GOV.UK header composer** — light-DOM macros shared across XUI-style hosts; overrides in `govuk-overrides.css`.
- **ProseMirror for Docweave** — complex document editing without adopting React/Vue/Angular.
- **PCS as consumer fixture** — `test-projects/pcs-frontend` submodule validates real template integration; do not edit the submodule checkout in CI (disposable copy under `build/pcs-consumer`). `preparePcsConsumer` patches that disposable copy so legal-rep pages load `govuk-overrides.css` last; `pcsConsumerCheck` asserts the link. Upstream PCS still needs the same one-liner when a writable PR can land.

## Common pitfalls

- Adding a client SPA shell “for consistency” with Docweave’s editor.
- Duplicating role→nav rules in a host template.
- Changing macro parameter shapes without updating `test/contract.test.mjs` and PCS consumer check.
- Assuming `frontend/` is a deployable service — publish npm artefacts; hosts deploy.

## Verification

```bash
./gradlew :ui-component-lib:check
./gradlew :docweave:check
```

Manual: for chrome changes, run `./gradlew :ui-component-lib:pcsConsumerRun` and inspect header/footer on a real legal-representative page.

## References

- [GOV.UK Frontend — Nunjucks](https://frontend.design-system.service.gov.uk/)
- [Service Manual — progressive enhancement](https://www.gov.uk/service-manual/technology/using-progressive-enhancement)
- Package READMEs under `frontend/ui-component-lib` and `frontend/docweave`
