# UI Component Library

`@hmcts-cft/cft-ui-component-lib` provides shared HMCTS header, footer, and
workbasket Filters components as server-rendered Nunjucks macros. They compose
official [GOV.UK Frontend](https://frontend.design-system.service.gov.uk/)
macros (`govuk-frontend@6.6.0` peer dependency).

For everything the Manage Cases case view is made of, and what is still to be recreated here, see the
[Manage Cases case view inventory](../../docs/manage-cases-case-view-inventory.md).

## Install

Configure the HMCTS Azure Artifacts npm feed:

```ini
@hmcts-cft:registry=https://pkgs.dev.azure.com/hmcts/Artifacts/_packaging/hmcts-lib/npm/registry/
```

```bash
npm install @hmcts-cft/cft-ui-component-lib
```

## Setup

### 1. Copy assets at build time

Copy the package styles and nunjucks templates into your application's public
and views directories. The source files are at:

- `node_modules/@hmcts-cft/cft-ui-component-lib/src/styles`
- `node_modules/@hmcts-cft/cft-ui-component-lib/src/nunjucks`

For example, with CopyWebpackPlugin:

```js
const packageJson = require.resolve('@hmcts-cft/cft-ui-component-lib/package.json');
const root = path.dirname(packageJson);

new CopyWebpackPlugin({
  patterns: [
    { from: path.resolve(root, 'src', 'styles'), to: 'assets/ui-component-lib' },
    { from: path.resolve(root, 'src', 'nunjucks'), to: '../views/ui-component-lib' },
  ],
});
```

Hosts may instead serve the styles directory from
`require.resolve('@hmcts-cft/cft-ui-component-lib/styles/ui-component-lib.css')`.

### 2. Configure Nunjucks and GOV.UK Frontend CSS

Add both this package’s Nunjucks root and `govuk-frontend/dist` to the Nunjucks
search path so `govuk/components/...` macros resolve. Load GOV.UK Frontend CSS
in the host, then load package overrides **last**:

```njk
<link rel="stylesheet" href="/assets/govuk/govuk-frontend.min.css">
<link rel="stylesheet" href="/assets/ui-component-lib/ui-component-lib.css">
<link rel="stylesheet" href="/assets/ui-component-lib/govuk-overrides.css">
```

### 3. Build the models

```ts
import {
  buildHeaderModel,
  buildFooterModel,
  buildWorkbasketFiltersModel,
  buildFiltersResultsPageModel,
  buildMyWorkModel,
  buildSearchCasesModel,
  buildCreateCaseModel,
} from '@hmcts-cft/cft-ui-component-lib';

const headerModel = buildHeaderModel({
  // Absolute XUI origin, or an explicit site-relative root such as '/'.
  baseUrl: process.env.XUI_BASE_URL || '/',
  environment: process.env.NODE_ENV === 'production' ? 'prod' : 'aat',
  feedbackUrl: process.env.FEEDBACK_URL, // optional; defaults to /feedback
  user: { roles: ['caseworker-civil'] },
});

const footerModel = buildFooterModel();
const filtersModel = buildWorkbasketFiltersModel();
const caseListPage = buildFiltersResultsPageModel({
  heading: 'Case list',
  filters: filtersModel,
  notificationBanner: {
    titleText: 'No cases found',
    text: 'Try using different filters.',
  },
});
const myWorkModel = buildMyWorkModel();
const searchCasesModel = buildSearchCasesModel();
const createCaseModel = buildCreateCaseModel({
  jurisdictionValue: 'DIVORCE',
});
```

### 4. Render in templates

```njk
{% from "ui-component-lib/manage-cases-header/macro.njk" import hmctsManageCasesHeader %}
{% from "ui-component-lib/footer/macro.njk" import hmctsUiFooter %}
{% from "ui-component-lib/filters-results-page/macro.njk" import hmctsUiFiltersResultsPage %}
{% from "ui-component-lib/my-work/macro.njk" import hmctsUiMyWork %}
{% from "ui-component-lib/search-cases/macro.njk" import hmctsUiSearchCases %}
{% from "ui-component-lib/create-case/macro.njk" import hmctsUiCreateCase %}

{{ hmctsManageCasesHeader(headerModel) }}
{{ hmctsUiMyWork(myWorkModel) }}
{{ hmctsUiFiltersResultsPage(caseListPage) }}
{{ hmctsUiSearchCases(searchCasesModel) }}
{{ hmctsUiCreateCase(createCaseModel) }}
{{ hmctsUiFooter(footerModel) }}
```

## Header

`buildHeaderModel(context)` returns a model for `hmctsManageCasesHeader` (preferred)
or the legacy alias `hmctsXuiHeader`, which composes:

1. [`govukSkipLink`](https://design-system.service.gov.uk/components/skip-link/)
2. [`govukServiceNavigation`](https://design-system.service.gov.uk/components/service-navigation/) (inverse, recoloured per theme — **no** `govukHeader` crown). Theme logo in the start slot; role-filtered nav links; Sign out and 16-digit case reference search (`govukInput` + `govukButton`) in the inline end slot
3. [`govukPhaseBanner`](https://design-system.service.gov.uk/components/phase-banner/) (Beta + feedback link)

The package owns role-to-theme and role-to-nav-link policy. The theme sets the
service name, the logo and the body class that colours the header (see
[Header variants](#header-variants)). Hosts supply the
app base URL (absolute or site-relative), deployment environment, optional
feedback URL, and user roles. Logout remains `/logout`. Hosts mark the active
nav item by setting `current: true` on a `HeaderNavItem` in `primaryNav` before
rendering (`aria-current="page"`). Layout chrome for the two-row ExUI arrangement
(service name / Sign out, then nav / search) lives in `govuk-overrides.css`
under `.hmcts-xui-header`. The same file widens `govuk-width-container` to the
live ExUI maximum page width (`max-width: 1920px`) so the demo and SSR hosts
match the Manage Cases desktop layout instead of the GOV.UK Frontend 960px
default. It does not copy ExUI's fixed minimum widths: the container, header
and footer stay fluid with GOV.UK Frontend's 15px/30px gutters, so pages reflow
at 320 CSS pixels (WCAG 2.2 1.4.10) instead of scrolling sideways. The empty `xui-header.css` export remains only while hosts still
resolve that path.

### `HeaderContext` input

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `baseUrl` | `string` | yes* | Preferred app root: absolute `http(s)` or site-relative path (`/`, `/manage-cases/`). Blank/omitted throws — pass `'/'` explicitly for a relative root |
| `xuiBaseUrl` | `string` | yes* | **Deprecated** alias for `baseUrl` (*one of `baseUrl` / `xuiBaseUrl` is required) |
| `environment` | `'prod' \| 'aat'` | no | Selects production or non-production navigation rules; omitted uses the legacy AAT overlay |
| `feedbackUrl` | `string` | no | Phase banner feedback link; defaults to `/feedback` |
| `user.roles` | `string[]` | yes | User roles, drives theme and menu filtering |

### Header variants

`buildHeaderModel` picks the theme from the user's roles. The first matching
row wins, mirroring ExUI's `themeConfigs`:

| Theme (`theme.key`) | Roles | Service name | Logo (`theme.logo`) | Body class (`theme.bodyClass`) | Header colour |
|---------------------|-------|--------------|---------------------|--------------------------------|---------------|
| `judicial` | `judge`, `judiciary` or `panelmember` | Judicial Case Manager | `judicial` (crest) | `theme-judicial` | `#8d0f0e` |
| `solicitor` | `pui-case-manager` | Manage Cases | `myhmcts` (MyHMCTS) | `theme-solicitor` | `#202020` |
| `legalops` | any other role | Manage Cases | `none` | `theme-legalops` | `#202020` |

The service name and logo come from the model, so the template holds no theme
content. The colour comes from CSS only: add `theme.bodyClass` to `<body>` and
`govuk-overrides.css` colours the header from it. A page with no theme class
gets `#202020`.

The host is PCS frontend. Its layouts extend GOV.UK Frontend's
`template.njk`, so they pass the class through `bodyClasses`
([hmcts/pcs-frontend#2477](https://github.com/hmcts/pcs-frontend/pull/2477)):

```njk
{% extends "govuk/template.njk" %}
{% set bodyClasses = headerModel.theme.bodyClass if headerModel and headerModel.theme %}

{% block header %}
  {{ hmctsXuiHeader(headerModel) }}
{% endblock %}
```

ExUI is the visual reference for the themes only; this package does not change
ExUI.

The judicial crest is served from `/assets/ui-component-lib/images/` (the
package `src/styles/images` directory, copied with the styles) and has empty
alt text, because the service name beside it names the service. In the demo,
`?theme=judicial`, `?theme=solicitor` or `?theme=legalops` on any page signs the
shell in with a role for that theme.

![Legal Ops header](docs/screenshots/header-legalops.png)

![Solicitor header](docs/screenshots/header-solicitor.png)

![Judicial header](docs/screenshots/header-judicial.png)

## Footer

`buildFooterModel()` returns options for GOV.UK Frontend’s
[`govukFooter`](https://design-system.service.gov.uk/components/footer/) macro
(shape matching the published **with only meta links** fixture:
`meta.items` plus `contentLicence: null`).

`hmctsUiFooter` passes that model straight to the official `govukFooter`
macro, as in the Design System's
[Footer with links](https://design-system.service.gov.uk/components/footer/)
example. It adds no markup of its own: the output is byte-identical to
`govukFooter` with the same options (asserted in `test/contract.test.mjs`).
Hosts must
resolve `govuk/components/...` on their Nunjucks search path and load GOV.UK
Frontend CSS (peer dependency `govuk-frontend@6.6.0`). Prefer compiling that
CSS from Sass (`@use "govuk-frontend/dist/govuk/index"` or
`@use "govuk-frontend"` with a bundler that resolves package exports) rather
than linking the release `govuk-frontend.min.css` — see the local demo SCSS
entry and the PCS consumer Webpack Sass build. Selective component imports
are a later host optimisation once you no longer need the full Design System
surface.

The support links are Accessibility, Terms and conditions, Cookies, Privacy,
Get help, then Site map (`/sitemap`). They open in the same tab, as in the
Design System example, and use its link text (“Privacy”, “Accessibility”,
“Cookies”, “Terms and conditions”). The Privacy link still points at
`/privacy-policy`. XUI serves all six pages; `/sitemap` arrived with
[EXUI-5193](https://github.com/hmcts/rpx-xui-webapp/pull/5483).

### Use in PCS frontend

PCS frontend takes the footer the same way as the header: it builds both models
per request, resolving their links against XUI (`xui.uri`), and renders both
package macros from the package's Nunjucks path. PCS has no `/sitemap` page of
its own, so the footer must get the XUI base URL, just as the header does.

```ts
import { buildFooterModel, buildHeaderModel } from '@hmcts-cft/cft-ui-component-lib';

const xuiBaseUri: string = config.get('xui.uri');
res.locals.headerModel = buildHeaderModel({ xuiBaseUrl: xuiBaseUri, user: { roles } });
res.locals.footerModel = buildFooterModel({ baseUrl: xuiBaseUri });
```

```njk
{% from "xui-header/macro.njk" import hmctsXuiHeader %}
{% from "footer/macro.njk" import hmctsUiFooter %}

{% block header %}{{ hmctsXuiHeader(headerModel) }}{% endblock %}
{% block footer %}{{ hmctsUiFooter(footerModel) }}{% endblock %}
```

`./gradlew :ui-component-lib:pcsConsumerCheck` builds both models this way,
renders PCS's real `stepsTemplate.njk`, and fails unless the footer is
byte-identical to `govukFooter`, every support link points at XUI, and none
opens a new tab.

### `FooterContext` input

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `baseUrl` | `string` | no | Optional app root (absolute or site-relative) used to resolve footer links |
| `xuiBaseUrl` | `string` | no | **Deprecated** alias for `baseUrl` |

![Standard footer](docs/screenshots/footer.png)

## Workbasket Filters

`buildWorkbasketFiltersModel(context)` returns a model for
`hmctsUiWorkbasketFilters`, which composes:

1. [`govukButton`](https://design-system.service.gov.uk/components/button/) — Hide filter / Show filter (secondary), Apply, Reset (secondary), Back to top
2. [`govukSelect`](https://design-system.service.gov.uk/components/select/) — Jurisdiction, Case type, State (and any host-supplied selects)
3. [`govukRadios`](https://design-system.service.gov.uk/components/radios/) — for example Application type (Sole / Joint)

The default field set mirrors the ExUI Case list workbasket shape. Hosts pass
`fields` to supply their own select/radios definitions. Labels use sentence case
(for example `Application type`, not `applicationType`). Layout chrome lives in
`govuk-overrides.css` under `.hmcts-ui-workbasket-filters`; load that stylesheet
last. Hide/show is progressive: the macro renders both toggle buttons with
`aria-controls` / `aria-expanded`; hosts (or the local demo) wire a small
script to toggle the panel `hidden` attribute.

### `WorkbasketFiltersContext` input

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `form.method` / `form.action` | `string` | no | Filter form method/action; defaults to `get` `/cases` |
| `heading` | `string` | no | Panel heading; defaults to `Filters` |
| `panelId` | `string` | no | Panel element id for `aria-controls`; defaults to `workbasket-filters` |
| `visible` | `boolean` | no | Initial panel visibility; defaults to `true` |
| `fields` | `WorkbasketFilterField[]` | no | Ordered select/radios fields; defaults to NFD-like sample fields |
| `hideButtonText` / `showButtonText` / `applyButtonText` / `resetButtonText` / `backToTopText` | `string` | no | Button label overrides |
| `showBackToTop` | `boolean` | no | When `false`, omits the Back to top control (Find case); defaults to `true` |
| `backToTopHref` | `string` | no | Back to top href; defaults to `#content` |

## Filters results page (Case list / Find case)

`buildFiltersResultsPageModel(context)` returns a model for
`hmctsUiFiltersResultsPage`. The template uses the official Design System
[layout grid](https://design-system.service.gov.uk/styles/layout/) —
`govuk-grid-row` with `govuk-grid-column-one-third` (filters) and
`govuk-grid-column-two-thirds` (results) — and composes:

1. `hmctsUiWorkbasketFilters` — shared Case list / Find case filter panel
2. [`govukNotificationBanner`](https://design-system.service.gov.uk/components/notification-banner/) — optional empty-state message on the results side

No custom fixed-width column CSS is required; column widths come from GOV.UK Frontend.

### `FiltersResultsPageContext` input

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `heading` | `string` | yes | Page heading (`Case list` or `Search`) |
| `filters` | `WorkbasketFiltersModel` | no | Pre-built filters model; otherwise built from `filtersContext` |
| `filtersContext` | `WorkbasketFiltersContext` | no | Passed to `buildWorkbasketFiltersModel` when `filters` is omitted |
| `notificationBanner` | `FiltersResultsNotificationBanner` | no | Empty-state banner when there are no result rows |
| `resultsSummary` | `string` | no | Optional “Showing x to y of z results” copy above the table |
| `resultsTable` | `FiltersResultsTable` | no | Official `govukTable` params; when `rows` is non-empty, replaces the banner |
| `pagination` | `FiltersResultsPagination` | no | Official `govukPagination` params shown under the results table |

When `resultsTable.rows` has entries, the results column renders the summary (if
set), [`govukTable`](https://design-system.service.gov.uk/components/table/), and
optional [`govukPagination`](https://design-system.service.gov.uk/components/pagination/).
Otherwise the empty-state `notificationBanner` is shown when hosts pass no rows.

Demo stubs share one results sample (`DEFAULT_CASE_RESULTS_SUMMARY`,
`DEFAULT_CASE_RESULTS_TABLE`, `buildCaseResultsPagination(basePath)`) so Case
list and Find case stay DRY — only filters and the pagination base path differ.

![Case list filters results layout](docs/screenshots/case-list.png)

![Find case / Search filters results layout](docs/screenshots/find-case.png)

## My work

`buildMyWorkModel(context)` returns a model for `hmctsUiMyWork`, which composes:

1. [`govukDetails`](https://design-system.service.gov.uk/components/details/) — Work filter (location `govukSelect` + Apply / Reset)
2. [`govukTabs`](https://design-system.service.gov.uk/components/tabs/) — My tasks / Available tasks / My cases / My access
3. [`govukTable`](https://design-system.service.gov.uk/components/table/) with MoJ [`sortable table`](https://design-patterns.service.justice.gov.uk/components/sortable-table/) (`data-module="moj-sortable-table"`)

Without JavaScript, GOV.UK tabs show every panel; each panel includes an `h2` section heading so tables remain labelled. With JS enabled, those headings are hidden via `govuk-overrides.css` because the tab list provides the labels. The work filter uses `govukDetails` so it works without a dead toggle button.

MoJ styles are **not** the full Design System — compile only
[`src/styles/moj-sortable-table.scss`](src/styles/moj-sortable-table.scss)
(demo: `demo/moj.scss` → `demo/public/moj.css`). Hosts that compile that
entry need peer dependencies `@ministryofjustice/frontend` and `moment`
installed. Initialise only `SortableTable` from MoJ’s per-component bundle
(see the demo layout).

### `MyWorkContext` input

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `heading` | `string` | no | Page heading; defaults to `My work` |
| `showWorkFilter` | `boolean` | no | When `false`, omits the work filter details panel |
| `workFilter` | object | no | Overrides for details summary, form action, location items |
| `sections` | `MyWorkTab[]` | no | Tab/table definitions; defaults to ExUI-shaped empty/sample sections |

A body cell can carry an `href`. The template then renders its text as a `govuk-link` (escaped, in Nunjucks) before passing the row to `govukTable`, so a case name can open its case details page as it does in ExUI. The demo links every My work and All work case name this way.

![My work with work filter details](docs/screenshots/my-work-filter.png)

## All work

`buildAllWorkModel(context)` returns a model for `hmctsUiAllWork` — same template
shape as My work with Tasks / Cases defaults and form action
`/work/all-work/tasks`.

![All work Tasks tab](docs/screenshots/all-work.png)

## Notice of change

`buildNoticeOfChangeModel(context)` returns a shallow start page for
`hmctsUiNoticeOfChange`: intro copy, case reference [`govukInput`](https://design-system.service.gov.uk/components/text-input/), and Continue
[`govukButton`](https://design-system.service.gov.uk/components/button/). Full NoC journeys stay host-owned.

![Notice of change start page](docs/screenshots/notice-of-change.png)

## Case details

`buildCaseDetailsModel(context)` returns the case view (case details page) for
`hmctsUiCaseDetails`: the case number heading and title lines, the Next step event form
([`govukSelect`](https://design-system.service.gov.uk/components/select/) and a Go
[`govukButton`](https://design-system.service.gov.uk/components/button/)), and the case's tabs as
[`govukTabs`](https://design-system.service.gov.uk/components/tabs/). Every component comes from a
`govuk-frontend` macro; field values are plain text and are escaped.

Each tab has a `kind`:

| Kind | What it renders |
|------|-----------------|
| `fields` | `blocks` in page order: a `heading` (`h3`), a titled `group` of fields as a [summary card](https://design-system.service.gov.uk/components/summary-list/#summary-cards), or `fields` as a plain summary list. A field's value is `{ text }`, `{ lines }` (one line each) or `{ groups }` — CCD complex and collection fields, shown as summary cards inside the row's value, one level deep. Heading levels follow the page outline. |
| `caseFile` | A document name search ([`govukInput`](https://design-system.service.gov.uk/components/text-input/), GET, returns to the tab), a [`govukDetails`](https://design-system.service.gov.uk/components/details/) per folder with its document links and count, and an [inset text](https://design-system.service.gov.uk/components/inset-text/) where the document viewer will go. |
| `serviceRequest` | The service request message and a Refunds [`govukTable`](https://design-system.service.gov.uk/components/table/), with "No refunds recorded" when there are none. |

```ts
const caseDetailsModel = buildCaseDetailsModel({
  caseReference: '1796744590535240',
  titleLines: ['Property address: 1 Second Avenue, London, W3 7RX'],
  events: [{ id: 'deleteDraft', name: 'Delete this case' }],
  tabs: [
    {
      kind: 'fields',
      label: 'Case Parties',
      blocks: [
        { type: 'group', title: 'Claimant', fields: [{ label: 'Name', value: { text: 'Alex Tenant' } }] }
      ]
    },
    { kind: 'caseFile', label: 'Case File View', heading: 'Case file', folders: [{ name: 'Evidence' }] },
    { kind: 'serviceRequest', label: 'Service Request', heading: 'Service requests' }
  ]
});
```

Next step submits `event=<id>` by GET to `/cases/case-details/<reference>/trigger` unless
`eventFormAction` says otherwise. Panel ids default to the tab label in kebab case, so
`#case-file-view` opens that tab. The demo serves a PCS possession claim at
`/cases/case-details/<16-digit reference>` and `/cases/case-details/<jurisdiction>/<case type>/<reference>`,
so the Case list links open it.

![Case details: Case Parties tab](docs/screenshots/case-details-case-parties.png)

Case Details, Case File View, Summary and Service Request:
[case-details-case-details.png](docs/screenshots/case-details-case-details.png),
[case-details-case-file-view.png](docs/screenshots/case-details-case-file-view.png),
[case-details-summary.png](docs/screenshots/case-details-summary.png),
[case-details-service-request.png](docs/screenshots/case-details-service-request.png).

## Search cases

`buildSearchCasesModel(context)` returns a model for `hmctsUiSearchCases`, which
uses the Design System [two-thirds layout](https://design-system.service.gov.uk/styles/layout/)
and composes only official GOV.UK Frontend macros:

1. [`govukDetails`](https://design-system.service.gov.uk/components/details/) — partial-information help
2. [`govukInput`](https://design-system.service.gov.uk/components/text-input/) — case reference, other reference, name, address, postcode, email
3. [`govukDateInput`](https://design-system.service.gov.uk/components/date-input/) — date of birth / death
4. [`govukSelect`](https://design-system.service.gov.uk/components/select/) — Services
5. [`govukButton`](https://design-system.service.gov.uk/components/button/) — Search

### `SearchCasesContext` input

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `heading` / `intro` | `string` | no | Page heading and lead text |
| `form.method` / `form.action` | `string` | no | Form method/action; defaults to `get` `/search` |
| `detailsSummaryText` / `detailsText` | `string` | no | `govukDetails` copy overrides |
| `searchButtonText` | `string` | no | Primary button label; defaults to `Search` |
| `serviceItems` / `serviceValue` | select items / `string` | no | Services select options and selected value |
| `values` | object | no | Prefill values for inputs and date fields |

![Search cases form](docs/screenshots/search-cases.png)

## Create Case

`buildCreateCaseModel(context)` returns a model for `hmctsUiCreateCase`, which
composes:

1. [`govukSelect`](https://design-system.service.gov.uk/components/select/) —
   Jurisdiction, Case type, Event
2. [`govukButton`](https://design-system.service.gov.uk/components/button/) —
   Start

The default mock cascade mirrors the ExUI Create case filter: Case type stays
disabled until a jurisdiction is chosen; Event stays disabled until a case type
is chosen. The model also embeds JSON cascade maps so hosts can refresh
dependent options in the browser. Load the packaged progressive-enhancement
module (`src/create-case/create-case-cascade.mjs`, export
`./create-case/create-case-cascade.mjs`) after the form markup — the demo does
this via `/assets/create-case-cascade.mjs`.

### `CreateCaseContext` input

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `heading` | `string` | no | Page heading; defaults to `Create Case` |
| `form.method` / `form.action` | `string` | no | Form method/action; defaults to `get` `/cases/case-filter` |
| `startButtonText` | `string` | no | Primary button label; defaults to `Start` |
| `placeholderText` | `string` | no | Empty option label; defaults to `--Select a value--` |
| `jurisdictionValue` / `caseTypeValue` / `eventValue` | `string` | no | Selected values; drive enabled/disabled state |
| `jurisdictions` | `CreateCaseSelectItem[]` | no | Top-level jurisdiction options |
| `caseTypesByJurisdiction` / `eventsByCaseType` | `Record<string, CreateCaseSelectItem[]>` | no | Dependent option maps |

![Create Case dependent selects](docs/screenshots/create-case.png)

## GOV.UK Frontend migration shell and fixture gallery

This package pins `govuk-frontend@6.6.0` as a development dependency and uses
its published [component fixtures](https://frontend.design-system.service.gov.uk/testing-your-html/)
for a local Manage Cases shell, gallery, and parity suite.

```bash
# From this package, or from the repository root (`npm start` / `npm run dev`)
npm test          # contracts, GOV.UK fixture parity, and c8 100% coverage gate
npm start         # one-shot: build + demo SCSS + Docweave, then http://localhost:3001/cases
npm run dev       # watch: rebuild TS/SCSS and auto-restart the demo server
PORT=3010 npm start   # if 3001 is already in use
```

`npm test` builds the package, then runs `node --test` under **c8** (`--all`)
with `--check-coverage` thresholds of **100%** for statements, lines, branches,
and functions on published library TypeScript (`src/**/*.ts` via `dist/` source
maps). `--all` includes compiled modules that no test imported, so an untested
file fails the gate instead of being omitted. Type-only `types.ts` emits,
demo code, scripts, and CSS/Nunjucks are outside that metric gate; templates
stay covered by contract and parity assertions. A failing test or coverage
shortfall fails the build (including `./gradlew :ui-component-lib:check`).

`npm start` compiles GOV.UK Frontend (and demo gallery styles) from
`demo/application.scss` into `demo/public/application.css` via
`build:demo-styles`, then serves the shell. It does **not** kill other
processes on the port — if bind fails, stop the existing listener or choose
another `PORT`. Prefer **`npm run dev`** while iterating: it rebuilds TypeScript
and demo SCSS on change and restarts the server when `dist/`, demo routes/views,
or Nunjucks change, so you do not keep a stale `dist/` ESM build after edits or
a `git pull`. Empty Case list / Find case content with the grid still visible is
usually a stale `npm start` process — restart it or switch to `npm run dev`.

The demo is a small migration inroad that does **not** change Docker ExUI on
port 3000. It serves a GOV.UK Frontend shell with ExUI-shaped primary nav:

My work → Case list → Create case → Find case → Search → **Gallery**

- Shell home / Case list: `http://localhost:3001/cases`
- Find case / Search: `http://localhost:3001/cases/case-search`
- Create Case (dependent selects): `http://localhost:3001/cases/case-filter`
- My work (tabs + MoJ sortable tables): `http://localhost:3001/work/my-work/list`
- Search cases: `http://localhost:3001/search`
- Gallery: `http://localhost:3001/components`

Stub routes stand in for ExUI screens. **Case list** and **Find case** both
render `hmctsUiFiltersResultsPage` with the same shared sample `govukTable`
results and `govukPagination` (`DEFAULT_CASE_RESULTS_*` /
`buildCaseResultsPagination(basePath)`), differing only in filter fields and
form action. **My work** renders `hmctsUiMyWork`. **Create Case** renders
`hmctsUiCreateCase`. **Search** renders `hmctsUiSearchCases`. **Gallery**
renders every non-hidden fixture through the official GOV.UK Frontend Nunjucks
macros, loads `govuk-frontend` JavaScript (`initAll`), and namespaces fixture
`id`s so interactive components (accordion, character count, etc.) work on one
page. The shell nav (including Gallery) is demo-only — it is not part of the
shared production menu config.

The Gallery also shows **Docweave** (`frontend/docweave`) beside the GOV.UK
components: a generated order whose facts come from `govukInput` fields, the
same order as `renderHtml` outputs it, and an editor with an in-memory template
library. Docweave is a sibling package, not a dependency of this library, so
`npm start` and `npm run dev` run `npm run build:docweave` first
(`demo/build-docweave.mjs`). That runs `npm ci` in `frontend/docweave` when it
has no `node_modules`, then Docweave's `build:browser` script, which writes a
bundle and `docweave.css` to `frontend/docweave/dist/browser`. If the build
fails (offline, say), the demo still starts and the Gallery says how to build
Docweave. Re-run `npm run build:docweave` after changing Docweave; `npm run dev`
does not watch it.

Parity tests discover `node_modules/govuk-frontend/dist/govuk/components/*/fixtures.json`
and assert that rendering each fixture’s `options` produces HTML identical to
the fixture’s `html` field.

When upgrading `govuk-frontend`, follow
[`frontend/agents/govuk-frontend-upgrade/SKILL.md`](../agents/govuk-frontend-upgrade/SKILL.md)
so peer/dev pins stay aligned and every visible fixture remains **100%**
byte-for-byte identical.

## Consumer compatibility

From the repository root, run:

```bash
./gradlew :ui-component-lib:check
```

The Gradle check builds and packs this package, installs the tarball into a
disposable copy of the pinned `test-projects/pcs-frontend` submodule, then runs
PCS's server TypeScript build, production Webpack build and real
legal-representative page template. The submodule checkout is never modified.

For manual browser testing, start that prepared PCS application and its local
dependencies with `./gradlew :ui-component-lib:pcsConsumerRun`.

The submodule currently comes from a fork (`Nooshu/pcs-frontend`, branch
`feat/govuk-overrides-css-last-on-pin`; see `.gitmodules`) until
[hmcts/pcs-frontend#2477](https://github.com/hmcts/pcs-frontend/pull/2477) merges. After that it should point at
`hmcts/pcs-frontend` `master`. Either way the gitlink stays pinned until deliberately updated and committed:

```bash
git -C test-projects/pcs-frontend fetch origin feat/govuk-overrides-css-last-on-pin
git -C test-projects/pcs-frontend checkout --detach FETCH_HEAD
git add test-projects/pcs-frontend
```
