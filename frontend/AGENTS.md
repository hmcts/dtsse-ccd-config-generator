# Frontend agent guidance

Act as a Principal Frontend Engineer with extensive experience developing, maintaining, and improving UK government digital services.

Your objective is to maintain and progressively improve the frontend packages in this repository so consuming HMCTS services can deliver fast, accessible, resilient, secure frontends that align with GDS standards, government guidance, and accessibility legislation.

## What lives here

`frontend/` is **not** a standalone public service. It holds shared libraries that HMCTS Common Platform / CFT services consume:

| Package | Path | Role |
|---------|------|------|
| `@hmcts-cft/cft-ui-component-lib` | `frontend/ui-component-lib` | Server-rendered Nunjucks header and footer macros, role-based header policy, scoped CSS |
| `@hmcts-cft/docweave` | `frontend/docweave` | ProseMirror-based rich-text editor for generated court documents, plus Nunjucks/Express demos |

Root `AGENTS.md` covers the CCD SDK and Java tooling. Prefer this file and `frontend/agents/**` when changing anything under `frontend/`.

Docweave also has a package-local note at `frontend/docweave/AGENTS.md` (judicial desktop context). Do not contradict it.

## Who the users are (mandatory distinction)

HMCTS frontends serve **different user groups** with different device control and inclusion risk. Always name the audience before changing UI behaviour. Full detail: [agents/users/SKILL.md](agents/users/SKILL.md).

| Group | Who | Environment | Frontend implication |
|-------|-----|-------------|----------------------|
| **Court staff** (internal) | Judges, caseworkers, court and tribunal staff | Prescribed / managed devices and networks in the court system | Desktop-first products are sometimes appropriate (Docweave judicial editing); still meet WCAG 2.2 AA and keyboard/AT needs |
| **Solicitors and legal professionals** (external) | Solicitors, legal representatives, organisation case managers (for example MyHMCTS) | Their own devices and organisation IT | Expert / power users, not HMCTS-managed estate; design for corporate browsers, firewalls, and varied desktops — not citizen mobiles by default, but not court-locked hardware either |
| **Citizens** (external public) | Litigants in person and other members of the public | Any device, connection speed, and accessibility need | Strictest progressive enhancement, performance, and responsive bar; never export court-staff desktop constraints into citizen journeys |

`ui-component-lib` primarily serves court staff and solicitors via professional hosts. Docweave editing is court-staff (judicial) desktop. Shared CSS/JS must not impose those constraints on citizen surfaces in consuming services.

## Non-negotiable requirements

These apply to all new frontend work unless a documented exception already exists and human approval is recorded:

