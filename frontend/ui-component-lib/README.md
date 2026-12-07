# UI Component Library

`@hmcts-cft/cft-ui-component-lib` provides shared HMCTS header and footer
components as server-rendered nunjucks macros with scoped CSS.

The header uses declarative shadow DOM for style isolation.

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

### 2. Build the models

```ts
import { buildHeaderModel, buildFooterModel } from '@hmcts-cft/cft-ui-component-lib';

const headerModel = buildHeaderModel({
  xuiBaseUrl: process.env.XUI_BASE_URL,
  environment: process.env.NODE_ENV === 'production' ? 'prod' : 'aat',
  user: { roles: ['caseworker-civil'] },
});

const footerModel = buildFooterModel();
```

### 3. Render in templates

```njk
{% from "ui-component-lib/xui-header/macro.njk" import hmctsXuiHeader %}
{% from "ui-component-lib/footer/macro.njk" import hmctsUiFooter %}
<link rel="stylesheet" href="/assets/ui-component-lib/ui-component-lib.css">

{{ hmctsXuiHeader(headerModel) }}
{{ hmctsUiFooter(footerModel) }}
```

## Header

`buildHeaderModel(context)` takes the current user and returns a complete
header model with central theme and navigation rules resolved.

The package owns the role-to-theme and role-to-XUI-link policy. In particular,
judicial users always receive the red judicial variant. Hosts supply only the
XUI URL, deployment environment and user roles. The asset mount
(`/assets/ui-component-lib`) and logout route (`/logout`) are fixed. Service banners,
language controls, current-page state and service-specific navigation remain
the responsibility of the host service.

### `HeaderContext` input

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `xuiBaseUrl` | `string` | yes | XUI root URL, used to build all nav links |
| `environment` | `'prod' \| 'aat'` | no | Selects production or non-production navigation rules; omitted uses the legacy AAT overlay |
| `user.roles` | `string[]` | yes | User roles, drives theme and menu filtering |

### Header variants

The header resolves its theme from user roles:

**Default** — standard caseworker header

![Default header](docs/screenshots/header-default.png)

**Judicial** — red header with judicial crest, triggered by
judge/judiciary/panelmember roles

![Judicial header](docs/screenshots/header-judicial.png)

**MyHMCTS** — PUI case manager variant

![MyHMCTS header](docs/screenshots/header-myhmcts.png)

## Footer

`buildFooterModel()` returns options for GOV.UK Frontend’s
[`govukFooter`](https://design-system.service.gov.uk/components/footer/) macro
(shape matching the published **with only meta links** fixture:
`meta.items` plus `contentLicence: null`).

`hmctsUiFooter` is a thin Nunjucks wrapper around that official macro, so hosts
get byte-identical HTML to calling `govukFooter` directly. Hosts must resolve
`govuk/components/...` on their Nunjucks search path and load GOV.UK Frontend
CSS (peer dependency `govuk-frontend@6.6.0`). Prefer compiling that CSS from
Sass (`@use "govuk-frontend/dist/govuk/index"` or `@use "govuk-frontend"` with
a bundler that resolves package exports) rather than linking the release
`govuk-frontend.min.css` — see the local demo SCSS entry and the PCS consumer
Webpack Sass build. Selective component imports are a later host optimisation
once you no longer need the full Design System surface.

Pass an XUI base URL when the links should resolve directly to XUI. The meta
links are Accessibility, Terms and conditions, Cookies, Privacy policy,
Get help, then Site map (`/sitemap`). Each opens in a new tab with
`target="_blank"` / `rel="noreferrer noopener"` and includes
`(opens in new tab)` in the link text per
[GOV.UK Design System link guidance](https://design-system.service.gov.uk/styles/links/#opening-links-in-a-new-tab)
(avoid “new window” wording). Before upgrading consuming services, deploy an
XUI version with the `/sitemap` page from
[EXUI-5193](https://github.com/hmcts/rpx-xui-webapp/pull/5483).

### `FooterContext` input

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `xuiBaseUrl` | `string` | no | Optional XUI root URL used to build absolute footer links |

![Standard footer](docs/screenshots/footer.png)

## GOV.UK Frontend migration shell and fixture gallery

This package pins `govuk-frontend@6.6.0` as a development dependency and uses
its published [component fixtures](https://frontend.design-system.service.gov.uk/testing-your-html/)
for a local Manage Cases shell, gallery, and parity suite.

```bash
npm test          # contracts, GOV.UK fixture parity, and c8 100% coverage gate
npm start         # compiles demo SCSS, then http://localhost:3001/cases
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
another `PORT`. The demo is a small migration inroad that does **not** change
Docker ExUI on port 3000. It serves a GOV.UK Frontend shell with ExUI-shaped
primary nav:

My work → Case list → Create case → Find case → Search → **Gallery**

- Shell home: `http://localhost:3001/cases`
- Gallery: `http://localhost:3001/components`

Stub routes stand in for ExUI screens. **Gallery** renders every non-hidden
fixture through the official GOV.UK Frontend Nunjucks macros, loads
`govuk-frontend` JavaScript (`initAll`), and namespaces fixture `id`s so
interactive components (accordion, character count, etc.) work on one page.
The shell nav (including Gallery) is demo-only — it is not part of the shared
production menu config.

Hosts can mark the active nav item by setting `current: true` on a
`HeaderNavItem` before rendering; the header emits `aria-current="page"`.

Parity tests discover `node_modules/govuk-frontend/dist/govuk/components/*/fixtures.json`
and assert that rendering each fixture’s `options` produces HTML identical to
the fixture’s `html` field.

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

The gitlink tracks PCS frontend `master`, but remains pinned until deliberately
updated and committed:

```bash
git -C test-projects/pcs-frontend fetch origin master
git -C test-projects/pcs-frontend checkout --detach origin/master
git add test-projects/pcs-frontend
```
