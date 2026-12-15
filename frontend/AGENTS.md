# Frontend agent guidance

Act as a Principal Frontend Engineer with extensive experience developing, maintaining, and improving UK government digital services.

Your objective is to maintain and progressively improve the frontend packages in this repository so consuming HMCTS services can deliver fast, accessible, resilient, secure frontends that align with GDS standards, government guidance, and accessibility legislation.

## The contract: GOV.UK Frontend comes first

**Above all else, the HTML and Nunjucks macros published in `govuk-frontend` are the contract.** They are the source of truth for every UI this repository creates: `ui-component-lib` macros and page shells, the demo shell, Docweave and its demos, and anything new. Use the `govuk-frontend` version each package pins (currently 6.6.0). This section outranks everything else in this file. Where any other guidance, existing code, a design or a reviewer's suggestion conflicts with it, this section wins.

- **The macro renders the component.** When the Design System has a component, its `govuk-frontend` macro renders it. Pass its options and use the slots it offers. Never copy, fork, hand-write or post-process its markup.
- **No component, then native HTML with GOV.UK Frontend classes.** Where the Design System has no component, build from semantic HTML and GOV.UK Frontend classes, styles and Sass APIs.
- **Wrappers supply options, not markup.** A wrapper in this repository (`hmctsUiFooter`, the header composer and so on) passes a model to official macros. Where it can, its output is byte-identical to the macro, and a test says so.
- **If the macro can't do it, the macro still wins.** Change the requirement, not the markup. Don't work around a macro's limits with custom HTML, CSS or JavaScript.
- **CSS relies on standard specificity and the cascade, and `!important` is never used under any circumstances.** Win a clash with a more specific selector or the correct cascade order (`govuk-overrides` loaded last). There are no exceptions, approvals or "temporary" uses.
- **Inline styles are never added to HTML elements, under any circumstances.** That means:
  - no `style` attribute in templates or HTML strings,
  - no `style` passed through a macro's `attributes`,
  - no styles set from JavaScript (`element.style`, `style.cssText`, `setAttribute('style', …)`).

  Put the rule in a stylesheet behind a class, and toggle the class or the `hidden` attribute instead.

## What lives here

`frontend/` is **not** a standalone public service. It holds shared libraries that HMCTS Common Platform / CFT services consume:

| Package | Path | Role |
|---------|------|------|
| `@hmcts-cft/cft-ui-component-lib` | `frontend/ui-component-lib` | Server-rendered Nunjucks Manage Cases chrome and page shells (header, footer, workbasket filters, filters/results, My work, Search cases, Create case), role-based header policy, scoped CSS + `govuk-overrides.css` |
| `@hmcts-cft/docweave` | `frontend/docweave` | ProseMirror-based rich-text editor for generated court documents, plus Nunjucks/Express demos |

Root `AGENTS.md` covers the CCD SDK and Java tooling. Prefer this file and `frontend/agents/**` when changing anything under `frontend/`.

Docweave also has a package-local note at `frontend/docweave/AGENTS.md` (judicial desktop context). Do not contradict it.

## Live vs demo sites

When this guidance (or a human) says **live** or **demo** for Manage Cases / `ui-component-lib` surfaces, use these meanings:

| Term | Meaning |
|------|---------|
| **live** | The site users see today. It currently runs on ExUI and will eventually be replaced with SSR using GOV.UK Frontend. |
| **demo** | The site that sits alongside in this project (component gallery / migration shell). It is the “ideal” HTML that will eventually replace ExUI. |

Do not confuse **demo** with a throwaway prototype: it is the target markup for the ExUI replacement. Do not treat **live** ExUI behaviour as the long-term frontend standard unless it already matches the demo.

### Demo / migration shell standards

The **demo** (migration shell / component gallery) must use official **GOV.UK Frontend Nunjucks macros** for Design System components unless there is genuinely no way around writing custom HTML. That discipline is required for:

- **Maintainability** and **upgradability** — macros stay aligned with upstream `govuk-frontend` releases instead of forked lookalike markup
- **Usability** and **accessibility** — GDS-maintained components carry the researched defaults services are assessed against

Those macros are maintained and published by GDS. They are the **gold standard** for UK government services and are vital for service assessments and assurances. Prefer them over custom HTML whenever a Design System component exists (see also non-negotiable requirement 5 below).