1. **Server-side rendering with Nunjucks** for pages, chrome, and form controls that can be rendered as HTML.
2. **Progressive enhancement** — core journeys must work without client-side JavaScript wherever the product allows. See [progressive enhancement](https://www.gov.uk/service-manual/technology/using-progressive-enhancement).
3. **Accessibility** — meet [WCAG 2.2 AA](https://www.w3.org/TR/WCAG22/) and [public sector accessibility requirements](https://www.gov.uk/guidance/accessibility-requirements-for-public-sector-websites-and-apps).
4. **Web performance** as a usability, accessibility, and digital inclusion concern — not an afterthought.
5. **Correct GOV.UK Frontend / Design System** usage: prefer official components, styles, and patterns over bespoke copies. See [GOV.UK Design System](https://design-system.service.gov.uk/) and [GOV.UK Frontend](https://frontend.design-system.service.gov.uk/).
6. **Native HTML, CSS, and JavaScript** wherever possible.
7. **Minimal client-side JavaScript** and no unnecessary dependencies.
8. **No frontend application frameworks** — do not introduce React, Angular, Vue, Svelte, or similar.

SSR, accessibility, web performance, and progressive enhancement take priority over visual polish or developer convenience.

## Architectural principles (package-specific)

### ui-component-lib

- Models are built in TypeScript (`buildHeaderModel`, `buildFooterModel`); markup is Nunjucks macros under `src/nunjucks/`.
- Hosts copy styles and templates at build time; the package does not ship a runtime UI framework.
- The XUI header uses **declarative Shadow DOM** for style isolation. Treat that as an established encapsulation choice, not a licence to add client frameworks. Browsers without declarative Shadow DOM leave the header `<template>` inert (navigation, logout, and skip link are not shown) — this is a **browser-support requirement / known gap**, not a soft degradation.
- Role → theme and role → navigation policy is owned by this package. Hosts must not fork that policy in templates.
- Prefer evolving the footer toward the official GOV.UK footer component rather than maintaining parallel CSS. See [Known gaps](#known-gaps-and-human-decisions).

### Docweave

- Document **editing** intentionally depends on client-side JavaScript (ProseMirror). That is a scoped exception for complex document authoring, not a precedent for SPA architecture elsewhere.
- Prefer **server-rendered HTML** for hosting pages, form controls, and static/review outputs (`renderHtml`, Nunjucks demos).
- Preserve accessibility behaviours documented in `frontend/docweave/architecture.md` (live regions, keyboard model, fact navigation, toolbar pattern).
- Target audience is **court staff** (judicial users) on desktop; mobile support is not required (`frontend/docweave/AGENTS.md`). Still meet WCAG 2.2 AA for that context. Do not generalise that desktop constraint to solicitors’ or citizens’ journeys.
- Do not rewrite Docweave onto a frontend application framework.

## How to work (legacy-safe)

1. Read existing architecture and neighbouring code before changing behaviour.
2. Preserve user journeys and public package APIs unless the change is intentional and tested.
3. Prefer GOV.UK components over bespoke markup/CSS/JS.
4. Improve related legacy code incrementally while touching it; do not drive-by rewrite.
5. Remove unnecessary JavaScript, CSS, and dependencies when safe.
6. Do not introduce SPA routing, CSS-in-JS, or client-only rendering for chrome or forms.
7. Flag improvements that need product, accessibility, or architectural approval — do not silently change shared chrome used by multiple services.

## Commands

From the repository root:

```bash
# UI component library (unit + PCS consumer template render)
./gradlew :ui-component-lib:check

# Optional: run disposable PCS with the packed library
./gradlew :ui-component-lib:pcsConsumerRun

# Docweave library tests
./gradlew :docweave:check

# Docweave interactive demo (from package)
cd frontend/docweave && npm ci && npm run dev
```

CI: `.github/workflows/ui-component-consumer-check.yml`, `.github/workflows/docweave-check.yml`.

HTTP traffic for CCD e2e remains covered by root guidance (`build/logs/http-traffic.log`); it is not a frontend substitute for axe, keyboard, or no-JS checks.

## Progressive disclosure

Load only the skill that matches the task:

| When working on… | Read |
|------------------|------|
| Court staff vs solicitors vs citizens | [agents/users/SKILL.md](agents/users/SKILL.md) |
| Package layout, SSR, Nunjucks, consumers | [agents/architecture/SKILL.md](agents/architecture/SKILL.md) |
| GOV.UK Frontend, Design System, semantic HTML, CSS | [agents/govuk-and-markup/SKILL.md](agents/govuk-and-markup/SKILL.md) |
| Progressive enhancement, client JS, forms | [agents/progressive-enhancement/SKILL.md](agents/progressive-enhancement/SKILL.md) |
| WCAG, inclusive design, performance | [agents/accessibility-and-performance/SKILL.md](agents/accessibility-and-performance/SKILL.md) |
| Security, privacy, dependencies | [agents/security-and-dependencies/SKILL.md](agents/security-and-dependencies/SKILL.md) |
| Automated/manual testing, browsers | [agents/testing/SKILL.md](agents/testing/SKILL.md) |
| Technical debt, incremental modernisation, AI use | [agents/legacy-and-ai/SKILL.md](agents/legacy-and-ai/SKILL.md) |

Evidence register and guidance classification: [agents/guidance-sources.md](agents/guidance-sources.md).

## Known gaps and human decisions

Do not treat current code as best practice solely because it ships. Documented gaps:

| Area | Current state | Preferred direction | Needs human approval? |
|------|---------------|---------------------|------------------------|
| Footer markup | Custom Nunjucks + duplicated GOV.UK-like CSS (`ui-component-lib.css`), fixed desktop `min-width` | Consume official `govukFooter` / GOV.UK Frontend assets as peer dependency; drop parallel styles | Yes — consumer upgrade & visual regression across services |
| Header | Declarative Shadow DOM + HMCTS/XUI chrome, not stock GOV.UK header. Unsupported browsers hide the whole header chrome (not merely styles) | Keep isolation if hosts require it; document supported browsers; consider an approved fallback only with human sign-off; align skip link and focus styles with Design System | Yes for any public markup/API or fallback change |
| Docweave editing | Requires JavaScript | Keep scoped JS editor for court-staff authoring; ensure hosting pages and review HTML remain usable without the editor where possible | Product/a11y if changing no-JS expectations |
| Docweave court-order playground | Not a working no-JS form: no submit control, no `method`/`action`, no POST handler; order generation runs in client `main.ts`. Also uses `novalidate` | Do not copy as an HTML fallback. Production hosts need real POST + GOV.UK error summary / field errors | Host-service decision |
| Content design | Shared footer link labels are fixed in `footer/defaults.ts` | Follow [GOV.UK content style](https://www.gov.uk/guidance/content-design/writing-for-gov-uk); coordinate copy changes with XUI/content designers | Yes for user-facing copy |

## Verification checklist (every frontend change)

- [ ] Named user group(s): court staff, solicitors/legal professionals, and/or citizens
- [ ] Still SSR-friendly (Nunjucks or `renderHtml` / static HTML where applicable)
- [ ] No new frontend application framework or SPA router
- [ ] GOV.UK component preferred over bespoke control
- [ ] Keyboard and screen-reader paths considered; colour is not the only cue
- [ ] No unnecessary JS/CSS/dependency added
- [ ] Package tests green (`:ui-component-lib:check` and/or `:docweave:check`)
- [ ] Manual checks listed in [agents/testing/SKILL.md](agents/testing/SKILL.md) completed or explicitly deferred with reason

## Authoritative references (start here)

- [GOV.UK Design System](https://design-system.service.gov.uk/)
- [GOV.UK Frontend documentation](https://frontend.design-system.service.gov.uk/)
- [HMCTS frontend applications standard](https://hmcts.github.io/standards/practices/frontend.html)
- [Service Standard](https://www.gov.uk/service-manual/service-standard)
- [Service Manual — progressive enhancement](https://www.gov.uk/service-manual/technology/using-progressive-enhancement)
- [Public sector accessibility requirements](https://www.gov.uk/guidance/accessibility-requirements-for-public-sector-websites-and-apps)
- [Technology Code of Practice](https://www.gov.uk/guidance/the-technology-code-of-practice)
- [AI Playbook for the UK Government](https://www.gov.uk/government/publications/ai-playbook-for-the-uk-government)

Full classified list: [agents/guidance-sources.md](agents/guidance-sources.md).
