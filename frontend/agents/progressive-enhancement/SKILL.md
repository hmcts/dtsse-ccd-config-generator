---
name: frontend-progressive-enhancement
description: >-
  Progressive enhancement, resilience, client-side JavaScript limits, and
  forms/validation patterns for HMCTS frontend packages. Use when adding JS
  behaviour, editor features, form controls, or citizen no-JS journeys.
---

# Progressive enhancement, client JavaScript, and forms

## Building in layers is mandatory everywhere. The no-JS bar is not.

The Service Manual says: "All government services must follow progressive enhancement, even if part of the service or a parent service needs JavaScript." It also says "Do not build your service as a single-page application." So every surface this repo produces is built in layers: HTML that works, then CSS, then JS that enhances. Shared chrome is server-rendered and complete without JavaScript.

What varies by audience is the **no-JS bar**: whether the *core journey* must complete without JavaScript.

- When a core function truly cannot work without JS, the Service Manual requires another way to get the service done (phone, in person). For citizens that is a last resort, not a design choice.
- When a framework or heavy JS is justified, use it "only for parts of the user interface that cannot be built using HTML and CSS alone", as separate components, so a failure stays local. Docweave's editor is that kind of component. It is not a template for whole pages.
- JS fails for reasons other than being switched off: network errors, CDN or DNS outages, firewalls, ad blockers, extensions, browser bugs and old devices. "JS is allowed" means JS may be *required* for a feature. It never means a JS error may blank the page.

## Where the no-JS core-journey bar applies

For **citizen-facing and public-facing** journeys, the core journey must complete with HTML alone:

1. Make it work with HTML: server-rendered pages, forms that POST, server-side validation.
2. Enhance with CSS.
3. Enhance with JavaScript only where needed, failing safely back to step 1.

**No no-JS expectation** for:

- Staff and judges on managed devices (including Docweave hosts).
- Solicitors in the **professional UI** (ExUI / MyHMCTS-style) — ExUI already requires JavaScript.

When solicitors use a **public-facing / citizen** journey, apply the citizen bar above. Accessibility regulations still apply to everyone; they do **not** require professional or internal products to work without JavaScript. Do not invent no-JS fallbacks for Docweave, staff-only surfaces, or ExUI.

**Do not** build single-page applications, for any audience. The Service Manual gives no exception: SPAs hide context changes from assistive technology users, lose focus between views, break back and forward, and can't recover from network errors. Live ExUI is an SPA. That is legacy, which the demo shell is replacing, not a pattern to copy.

**Do not** introduce React, Angular, Vue, Svelte, or similar frameworks into these packages.

## How this repository applies the baseline

### ui-component-lib — HTML-first chrome

- Footer and header markup are complete in the HTML response and need no package JavaScript for links, search, or the phase banner to work.
- The header composes official GOV.UK Frontend Nunjucks macros in the light DOM — do not “fix” it with a SPA. Hosts must load `govuk-frontend` CSS (and `govuk-overrides.css` last). See also [testing/SKILL.md](../testing/SKILL.md).

### Docweave — JavaScript by design (internal)

Docweave hosts are **judge-only** pages on court devices. **No no-JS path is required.**

| Layer | Without JS | With JS |
|-------|------------|---------|
| Production host pages / form controls | No no-JS path required | Host UI and editor may rely on JavaScript |
| Court-order **playground** demo | Not a citizen HTML-fallback example | Order generation and reconciliation run in `examples/court-order/main.ts` |
| Document editing surface | Not editable interactively | ProseMirror editor |
| Review / persistence | `renderHtml` / `renderText` / snapshot APIs on server | Live reconciliation in the browser |

Treat the editor as a scoped complex authoring surface, not a licence for SPA architecture on citizen journeys. Keep generating review HTML through server-side APIs where useful (`renderHtml`), without requiring a plain-HTML POST path for hosts.

Audience: **court staff** (judicial desktop) per `frontend/docweave/AGENTS.md` and [users/SKILL.md](../users/SKILL.md). Still design keyboard and AT support; do not equate “desktop only” with “mouse only”.

## Client-side JavaScript rules

**Allowed**

- GOV.UK Frontend component initialisers on host pages when progressive enhancement requires them (especially citizen hosts).
- Docweave’s existing ProseMirror stack and small utilities (`announcer.ts`, toolbar, keymap).
- Feature detection; on citizen surfaces, fail closed to HTML behaviour.

**Forbidden without explicit human approval**

- New SPA routers or client-side page navigation.
- New large UI libraries or frameworks.
- Making **citizen / public-facing** form submission depend solely on `fetch` with no HTML action. (Does not apply to Docweave hosts, staff-only surfaces, or solicitor professional UIs such as ExUI.)
- CSS-in-JS as the only way styles appear.

**GOV.UK Frontend JavaScript initialisation**

- Load it only with `<script type="module">`, which keeps older browsers (grade X) on the HTML and CSS experience.
- Keep the page template's inline snippet that adds `js-enabled` and `govuk-frontend-supported` to `<body>`. Component CSS for enhanced states depends on it. It needs a CSP hash or nonce (see [security-and-dependencies/SKILL.md](../security-and-dependencies/SKILL.md)).
- Prefer `createAll(Component, config, $scope)` for the components a page uses. Pass `onError` or check the console. Initialisation errors are logged, not thrown.
- Configuration through `data-*` attributes on the `data-module` element takes precedence over JS config.

**Dependency posture:** every new npm dependency must justify user benefit against download cost, supply-chain risk, and maintenance. Prefer deleting code to wrapping it.

## Forms, validation, and error handling

### Approved examples

- Docweave demo controls: `examples/court-order/views/partials/order-controls.njk` — GOV.UK date input, checkboxes, inputs, radios.
- Snapshot field pattern: editor can bind to a hidden form field (`architecture.md`) when a host chooses to persist via form POST.

### Preferred production pattern (**citizen / public-facing** hosts)

1. Native `<form method="post">` with server-side validation.
2. Re-render with [error summary](https://design-system.service.gov.uk/components/error-summary/) and per-field errors.
3. Associate errors with inputs (`aria-describedby`); move focus to the summary on error.

### Docweave / staff-only hosts

- A JS-driven editor and playground for judicial users is by design.
- Production Docweave hosts do **not** need a real POST + no-JS submission path.
- `examples/court-order/views/index.njk` uses `<form id="order-form" novalidate>` as a client-driven playground — fine for that audience; **do not copy** that shape into citizen transactional services.

## Resilience checks

Before merging JS that users depend on:

- **Citizen journeys only:** disable JavaScript and confirm core tasks still work.
- Confirm a thrown error in one module cannot blank the entire page.
- Confirm Tab order escapes the Docweave surface (see architecture: refused indents must not trap focus).

## References

- [Building a robust frontend using progressive enhancement](https://www.gov.uk/service-manual/technology/using-progressive-enhancement)
- [GOV.UK error summary](https://design-system.service.gov.uk/components/error-summary/)
- `frontend/docweave/architecture.md` — editor keyboard and live region behaviour