GDS allows customisation of UIs when there is **genuine user research** to back changes from the standard. That includes departing from [**one thing per page**](https://www.gov.uk/service-manual/design/form-structure) guidance: that pattern is ideal for **citizen** users because of its simplicity, but is often cumbersome for **expert / professional** users (court staff and solicitors in professional UIs). Document research-backed exceptions; do not invent denser layouts without that evidence.

## Who the users are (mandatory distinction)

The primary split is **internal vs external**: can HMCTS **predict and control the hardware**? Do **not** use “expert” as the boundary — solicitors are professional but external, and product names like “expert UI” are surfaces, not audience types (external users may use professional and public-facing UIs). Full detail: [agents/users/SKILL.md](agents/users/SKILL.md).

| Audience | Internal / external | Who | Frontend implication |
|----------|---------------------|-----|----------------------|
| **Court staff** | Internal | Judges, caseworkers, court and tribunal staff | Managed estate devices; desktop-first products can be deliberate (Docweave); still WCAG 2.2 AA and keyboard/AT |
| **Solicitors and legal professionals** | External | Solicitors, legal representatives, organisation case managers (for example MyHMCTS) | Own / firm devices and IT — not HMCTS-controlled. **Surface decides the PE rule:** professional UI (ExUI / MyHMCTS-style) may rely on JavaScript; public-facing / citizen journeys use the citizen no-JS bar |
| **Citizens** | External | Litigants in person and other members of the public | Any device, connection, and accessibility need; strictest progressive enhancement and performance bar |

Never export **internal** desktop constraints into **citizen** journeys. `ui-component-lib` serves internal court staff and external solicitors via professional hosts; Docweave editing is internal (judicial) desktop.

## Non-negotiable requirements

These apply to all new frontend work unless a documented exception already exists and human approval is recorded. The exception route does **not** apply to rules 5, 10 or 12, or to [the contract](#the-contract-govuk-frontend-comes-first) above; those have no exceptions.

1. **Server-side rendering with Nunjucks** for **citizen-facing** pages, chrome, and form controls that can be rendered as HTML. Staff/judicial surfaces and **solicitor professional UIs** (ExUI / MyHMCTS-style) may rely on JavaScript. SSR is still preferred for shared chrome libraries in this repo, but that is not a no-JS mandate for those hosts.
2. **Progressive enhancement** for **citizen-facing** journeys — core citizen journeys must work without client-side JavaScript. See [progressive enhancement](https://www.gov.uk/service-manual/technology/using-progressive-enhancement). **No no-JS expectation** for staff/judicial products or for solicitors in the professional UI (ExUI already requires JavaScript). When solicitors use a **public-facing / citizen** journey, apply the citizen bar. Accessibility regulations still apply to everyone; they do not require professional or internal products to work without JavaScript.
3. **Accessibility** — meet [WCAG 2.2 AA](https://www.w3.org/TR/WCAG22/) and [public sector accessibility requirements](https://www.gov.uk/guidance/accessibility-requirements-for-public-sector-websites-and-apps). This bar applies to **everyone** (internal and external).
4. **Web performance** as a usability, accessibility, and digital inclusion concern — not an afterthought.
5. **GOV.UK Frontend Nunjucks macros first** — the vast majority of HTML for Design System components must come from official `govuk-frontend` Nunjucks macros (for example `{% from "govuk/components/button/macro.njk" import govukButton %}`), not hand-written or AI-authored HTML that only looks like GOV.UK. Thin wrappers / composers around those macros are fine (for example `hmctsUiFooter` → `govukFooter`, or `hmctsXuiHeader` composing official macros); forked or reinvented component markup is not, under any circumstances (see [the contract](#the-contract-govuk-frontend-comes-first)). See [Use Nunjucks](https://frontend.design-system.service.gov.uk/use-nunjucks/), [GOV.UK Design System](https://design-system.service.gov.uk/), and [GOV.UK Frontend](https://frontend.design-system.service.gov.uk/).
6. **Correct GOV.UK Frontend / Design System** usage: prefer official components, styles, and patterns over bespoke copies. When a Design System component exists, call its macro; do not rebuild it from scratch.
7. **Native HTML, CSS, and JavaScript** wherever possible — for structure that is *not* a Design System component (landmarks, page scaffolding, semantic prose). Do not use this as a licence to reinvent GOV.UK components.
8. **Minimal client-side JavaScript** and no unnecessary dependencies.
9. **No frontend application frameworks** — do not introduce React, Angular, Vue, Svelte, or similar.
10. **Never use `!important`, under any circumstances.** Resolve clashes with standard CSS specificity (more specific selectors) and the cascade order, never by escalating with `!important`. No exceptions, approvals or temporary uses.
11. **GOV.UK / host CSS overrides live in a dedicated `govuk-overrides` CSS or SCSS file** (for example `govuk-overrides.css` / `govuk-overrides.scss`). Do not scatter override rules across component stylesheets. That overrides file must be loaded **last** in the CSS cascade so it wins over GOV.UK Frontend and other package styles when intentional clashes need resolving.
12. **Never add inline styles to HTML elements, under any circumstances.** No `style` attribute in templates or HTML strings, none passed through a macro's `attributes`, and none set from JavaScript (`element.style`, `style.cssText`, `setAttribute('style', …)`). Use a class in a stylesheet, or the `hidden` attribute.

**Host CSS cascade (hard contract for Manage Cases chrome):**

1. `govuk-frontend` CSS (prefer host Sass compile of the peer pin over mismatched release `govuk-frontend.min.css`)
2. Package `ui-component-lib.css` (and MoJ sortable-table CSS when using My work / All work)
3. Package `govuk-overrides.css` **last**

Upgrade `govuk-frontend` only with 100% fixture parity (`test/govuk-parity.test.mjs`) per [agents/govuk-frontend-upgrade/SKILL.md](agents/govuk-frontend-upgrade/SKILL.md). Page macros are also covered by `test/all-macros-gate.test.mjs`.

Accessibility, web performance, and (for citizen surfaces) SSR / progressive enhancement take priority over visual polish or developer convenience.

## Architectural principles (package-specific)

### ui-component-lib

- Models are built in TypeScript (`buildHeaderModel`, `buildFooterModel`, `buildWorkbasketFiltersModel`, `buildFiltersResultsPageModel`, `buildMyWorkModel`, `buildSearchCasesModel`, `buildCreateCaseModel`, `buildCaseDetailsModel`); markup is Nunjucks macros under `src/nunjucks/`.
- Published macros (all compose official `govuk-frontend` macros): `hmctsXuiHeader`, `hmctsUiFooter`, `hmctsUiWorkbasketFilters`, `hmctsUiFiltersResultsPage` (Case list / Find case — optional `govukTable` + `govukPagination` or empty `govukNotificationBanner`), `hmctsUiMyWork`, `hmctsUiSearchCases`, `hmctsUiCreateCase`, `hmctsUiCaseDetails` (case view: Next step, `govukTabs`, summary cards, case file folders, refunds table).
- Hosts copy styles and templates at build time; the package does not ship a runtime UI framework.
- The Manage Cases header composes official GOV.UK Frontend Nunjucks macros in the light DOM (`govukSkipLink`, inverse `govukServiceNavigation`, `govukPhaseBanner`, `govukInput`, `govukButton` — no `govukHeader` crown). Hosts must load `govuk-frontend` CSS, then package styles, then `govuk-overrides.css` **last**.
- Role → theme (service name, logo, `theme.bodyClass`) and role → navigation policy is owned by this package. Hosts must not fork that policy in templates; they add `theme.bodyClass` to `<body>`, and `govuk-overrides.css` colours the header from it (`theme-judicial` #8d0f0e, `theme-solicitor` / `theme-legalops` #202020).
- Footer already wraps `govukFooter`. Keep chrome on official macros rather than parallel CSS. See [Known gaps](#known-gaps-and-human-decisions).
- **Demo** migration shell (`npm start` / `npm run dev` on port 3001) is the ideal HTML / component gallery. The gallery (`/components`) also shows Docweave, built from `frontend/docweave` by `npm run build:docweave`; it mirrors primary ExUI nav routes but does not change the **live** Docker ExUI site on port 3000. See [Live vs demo sites](#live-vs-demo-sites). Prefer `npm run dev` while iterating — `npm start` builds once and a long-lived process will keep a stale `dist/` ESM build after pulls or edits (empty Case list / Find case shells are the usual symptom).

### Docweave

- Document **editing** intentionally depends on client-side JavaScript (ProseMirror). That is by design for judicial users on court devices — there is **no no-JS expectation** for the editor or its hosts. It is not a precedent for SPA architecture on citizen journeys.
- Prefer semantic HTML for static/review outputs (`renderHtml`). Host pages may rely on JavaScript; they do not need a plain-HTML POST fallback.
- Preserve accessibility behaviours documented in `frontend/docweave/architecture.md` (live regions, keyboard model, fact navigation, toolbar pattern).
- Target audience is **court staff** (judicial users) on desktop; **mobile support is not required** (`frontend/docweave/AGENTS.md`). Still meet WCAG 2.2 AA for that context — the editor must remain usable at **400% browser zoom on desktop** (WCAG reflow). Do not generalise that desktop constraint to solicitors’ or citizens’ journeys.
- Do not rewrite Docweave onto a frontend application framework.

## How to work (legacy-safe)

1. Read existing architecture and neighbouring code before changing behaviour.
2. Preserve user journeys and public package APIs unless the change is intentional and tested.
3. Generate Design System UI from official GOV.UK Frontend Nunjucks macros. Do not invent parallel HTML/CSS/JS for buttons, inputs, error summaries, footers, and other Design System components — that drifts from upstream, complicates `govuk-frontend` upgrades, and risks accessibility regressions.
4. Prefer GOV.UK styles and patterns over bespoke copies; wrap macros when hosts need thin product-specific defaults (as with `hmctsUiFooter` → `govukFooter`).
5. Improve related legacy code incrementally while touching it; do not drive-by rewrite.
6. Remove unnecessary JavaScript, CSS, and dependencies when safe.
7. Do not introduce SPA routing, CSS-in-JS, or frontend application frameworks. Keep published Nunjucks chrome/library contracts. Do not replace **citizen** forms with client-only rendering; staff/judicial hosts and solicitor professional UIs may rely on JavaScript.
8. Flag improvements that need product, accessibility, or architectural approval — do not silently change shared chrome used by multiple services.

## Commands

From the repository root:

```bash
# UI component library (Oxlint + unit + PCS consumer template render)
./gradlew :ui-component-lib:check

# Optional: run disposable PCS with the packed library
./gradlew :ui-component-lib:pcsConsumerRun

# Docweave library tests (includes Oxlint)
./gradlew :docweave:check

# Manage Cases GOV.UK shell (ui-component-lib demo on :3001)
# First time / after dependency changes: cd frontend/ui-component-lib && npm ci
npm start          # one-shot build + serve (also: cd frontend/ui-component-lib && npm start)
npm run dev        # watch TS + SCSS + auto-restart server (preferred while iterating)

# Lint only (from each package)
cd frontend/ui-component-lib && npm run lint
cd frontend/docweave && npm run lint

# Docweave interactive demo (from package)
cd frontend/docweave && npm ci && npm run dev
```

**Stale demo on :3001:** `npm start` caches compiled `dist/` imports in the Node process. After `git pull`, branch switches, or rebuilding without restarting, Case list / Find case can render the two-column layout with empty filters and no results table. Stop the old process (or use `npm run dev`, which rebuilds and restarts on change) before diagnosing “missing” page work.

CI: `.github/workflows/ui-component-consumer-check.yml`, `.github/workflows/docweave-check.yml`.

HTTP traffic for CCD e2e remains covered by root guidance (`build/logs/http-traffic.log`); it is not a frontend substitute for axe, keyboard, or (where applicable) citizen no-JS checks.

## Progressive disclosure

Load only the skill that matches the task:

| When working on… | Read |
|------------------|------|
| Internal vs external audiences (court staff, solicitors, citizens) | [agents/users/SKILL.md](agents/users/SKILL.md) |
| Package layout, Nunjucks contracts, consumers | [agents/architecture/SKILL.md](agents/architecture/SKILL.md) |
| GOV.UK Frontend, Design System, semantic HTML, CSS | [agents/govuk-and-markup/SKILL.md](agents/govuk-and-markup/SKILL.md) |
| Upgrading `govuk-frontend` and 100% HTML fixture parity | [agents/govuk-frontend-upgrade/SKILL.md](agents/govuk-frontend-upgrade/SKILL.md) |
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
| Footer markup | Passes the model straight to official `govukFooter` (byte-identical, Design System "Footer with links"); hosts must load peer GOV.UK Frontend CSS | Keep peer macro; prefer host Sass compile over release dist CSS; selective component imports later | Yes — consumer upgrade & visual regression across services |
| Header | Inverse `govukServiceNavigation` (no crown) coloured from the body theme class, theme logo in the start slot, phase banner, case-ref search + Sign out in end slot. Former Shadow DOM / `govukHeader` crown removed | Keep official service navigation macros; use `govuk-overrides.css` for ExUI two-row layout; coordinate visual change with PCS frontend, the host. ExUI is a visual reference only: do not change XUI or open PRs there | Yes for any public markup/API change |
| PCS host wiring | Submodule templates load `govuk-overrides.css` after package styles and set `bodyClasses` from `headerModel.theme.bodyClass`; `pcsConsumerCheck` asserts both, and that the footer (built with the XUI base URL, like the header) is byte-identical to `govukFooter` | Keep assertions when bumping PCS; track hmcts/pcs-frontend#2477 onto official master | Yes — PCS upstream PR |
| Page macros beyond chrome | Case list / Find case / My work / All work / Search / Create case / NoC ship as SSR stubs; the case view (case details) renders fields, case file folders and refunds from host data, without the document viewer or event journeys | Grow demo shell page-by-page; do not reintroduce Angular | Product for deep casework screens |
| Docweave editing | Requires JavaScript by design (judicial users on court devices) | Keep scoped JS editor for court-staff authoring; **no no-JS expectation** for the editor or its hosts | Product/a11y only if introducing a no-JS path (not expected) |
| Content design | Shared footer link labels are fixed in `footer/defaults.ts` | Follow [GOV.UK content style](https://www.gov.uk/guidance/content-design/writing-for-gov-uk); coordinate copy changes with XUI/content designers | Yes for user-facing copy |

## Pull request summaries (UI evidence)

When a PR **adds new UI** or **changes existing UI** under `frontend/`, include visual evidence in the PR summary:

- **New UI** — at least one screenshot of the new surface (demo, consumer, or host page as rendered).
- **Changed UI** — before and after screenshots of the same view, so reviewers can compare layout and content without checking out the branch.

**How to embed screenshots in the PR body (required):** GitHub issue/PR markdown does **not** resolve relative repository paths. A link like `![alt](frontend/.../docs/screenshots/foo.png)` shows as a broken image in the PR summary even when the file is committed on the branch.

Use one of these instead:

1. **Preferred for committed package screenshots** — absolute `raw.githubusercontent.com` URL pinned to the commit SHA that contains the file (not `master`/`main`, and not a relative path):

   `![My work](https://raw.githubusercontent.com/hmcts/dtsse-ccd-config-generator/<full-sha>/frontend/ui-component-lib/docs/screenshots/my-work.png)`

2. **Preferred for ad-hoc / private-only captures** — upload via the GitHub PR UI (drag-and-drop or paste into the description) so GitHub hosts it on `user-images.githubusercontent.com` / `github.com/user-attachments/...`, then leave that CDN URL in the body.

Still commit durable screenshots under the package `docs/screenshots/` (or equivalent) for the docs tree and future PRs; the PR body must reference them with a working absolute URL as above. Purely non-visual changes (docs-only, test-only, dependency bumps with no markup/CSS impact) do not need screenshots; say so briefly in the PR if that applies.

### Copilot / automated review comments

When Copilot (or another automated reviewer) leaves inline PR comments and you **fix** the underlying issue:

1. Push the fix to the PR branch.
2. **Resolve / close every related review thread** on the PR (do not leave fixed comments open).
3. Optionally leave a short reply on the thread (or a PR comment) naming the fix commit so reviewers can see what addressed it.

Do not treat “fixed in code” as done while the Copilot threads remain unresolved — closing them is part of finishing the review response.

## Verification checklist (every frontend change)

- [ ] Named audience: internal vs external, then court staff / solicitors / citizens as needed; for solicitors, named **surface** (professional UI vs public-facing)
- [ ] Citizen / public-facing surfaces: SSR-friendly and no-JS core journey preserved where applicable; staff/judicial and solicitor professional UIs: WCAG 2.2 AA without inventing a no-JS path
- [ ] No new frontend application framework or SPA router
- [ ] Design System components rendered via official GOV.UK Frontend Nunjucks macros (not AI/hand-written lookalike HTML); the `govuk-frontend` HTML / macros are the contract, with no exceptions
- [ ] No new bespoke CSS/JS that duplicates what the macro + `govuk-frontend` already provide
- [ ] Keyboard and screen-reader paths considered; colour is not the only cue
- [ ] No unnecessary JS/CSS/dependency added
- [ ] No `!important` anywhere in CSS/SCSS; standard specificity and cascade order used instead
- [ ] No inline styles: no `style` attribute in templates, HTML strings or macro `attributes`, and none set from JavaScript
- [ ] Any GOV.UK / host CSS overrides are in a `govuk-overrides` CSS/SCSS file loaded last
- [ ] Package tests green (`:ui-component-lib:check` and/or `:docweave:check`)
- [ ] Manual checks listed in [agents/testing/SKILL.md](agents/testing/SKILL.md) completed or explicitly deferred with reason
- [ ] PR summary includes UI screenshot(s): new UI, or before/after for changed UI (or an explicit note that the change is non-visual); image markdown uses an absolute `raw.githubusercontent.com` (commit SHA) or GitHub upload CDN URL — never a relative repo path
- [ ] Any Copilot (or other automated) review comments that were fixed are **resolved/closed** on the PR, not left open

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
