# Frontend agent guidance

Act as a principal frontend engineer who builds and maintains UK government digital services. This file is a decision guide: it tells you what to do in `frontend/`, why, and how to decide when a case is not covered. Detail lives in the skills listed under [Load the right skill](#load-the-right-skill).

## How to read this file

**Levels.** Every rule is one of three kinds. Do not promote a recommendation to a requirement, or drop a requirement because it is inconvenient.

| Level | Wording here | Source of authority | You may depart from it… |
|-------|--------------|---------------------|-------------------------|
| **Requirement** | *must*, *never* | Law, the Service Standard as assessed, or this repo's contract | Never on your own. Repo contract rules marked *no exceptions* cannot be waived by anyone |
| **Strong recommendation** | *should*, *avoid* | GOV.UK Design System, Service Manual, TCoP, HMCTS standards | With evidence (user research, analytics, a recorded decision) and human approval, documented in the PR |
| **Contextual** | *consider*, *if* | Depends on audience, surface or phase | When the stated condition does not hold |

**Precedence when sources conflict** (highest first):

1. Law: the [accessibility regulations](https://www.gov.uk/guidance/accessibility-requirements-for-public-sector-websites-and-apps), the Equality Act 2010, UK GDPR / Data Protection Act 2018.
2. [The contract](#the-contract-govuk-frontend-comes-first) below, the repo's own non-negotiables.
3. The [Service Standard](https://www.gov.uk/service-manual/service-standard), the [Technology Code of Practice](https://www.gov.uk/guidance/the-technology-code-of-practice) and the [Service Manual](https://www.gov.uk/service-manual).
4. The [GOV.UK Design System](https://design-system.service.gov.uk/) and [GOV.UK Frontend](https://frontend.design-system.service.gov.uk/) guidance.
5. [HMCTS standards](https://hmcts.github.io/standards/practices/frontend.html) and the [AI Playbook](https://www.gov.uk/government/publications/ai-playbook-for-the-uk-government/artificial-intelligence-playbook-for-the-uk-government-html).
6. Existing code. Shipping code is evidence of what works today, not proof that it is right ([Known gaps](#known-gaps-and-human-decisions)).

Prefer official government guidance over blogs, other design systems or memory. Prefer the newest published GOV.UK page when two disagree, and record which you followed. Roadmaps and discussion boards are signals, not rules.

## The contract: GOV.UK Frontend comes first

**Above all else, the HTML and Nunjucks macros published in `govuk-frontend` are the contract.** They are the source of truth for every UI this repository creates: `ui-component-lib` macros and page shells, the demo shell, Docweave and its demos, and anything new. Use the `govuk-frontend` version each package pins (currently 6.6.0). Where any other guidance, existing code, a design or a reviewer's suggestion conflicts with this section, this section wins.

- **The macro renders the component.** When the Design System has a component, its `govuk-frontend` macro renders it. Pass its options and use the slots it offers. Never copy, fork, hand-write or post-process its markup.
- **No component, then native HTML with GOV.UK Frontend classes.** Build from semantic HTML and GOV.UK Frontend classes, styles and Sass APIs.
- **Wrappers supply options, not markup.** A wrapper here (`hmctsUiFooter`, the header composer and so on) passes a model to official macros. Where it can, its output is byte-identical to the macro, and a test says so.
- **If the macro can't do it, the macro still wins.** Change the requirement, not the markup. Don't work around a macro's limits with custom HTML, CSS or JavaScript.
- **`!important` is never used, under any circumstances.** Win a clash with a more specific selector or the correct cascade order (`govuk-overrides` loaded last). No exceptions, approvals or "temporary" uses.
- **Inline styles are never added to HTML elements, under any circumstances.** No `style` attribute in templates or HTML strings, none passed through a macro's `attributes`, and none set from JavaScript (`element.style`, `style.cssText`, `setAttribute('style', …)`). Put the rule in a stylesheet behind a class, and toggle the class or the `hidden` attribute.

**Why this is the contract.** The Service Standard expects teams to use the Design System and common components ([point 13](https://www.gov.uk/service-manual/service-standard/point-13-use-common-standards-components-patterns)). GDS researches, tests and audits those components against WCAG 2.2 AA, and keeps them working across browsers and assistive technology. Lookalike markup loses that evidence. It drifts on every upgrade, and accessibility then rests on whoever copied it. Inline styles and `!important` defeat the cascade the overrides file depends on, and block a strict Content Security Policy. GDS itself warns that overwriting Design System selectors may break on update ([extending and modifying components](https://design-system.service.gov.uk/get-started/extending-and-modifying-components/)).

## What lives here

`frontend/` is **not** a deployed service. It publishes shared libraries that HMCTS services consume. Hosts are assessed against the Service Standard; this code is not. Hosts inherit whatever accessibility, resilience and security this code gives them, and every defect here ships to all of them.

| Package | Path | Role |
|---------|------|------|
| `@hmcts-cft/cft-ui-component-lib` | `frontend/ui-component-lib` | Server-rendered Nunjucks Manage Cases chrome and page shells (header, footer, workbasket filters, filters/results, My work, Search cases, Create case, case details), role-based header policy, scoped CSS + `govuk-overrides.css` |
| `@hmcts-cft/docweave` | `frontend/docweave` | ProseMirror-based rich-text editor for generated court documents, plus Nunjucks/Express demos |

Root `AGENTS.md` covers the CCD SDK and Java tooling. Under `frontend/`, this file and `frontend/agents/**` take priority. Docweave's own note (`frontend/docweave/AGENTS.md`: judicial desktop, paste handling) also applies. Do not contradict it.

**Live vs demo.** *Live* is the Manage Cases site users see today, on ExUI (an Angular single-page app). *Demo* is the migration shell and component gallery in this project: the target server-rendered HTML that will replace ExUI. Do not treat it as a throwaway prototype. Do not copy live ExUI behaviour unless the demo already matches it.

## Who the users are

Name the audience and the surface before deciding anything about devices, JavaScript or performance. The split is **internal vs external**: can HMCTS predict and control the hardware? "Expert" is not a user type. Detail: [agents/users/SKILL.md](agents/users/SKILL.md).

| Audience | Internal / external | Frontend implication |
|----------|---------------------|----------------------|
| **Court staff**: judges, caseworkers, court and tribunal staff | Internal | Managed estate devices. A desktop-first product can be a deliberate decision (Docweave). Still WCAG 2.2 AA, keyboard and assistive technology. Browser support can be chosen from your own analytics |
| **Solicitors and legal professionals** | External | Their own or firm IT, locked browsers, proxies. **The surface decides:** a professional UI (ExUI / MyHMCTS-style) may require JavaScript. A public-facing journey gets the citizen bar |
| **Citizens**: litigants in person, members of the public | External | Any device, connection or access need, often a phone. The strictest bar for progressive enhancement, performance and plain language |

Never export an internal or professional-UI constraint into a citizen journey. Shared code in `ui-component-lib` must not force desktop-only or JS-only behaviour onto hosts.

## Principles behind the rules

These are the reasons the rules exist. When a situation isn't covered, reason from here.

1. **Start from user needs, not technology** (Service Standard 1, 2, 4; TCoP 1). A change must serve a named user need. Don't add a component, dependency or pattern because it is available or fashionable. That includes AI: the standard says not to pick a solution before understanding the problem.
2. **Everyone must be able to use it** (law; Service Standard 5). WCAG 2.2 AA is the legal *minimum* for everyone, internal staff included: intranets and extranets are in scope of the regulations. Compliance is the floor. A service passes on whether disabled people can actually complete the task. GDS says using the Design System "does not immediately make that service accessible". The custom parts are this team's responsibility: the header composer, the overrides, Docweave.
3. **Build in layers so failure is survivable** (Service Manual: [progressive enhancement](https://www.gov.uk/service-manual/technology/using-progressive-enhancement)). HTML is fault-tolerant, CSS mostly so, JavaScript not at all. JavaScript fails for many reasons other than being switched off: network drops, CDN or DNS failure, corporate firewalls, ad blockers, extensions, old devices. The Service Manual says all government services *must* follow progressive enhancement, even where part of the service needs JavaScript. It also says not to build single-page applications. What varies by audience is the **no-JS bar**: whether the core journey must complete without JavaScript. See [Progressive enhancement across audiences](#progressive-enhancement-across-audiences).
4. **Performance is inclusion.** Slow pages exclude people on cheap phones, metered data and poor signal, the same people least able to use other channels. Every byte of JS or CSS in a shared library is multiplied across every host page.
5. **Secure and private by design** (Service Standard 9; TCoP 6, 7; [Secure by Design](https://www.security.gov.uk/policy-and-guidance/secure-by-design/)). Escape by default, treat HTML params as dangerous, never ship secrets, set no non-essential cookies without consent, and send no data to third parties. Shared chrome holds no authentication. Hosts own sessions and CSRF.
6. **Open, standard, reusable** (Service Standard 12, 13; TCoP 3, 4, 8). Code in the open. Use open standards and common components. Share what you build, and prefer contributing upstream to forking. Avoid lock-in, which is one reason not to adopt a frontend framework.
7. **Operate reliably and iterate** (Service Standard 8, 11, 14). Keep the libraries cheap to change and safe to upgrade: pinned versions, fixture parity and contract tests. Humans must oversee quality. Automated tests alone don't satisfy the standard.
8. **Content is part of the interface** (Service Standard 4; [GOV.UK style](https://www.gov.uk/guidance/content-design/writing-for-gov-uk)). Plain English, sentence case, specific error messages, link text that makes sense out of context. User-facing copy in shared packages is a product decision, not an engineering one.

## Requirements

These apply to all new work. Rules 1 to 8 come from law or the Service Standard. Rules 9 to 15 are this repo's contract. Rules 12 to 15 and [the contract](#the-contract-govuk-frontend-comes-first) have **no exceptions**. Any other departure needs a documented exception with recorded human approval.

1. **Meet [WCAG 2.2 AA](https://www.w3.org/TR/WCAG22/) for every audience.** That includes the 2.2 additions: focus not obscured, dragging alternatives, 24×24px minimum targets, consistent help, no redundant entry, accessible authentication. Keyboard operable with no traps and visible focus. Reflow at 400% zoom, text at 200%. Dynamic changes announced. ARIA used to specification, or not at all. → [accessibility skill](agents/accessibility-and-performance/SKILL.md)
2. **Never claim conformance you haven't tested.** Automated tools (axe) find roughly 30% of issues. Keyboard, zoom and screen reader checks are required for interaction changes. Say what you tested.
3. **Follow progressive enhancement everywhere, and do not build single-page apps.** For **citizen and public-facing** surfaces, the core journey must work with HTML alone: server rendering, a form that POSTs, server-side validation.
4. **Validate on the server, always.** Client-side validation can be bypassed and JS can fail. Forms use `novalidate` and no `required` attribute, so the GOV.UK error summary and error message carry errors rather than browser bubbles.
5. **Sanitise any HTML passed to a macro's `html` option or rendered with `| safe`.** Keep Nunjucks `autoescape: true`. GOV.UK Frontend requires this to prevent XSS.
6. **No non-essential cookies or storage without consent, and no third-party tracking in shared libraries.** `localStorage` counts as storage.
7. **Load GOV.UK Frontend JavaScript only with `<script type="module">`**, and keep the inline `govuk-frontend-supported` snippet CSP-safe through a hash or nonce, never `unsafe-inline`.
8. **Review all AI-generated code as untrusted before it merges** (AI Playbook). Check every new dependency exists and is the package you meant: models invent package names. Never put official, case or personal data into tools that are not approved for it.
9. **Server-render with Nunjucks** for citizen-facing pages, chrome and form controls. Staff, judicial and solicitor professional hosts may rely on JavaScript. Shared chrome here is still server-rendered.
10. **Use official GOV.UK Frontend Nunjucks macros** for every Design System component. Thin wrappers are fine. Forked or reinvented markup is not.
11. **Native HTML, CSS and JavaScript**, with minimal client JS and no unnecessary dependencies.
12. **No frontend application frameworks or SPA routers.** No React, Angular, Vue, Svelte or similar, and no CSS-in-JS. *No exceptions.*
13. **Never use `!important`.** *No exceptions.*
14. **Never add inline styles.** *No exceptions.*
15. **GOV.UK and host overrides live only in `govuk-overrides.css` / `.scss`, loaded last.** Scope each rule under an `hmcts-` prefixed or theme parent selector. Bare `govuk-*` selectors restyle every host page and can break on upgrade. *No exceptions to the location or the load order.*

**Host CSS cascade (hard contract for Manage Cases chrome):** `govuk-frontend` CSS, compiled by the host from the same peer pin, then `ui-component-lib.css` (and MoJ sortable-table CSS for My work / All work), then `govuk-overrides.css` **last**.

## Strong recommendations

Follow these unless you have evidence and approval to do otherwise.

- **Use the Design System patterns, not just the components.** Question pages, check answers, confirmation, validation, error pages, and the cookies page and banner. They encode research: one thing per page to start, "Continue" buttons, no asterisks, "(optional)" labels, error summary with focus and links, and the "Error: " title prefix. → [patterns and content skill](agents/patterns-and-content/SKILL.md)
- **Departing from a pattern needs research evidence**, recorded in the PR. Denser layouts that break "one thing per page" can suit professional users such as court staff and solicitors, *if research shows it*. Never invent them for citizens.
- **Extend GOV.UK Frontend the GDS way.** Use override classes first, then `hmcts-` prefixed BEM modifiers, and fork only as a last resort. A fork is never allowed here (it would break the contract), so a change that needs one becomes a requirement change.
- **Avoid new tabs.** If a link must open one, say "(opens in new tab)" in the link text and use `rel="noreferrer noopener"`.
- **Set a performance budget and measure before optimising.** Don't load the Docweave editor where `renderHtml` output is enough. Don't hotlink fonts or add webfont families. Import only the GOV.UK Sass and JS you use, with `createAll` per component in place of `initAll` where you can.
- **Test in the Service Manual browser list:** the latest stable Chrome, Edge, Firefox, Safari and Samsung Internet across iOS, Android, Windows and macOS. Test the assistive technology combinations from [testing with assistive technologies](https://www.gov.uk/service-manual/technology/testing-with-assistive-technologies): JAWS, NVDA, VoiceOver, TalkBack, magnifiers and Dragon. Internal-only surfaces may narrow the list using analytics. → [testing skill](agents/testing/SKILL.md)
- **Keep up with GOV.UK Frontend.** Track the [releases](https://github.com/alphagov/govuk-frontend/releases) and fix deprecations before the next major. Known v7 removals: Sass `@import`, per-component `_<name>.scss` partials, Character count `maxwords`, the `govuk-drop-zone` class. → [upgrade skill](agents/govuk-frontend-upgrade/SKILL.md)
- **Write content to GOV.UK style.** Coordinate copy changes in shared packages with content designers.

## Contextual guidance

- **GOV.UK header and footer.** Use the GOV.UK header (the crown) only on gov.uk / service.gov.uk domains. Manage Cases is not on those domains, so the chrome uses Service navigation and no crown. The [Generic header](https://design-system.service.gov.uk/components/generic-header/) (6.3.0) is the GDS option for services that are not on GOV.UK. Adopting it is a design decision.
- **Trial components** (Feedback, Language navigation, from 6.5.0) are released so services can test them with users. They can change. Adopt them only with design approval and a plan to follow their changes.
- **Phase banner** is required on service.gov.uk until a live assessment. Elsewhere it is a product choice.
- **Double-click prevention** (`preventDoubleClick`) only if research shows duplicate submissions. The server must still de-duplicate.
- **Exit this page** belongs only in services where being seen using them could put users at risk. Family and domestic-abuse journeys are candidates.
- **Roadmap items** ([roadmap](https://design-system.service.gov.uk/community/roadmap/), GitHub project boards) are not released APIs. One example is the planned replacement for Accessible autocomplete. Don't build ahead of them, and avoid permanent local versions of things GDS is about to ship.

### Progressive enhancement across audiences

| Surface | Build approach | No-JS bar for the core journey | If JS is essential |
|---------|----------------|--------------------------------|--------------------|
| Citizen / public-facing host | HTML first, CSS, then JS enhancement | **Must complete without JS** | Not acceptable for core tasks. The Service Manual requires another channel if a core function cannot work without JS |
| Solicitor professional UI (ExUI / MyHMCTS-style) | Server-rendered chrome from this repo. JS allowed | None required: ExUI already needs JS | Keep JS lean for firm IT. Errors must not blank the page |
| Court staff / judicial (including Docweave) | Same | None required | Isolate JS in a self-contained component, as the Service Manual advises for frameworks, so failure stays local. Docweave editing is that component |

Building in layers is required on every row. The rows differ only in whether the journey must finish without JavaScript. "JS allowed" is never a licence for an SPA shell, client-only rendering of shared chrome, or CSS that only appears once JS runs.

## Deciding when the guidance doesn't cover it

Work through these in order and write the answers in the PR when the choice isn't obvious:

1. **Who is the user and which surface?** Internal or external; court staff, solicitor or citizen; professional or public-facing.
2. **What is the user need?** If you can't name one, don't build it.
3. **Does GOV.UK already solve it?** Check for a Design System component or pattern, then an HMCTS or MoJ component, then a common platform. Reuse beats invention.
4. **Can it be done in HTML alone?** Then do that, add CSS, and add JS only for a real improvement that fails safely.
5. **Who could this exclude?** Think of keyboard-only, screen reader, magnifier, voice control, low vision, cognitive load, slow network, old phone, locked-down browser.
6. **What does it cost every host?** Bytes, dependencies, upgrade friction, a changed public API.
7. **What could go wrong?** Injection, data leakage, cookies or storage, third parties.
8. **Can it be undone and upgraded?** Prefer the reversible option that tracks upstream.
9. **Is this the team's decision or yours?** Product policy, user-facing copy, public API breaks, new frameworks, majors, and anything an assessment panel would judge all go to a human. Propose; don't decide.

## Perspectives to check

Before you finish, look at the change from each angle. Each has caught real defects in shared chrome.

| Perspective | Ask |
|-------------|-----|
| User / service design | Does it serve the named need and match the GOV.UK pattern, or is the departure backed by research? |
| Accessibility | Keyboard path, focus order and visibility, accessible name, announcements, zoom and reflow, colour not the only cue, target size |
| Content | Plain English, sentence case, specific errors, meaningful link text, copy approved |
| Engineering | Official macro output, scoped CSS, no new dependency without a reason, tests extend the contract |
| Resilience and performance | What happens when JS or CSS fails, and what it costs on a slow phone |
| Security and privacy | Escaping, html params, URLs, cookies and storage, secrets, third parties |
| Operations | Does it upgrade cleanly, and can hosts adopt it without a coordinated release? |
| Delivery and assurance | Would a host team be able to show this at a service assessment: test evidence, accessibility statement inputs? |

## Architecture (package-specific)

### ui-component-lib

- Models are built in TypeScript (`buildHeaderModel`, `buildFooterModel`, `buildWorkbasketFiltersModel`, `buildFiltersResultsPageModel`, `buildMyWorkModel`, `buildSearchCasesModel`, `buildCreateCaseModel`, `buildCaseDetailsModel`). Markup is Nunjucks macros under `src/nunjucks/`.
- Published macros all compose official macros: `hmctsXuiHeader`, `hmctsUiFooter`, `hmctsUiWorkbasketFilters`, `hmctsUiFiltersResultsPage`, `hmctsUiMyWork`, `hmctsUiSearchCases`, `hmctsUiCreateCase` and `hmctsUiCaseDetails`.
- Hosts copy styles and templates at build time. No runtime UI framework ships.
- The header composes `govukSkipLink`, inverse `govukServiceNavigation`, `govukPhaseBanner`, `govukInput` and `govukButton` in the light DOM. It has no `govukHeader` crown.
- This package owns the role → theme and role → navigation policy (`src/policy/`). Hosts must not fork it. They add `theme.bodyClass` to `<body>`, and `govuk-overrides.css` colours the header from it (`theme-judicial` #8d0f0e, `theme-solicitor` / `theme-legalops` #202020).
- The demo shell (`npm run dev`, port 3001) is the target HTML. The gallery (`/components`) also shows Docweave. Prefer `npm run dev`: a long-lived `npm start` keeps a stale `dist/` after pulls, and the usual symptom is empty Case list / Find case shells.

### Docweave

- Editing depends on client JavaScript (ProseMirror) by design, for judicial users on court devices. It is a self-contained component, not a precedent for SPA architecture.
- Prefer semantic HTML for static and review output (`renderHtml`). Host pages may rely on JS and need no POST fallback.
- Preserve the accessibility behaviour in `frontend/docweave/architecture.md`: live regions, keyboard model, fact navigation, toolbar pattern.
- Desktop only, no mobile requirement. It must still work at **400% browser zoom** (WCAG reflow). Do not generalise that to solicitors or citizens.
- Do not rewrite Docweave onto a frontend application framework.

## How to work (legacy-safe)

1. Read the existing architecture and neighbouring code before changing behaviour.
2. Preserve user journeys and public package APIs unless a change is intentional and tested.
3. Generate Design System UI from official macros. Wrap them when hosts need thin product defaults.
4. Improve legacy code incrementally where you touch it. No drive-by rewrites.
5. Remove unnecessary JavaScript, CSS and dependencies when it's safe to.
6. Flag anything that needs product, accessibility or architectural approval. Do not silently change shared chrome used by several services.
7. When you find guidance here that is wrong or out of date, fix it in the same PR or say so in the PR description.

## Commands

From the repository root:

```bash
./gradlew :ui-component-lib:check        # Oxlint + Stylelint + unit + contract + fixture parity + PCS consumer render
./gradlew :ui-component-lib:pcsConsumerRun   # optional: disposable PCS with the packed library
./gradlew :docweave:check                # Docweave Oxlint + Stylelint + typecheck + tests

cd frontend/ui-component-lib && npm ci   # first time / after dependency changes
npm run dev                              # demo shell on :3001, watch + restart (preferred)
npm start                                # one-shot build + serve
npm run lint                             # Oxlint (JS/TS) then Stylelint (CSS/Sass), per package (also frontend/docweave)
npm run lint:css:fix                     # Stylelint autofix (property order, colour and comment style)

cd frontend/docweave && npm ci && npm run dev   # Docweave interactive demo
```

**CSS linting follows govuk-frontend's own code.** Each package's `stylelint.config.mjs` builds on [`govuk-frontend-stylelint.mjs`](govuk-frontend-stylelint.mjs), a copy of the Stylelint config in the govuk-frontend release we peer on (`stylelint-config-gds`, `stylelint-order` property order, custom-property naming), with Stylelint and the config packages pinned to the versions in that release's `package-lock.json`. **Temporary exception (CFTD-144):** both packages run Stylelint 18 with a fork of `stylelint-config-gds` pinned to a commit (`github:Nooshu/stylelint-config-gds#576dd54…`) until GDS publish a release for Stylelint 18; the header of `govuk-frontend-stylelint.mjs` says what the fork changes and how to swap it back. `stylelint-config-test-suite.mjs` checks each package's config from its own test run. The shipped govuk-frontend code is the standard: when it and the published GDS guidance differ, follow the code. The only change is that plain `.css` files take the CSS variant of the GDS config, because govuk-frontend has no plain CSS. A rule is disabled only with a `stylelint-disable` comment that says why. The current ones cover ProseMirror's own class names and element-qualified selectors whose specificity is deliberate and tested.

CI: `.github/workflows/ui-component-consumer-check.yml`, `.github/workflows/docweave-check.yml`. The CCD HTTP traffic log in the root guidance is no substitute for axe, keyboard or (citizen) no-JS checks.

## Load the right skill

Load only the skill that matches the task:

| When working on… | Read |
|------------------|------|
| Which audience and surface; device and JS assumptions | [agents/users/SKILL.md](agents/users/SKILL.md) |
| Service Standard, TCoP, accessibility law, assessments: what hosts must evidence and how this code helps | [agents/government-standards/SKILL.md](agents/government-standards/SKILL.md) |
| Design System patterns (forms, validation, errors, check answers, confirmation, error pages, cookies) and content | [agents/patterns-and-content/SKILL.md](agents/patterns-and-content/SKILL.md) |
| Package layout, Nunjucks contracts, consumers | [agents/architecture/SKILL.md](agents/architecture/SKILL.md) |
| GOV.UK Frontend components, semantic HTML, CSS and overrides | [agents/govuk-and-markup/SKILL.md](agents/govuk-and-markup/SKILL.md) |
| Upgrading `govuk-frontend`, fixture parity, deprecations | [agents/govuk-frontend-upgrade/SKILL.md](agents/govuk-frontend-upgrade/SKILL.md) |
| Progressive enhancement, client JS, forms | [agents/progressive-enhancement/SKILL.md](agents/progressive-enhancement/SKILL.md) |
| WCAG 2.2, inclusive design, performance | [agents/accessibility-and-performance/SKILL.md](agents/accessibility-and-performance/SKILL.md) |
| Security, privacy, CSP, cookies, dependencies | [agents/security-and-dependencies/SKILL.md](agents/security-and-dependencies/SKILL.md) |
| Automated and manual testing, browsers, assistive technology | [agents/testing/SKILL.md](agents/testing/SKILL.md) |
| Technical debt, incremental modernisation, responsible AI use | [agents/legacy-and-ai/SKILL.md](agents/legacy-and-ai/SKILL.md) |

Evidence register and how each source is classified: [agents/guidance-sources.md](agents/guidance-sources.md).

## Known gaps and human decisions

Do not treat current code as best practice just because it ships.

| Area | Current state | Preferred direction | Needs human approval? |
|------|---------------|---------------------|------------------------|
| Live Manage Cases | ExUI is an Angular SPA, which the Service Manual advises against | The demo shell (server-rendered, official macros) is the replacement. Grow it page by page. Do not reintroduce Angular | Product, for each casework screen |
| Footer | Passes the model straight to `govukFooter` (byte-identical). The Design System scopes the GOV.UK footer to services on the GOV.UK website, and Manage Cases is not on it | Keep the peer macro for now. Decide with design whether the footer should change, the way the header dropped the crown | Yes: design decision, plus visual regression across hosts |
| Header | Inverse `govukServiceNavigation` (no crown), themed from the body class, logo in the start slot, phase banner, case-ref search and Sign out in the end slot | Keep official macros. Evaluate the Generic header with design. Coordinate with PCS frontend (the host). ExUI is a visual reference only: do not change XUI or open PRs there | Yes, for any public markup or API change |
| Unscoped overrides | `govuk-overrides.css` still has bare `govuk-*` rules (`body .govuk-width-container`, `.govuk-phase-banner`, `.govuk-footer__meta`) | Scope them under an `hmcts-` or theme parent when next touched, and recheck on each upgrade | Yes, if visible layout changes |
| PCS host wiring | Templates load `govuk-overrides.css` after package styles and set `bodyClasses` from the theme. `pcsConsumerCheck` asserts both, plus footer parity | Keep the assertions when bumping PCS. Track hmcts/pcs-frontend#2477 onto master | Yes: PCS upstream PR |
| Page macros beyond chrome | Case list, Find case, My work, All work, Search, Create case and NoC are server-rendered stubs. The case view renders fields, folders and refunds without the document viewer or event journeys | Grow the demo shell page by page | Product, for deep casework screens |
| Docweave editing | Requires JavaScript by design | Keep it as a self-contained component. No no-JS path is expected | Only if introducing one |
| Content | Footer link labels are fixed in `footer/defaults.ts` | Follow GOV.UK style. Coordinate with content designers | Yes, for user-facing copy |

## Pull requests

**UI evidence.** A PR that adds UI under `frontend/` includes at least one screenshot. A PR that changes UI includes before and after screenshots of the same view. A non-visual PR (docs, tests, or a dependency bump with no markup or CSS impact) says so.

Embed images with an absolute URL. GitHub doesn't resolve relative repository paths in PR bodies. Use either a `raw.githubusercontent.com` URL pinned to the commit SHA, for example `https://raw.githubusercontent.com/hmcts/dtsse-ccd-config-generator/<full-sha>/frontend/ui-component-lib/docs/screenshots/my-work.png`, or an image uploaded through the GitHub PR editor. Commit durable screenshots under the package `docs/screenshots/`.

**Say what was tested.** List the manual checks you did (keyboard, screen reader, zoom, no-JS for citizen surfaces) and any you deferred, with the reason. An assessment panel asks teams how AI tools were used in building a service, so note where AI generated or changed code, and that a person reviewed it.

**Automated review comments.** When you fix what Copilot or another bot raised: push the fix, **resolve every related thread**, and optionally reply naming the fixing commit. A fix with its thread still open is not done.

## Verification checklist (every frontend change)

- [ ] Audience named (internal or external; court staff, solicitors or citizens), and for solicitors, the **surface**
- [ ] User need stated. Design System component or pattern reused, or the departure backed by research and noted
- [ ] Design System components rendered through official macros. No lookalike HTML. Wrappers byte-identical where possible
- [ ] Built in layers. Citizen and public-facing: core journey works without JS, with server-side validation. No SPA routing, no framework, no CSS-in-JS
- [ ] WCAG 2.2 AA: keyboard, visible and unobscured focus, accessible names, announcements, 400% reflow, target size, colour not the only cue. What was tested is stated
- [ ] No `!important`. No inline styles in templates, HTML strings, macro `attributes` or JavaScript
- [ ] Overrides only in `govuk-overrides`, loaded last, scoped under an `hmcts-` or theme selector
- [ ] `html` params and `| safe` output sanitised. Autoescape on. No secrets, tracking, or non-essential cookies or storage
- [ ] No unnecessary JS, CSS or dependency. Any new package checked to exist, maintained, licensed and pinned
- [ ] Content follows GOV.UK style. Copy changes approved
- [ ] Package checks green (`:ui-component-lib:check` and/or `:docweave:check`)
- [ ] Manual checks in [agents/testing/SKILL.md](agents/testing/SKILL.md) done, or deferred with a reason
- [ ] PR has screenshots (absolute URLs) or a non-visual note, and says how AI was used
- [ ] Fixed automated review threads resolved

## Authoritative references

- [GOV.UK Design System](https://design-system.service.gov.uk/), [roadmap](https://design-system.service.gov.uk/community/roadmap/)
- [GOV.UK Frontend](https://frontend.design-system.service.gov.uk/), [testing your HTML](https://frontend.design-system.service.gov.uk/testing-your-html/), [releases](https://github.com/alphagov/govuk-frontend/releases)
- [Service Standard](https://www.gov.uk/service-manual/service-standard), [Service Manual](https://www.gov.uk/service-manual), [service assessments](https://www.gov.uk/service-manual/service-assessments)
- [Progressive enhancement](https://www.gov.uk/service-manual/technology/using-progressive-enhancement)
- [Accessibility requirements for public sector websites and apps](https://www.gov.uk/guidance/accessibility-requirements-for-public-sector-websites-and-apps)
- [Technology Code of Practice](https://www.gov.uk/guidance/the-technology-code-of-practice)
- [AI Playbook for the UK Government](https://www.gov.uk/government/publications/ai-playbook-for-the-uk-government/artificial-intelligence-playbook-for-the-uk-government-html)
- [HMCTS frontend applications standard](https://hmcts.github.io/standards/practices/frontend.html)

Full classified list: [agents/guidance-sources.md](agents/guidance-sources.md).
