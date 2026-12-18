---
name: frontend-govuk-frontend-upgrade
description: >-
  Upgrade govuk-frontend safely in ui-component-lib and Docweave, including
  100% HTML fixture parity. Use when bumping govuk-frontend, fixing parity
  failures, or planning Design System upgrades.
---

# Upgrading GOV.UK Frontend

This guide is for changing the pinned `govuk-frontend` version in `frontend/`
packages, and for proving that Design System HTML still matches the official
fixtures **byte-for-byte**.

Official background:

- [Install GOV.UK Frontend](https://frontend.design-system.service.gov.uk/get-started/)
- [Use Nunjucks](https://frontend.design-system.service.gov.uk/use-nunjucks/)
- [Import CSS, assets and JavaScript](https://frontend.design-system.service.gov.uk/import-css-assets-and-javascript/)
- [Test if your HTML matches GOV.UK Frontend](https://frontend.design-system.service.gov.uk/testing-your-html/)
- [GOV.UK Frontend releases](https://github.com/alphagov/govuk-frontend/releases)

## Why upgrades need a process

`govuk-frontend` owns component HTML, CSS, and JS. In this repo we must **call
its Nunjucks macros**, not reinvent markup. Even so, upgrades can break:

| Risk | What goes wrong |
|------|-----------------|
| Macro / option API changes | Templates or model builders pass params the new release rejects or ignores |
| Fixture HTML changes | Class names, attributes, whitespace, or structure differ — intentional upstream |
| Sass / asset paths | `@use` entries, font paths, or dist layout move between majors |
| Peer mismatch | Hosts still on the old peer while this package assumes the new one |
| Override drift | `govuk-overrides.css` targets selectors that renamed or disappeared |
| Accessibility regressions | Missed ARIA / label / error wiring if someone “fixes” failures with custom HTML |

Do **not** “fix” a failed parity test by inventing lookalike HTML. Fix the
macro usage, options, or Nunjucks environment so output matches the fixture.

After a successful parity run, also keep `test/all-macros-gate.test.mjs` green —
it renders every published `ui-component-lib` macro with its default model
builder so page shells do not silently break during upgrades.

### Host CSS cascade (do not reorder)

Hosts consuming Manage Cases chrome must load styles in this order:

1. `govuk-frontend` CSS (prefer Sass compile of the **same** peer pin as this package)
2. Package `ui-component-lib.css` (plus MoJ sortable-table CSS when needed)
3. Package `govuk-overrides.css` **last**

Selective component Sass imports are a later host optimisation once you no
longer need the full Design System surface.

## Current pins in this repository

| Package | Role of `govuk-frontend` | Where version is declared |
|---------|--------------------------|---------------------------|
| `frontend/ui-component-lib` | **Peer** for hosts + **devDependency** for demos, Sass compile, and fixture suite | `package.json` → `peerDependencies` and `devDependencies` (keep them equal) |
| `frontend/docweave` | **devDependency** for court-order / docs demos | `package.json` → `devDependencies` |

Bump **both** packages in the same upgrade PR unless there is a documented
reason to stagger them. Hosts consuming the UI library peer must plan their own
`govuk-frontend` bump before or with the library release.

## Upgrade workflow (checklist)

Work on a dedicated branch. Prefer patch/minor when possible; treat majors as
needing human approval (`legacy-and-ai` skill).

### 1. Read upstream change notes

1. Open [GOV.UK Frontend releases](https://github.com/alphagov/govuk-frontend/releases)
   from the current pin (today `6.6.0`) up to the target version.
2. Note breaking changes for:
   - Nunjucks macro names / option shapes
   - CSS class renames
   - JavaScript `initAll` / `data-module` behaviour
   - Sass entrypoints and asset URLs
   - Removed or new components
3. Skim Design System component pages for any component this repo wraps
   (footer, header, service navigation, phase banner, input, button, skip link).

### 2. Bump the dependency everywhere it is pinned

In `frontend/ui-component-lib`:

```bash
cd frontend/ui-component-lib
# Keep peerDependencies.govuk-frontend and devDependencies.govuk-frontend identical.
npm install govuk-frontend@TARGET --save-exact
# Then set peerDependencies to the same TARGET in package.json if npm did not.
npm install
```

In `frontend/docweave`:

```bash
cd frontend/docweave
npm install govuk-frontend@TARGET --save-exact
npm install
```

Update any human-facing version strings in package READMEs that mention the pin.

Bring the CSS lint into step with the new release, because its code is the
standard our CSS is written to:

1. Diff `stylelint.config.js` at the new tag against the old one
   (`https://github.com/alphagov/govuk-frontend/blob/vTARGET/stylelint.config.js`)
   and copy the changes into `frontend/govuk-frontend-stylelint.mjs`, updating
   the version in its header comment.
2. Read the `stylelint`, `stylelint-config-gds`, `stylelint-order`,
   `postcss-scss`, `stylelint-config-standard` and
   `stylelint-config-standard-scss` versions from that tag's
   `package-lock.json`. Pin the first four as exact devDependencies, and the
   last two in `overrides`, in both packages.
   While the CFTD-144 stopgap is in place (Stylelint 18 with the
   `Nooshu/stylelint-config-gds` fork, see the header of
   `frontend/govuk-frontend-stylelint.mjs`), keep Stylelint and the fork as
   they are unless the new release lints with Stylelint 18 or later. If it
   does, and GDS have published a release for it, move to that and drop the
   fork.
3. Run `npm run lint:css:fix` then `npm run lint` in each package.

### 3. Confirm install paths still match how we wire Nunjucks and Sass

After install, verify these still resolve (names can move on major bumps):

| Concern | Expected location / pattern |
|---------|-----------------------------|
| Package root | `require.resolve('govuk-frontend/package.json')` |
| Nunjucks search path | `…/dist` (macros under `govuk/components/<name>/macro.njk`) |
| Fixtures | `…/dist/govuk/components/<name>/fixtures.json` |
| Sass | `@use "govuk-frontend/dist/govuk/index"` (or documented successor) |

Repo wiring to re-check if paths change:

- `frontend/ui-component-lib/lib/govuk-fixtures.mjs` (`resolveGovukPaths`)
- `frontend/ui-component-lib/demo/application.scss`
- `frontend/ui-component-lib/demo/server.mjs`
- Docweave `examples/*/server` Nunjucks paths and SCSS
- Consumer guidance in `frontend/ui-component-lib/README.md`

### 4. Achieve 100% HTML fixture parity

This is the hard gate for upgrades in `ui-component-lib`.

#### What “100% HTML parity” means

For **every non-hidden fixture** shipped by the installed `govuk-frontend`:

1. Pass that fixture’s `options` into the **official** Nunjucks macro for that
   component.
2. Assert the rendered string equals the fixture’s `html` field **exactly**
   (byte-for-byte after a single `.trim()` on the render result only).

That is what [Test if your HTML matches GOV.UK Frontend](https://frontend.design-system.service.gov.uk/testing-your-html/)
describes, automated here by `test/govuk-parity.test.mjs`.

GDS fixture shape (`fixtures.json`):

| Field | Meaning |
|-------|---------|
| `name` | Example name (used in test titles) |
| `options` | Params to pass into the macro |
| `html` | Canonical HTML GOV.UK Frontend produces for those options |
| `hidden` | If `true`, skip for visual/manual galleries; parity suite also skips hidden |

#### How this repo automates it

| Piece | Path | Job |
|-------|------|-----|
| Loader / renderer | `frontend/ui-component-lib/lib/govuk-fixtures.mjs` | Discover components, render via official macros, gallery id namespacing |
| Parity suite | `frontend/ui-component-lib/test/govuk-parity.test.mjs` | One Node test per visible fixture: `assert.equal(rendered, fixture.html)` |
| Gallery | `npm start` → `/components` | Manual/visual pass over the same fixtures |
| Helper unit tests | `test/govuk-fixtures-helper.test.mjs` | Slugify / uniquify behaviour for the gallery |

Run:

```bash
cd frontend/ui-component-lib
npm test
# or focus parity only after build/deps are ready:
node --test test/govuk-parity.test.mjs
```

Success criteria for an upgrade:

- [ ] `discovers GOV.UK Frontend component fixtures` passes (fixtures found)
- [ ] **Every** `component / fixture-name matches fixture HTML byte-for-byte` test passes
- [ ] No fixtures skipped, weakened, or compared with normalised/fuzzy HTML
- [ ] No new bespoke HTML introduced to silence failures

#### Why this repo is stricter than GDS

GDS's own [testing guidance](https://frontend.design-system.service.gov.uk/testing-your-html/) lets you "write your tests so they ignore known differences", such as whitespace or attributes your framework adds. This repo doesn't need that allowance. We render the *official* macros in a GDS-shaped Nunjucks environment, so any difference is a bug in our setup or a real upstream change, and both need looking at. Keep the gate byte-for-byte.

#### Interpreting parity failures

`govuk-parity.test.mjs` passes `fixture.options` straight into the **installed
official macro** via `renderGovukFixture` — it does **not** exercise our model
builders or wrapper templates. Triage renderer / Nunjucks env / upstream
fixture mismatches here. Reserve application-parameter and wrapper fixes for
the composed contract checks in step 5.

| Failure pattern | Likely cause | Fix |
|-----------------|--------------|-----|
| Many components fail after bump | Nunjucks env wrong (search path, trim/lstrip, autoescape) | Align `createGovukNunjucksEnvironment` with [Use Nunjucks](https://frontend.design-system.service.gov.uk/use-nunjucks/) |
| One component’s fixtures fail | Fixture renderer bug for that component (wrong macro name/path), or installed package fixture/macro mismatch | Inspect `toMacroName` / `renderGovukFixture` and the component’s `fixtures.json` vs `macro.njk`; re-install if the tree looks corrupt; report upstream if official fixtures disagree with the shipped macro |
| Whitespace-only diffs | Env trim settings or double-trim | Prefer matching GDS env; only trim outer wrapper once as today |
| New component appears / old disappears | Expected on some releases | Parity suite auto-discovers — ensure gallery still loads; update docs if we document a component list |
| Fixture `html` changed vs old golden snapshots elsewhere | Upstream intentional | Trust new fixtures; update any **host** expectations, not by forking markup |

**Forbidden responses to failure**

- Copying fixture `html` into a hand-maintained template instead of calling the macro
- Stripping attributes / reformatting before `assert.equal`
- Marking tests `.skip` without a time-boxed, human-approved exception
- Pinning an older fixtures tree while running a newer runtime package

### 5. Prove composed chrome still embeds official macro output

Parity covers **stock** components. Shared chrome also needs contract checks that
composed templates still embed the official macro HTML for the params we pass:

| Check | File / assertion |
|-------|------------------|
| Footer wrapper ≡ `govukFooter` | `test/contract.test.mjs` — byte-identical full footer |
| Header has no crown | composed HTML has no `govuk-header` / logotype (`doesNotMatch`). Inverse service navigation, theme logo slot and case-ref search markers present |
| Phase banner ≡ `govukPhaseBanner` | composed HTML **includes** official macro output for `model.phaseBanner` |

These are weaker than full-page equality (the shell adds skip link, service
navigation, case search). They still prove we did not fork those macros.

After an upgrade:

1. Re-run `npm test` (contract + parity).
2. If a composed assert fails, update **params** from model builders or fix
   Nunjucks imports — do not paste new HTML into `xui-header/template.njk`.

### 6. Recompile CSS and review overrides

```bash
cd frontend/ui-component-lib
npm run build:demo-styles
npm start   # visual: /cases shell + /components gallery
```

Then:

1. Diff `govuk-overrides.css` against renamed selectors in the new release.
2. Confirm fonts and assets still load (self-hosted Transport paths).
3. Keyboard / focus smoke on header, footer, and a few interactive gallery
   components (accordion, character count, service navigation).

Docweave demos: rebuild / run their GOV.UK SCSS and smoke the court-order UI.

### 7. Consumer and Gradle gates

From repo root:

```bash
./gradlew :ui-component-lib:check
./gradlew :docweave:check
```

`:ui-component-lib:check` packs the library and renders the PCS consumer
template. For chrome visual changes, also run
`./gradlew :ui-component-lib:pcsConsumerRun` and record manual checks per
[testing/SKILL.md](../testing/SKILL.md).

### 8. Host / peer coordination

Because `ui-component-lib` peers on `govuk-frontend`:

1. State the new peer version in the PR and README.
2. Do not assume ExUI / PCS / other hosts upgrade automatically.
3. Call out breaking visual or markup changes for XUI owners.
4. Prefer hosts compiling Sass from the same major they peer on, rather than
   mixing release `govuk-frontend.min.css` from a different version.

## Deprecation and roadmap watchlist (checked December 2026, at 6.6.0)

Read the [releases](https://github.com/alphagov/govuk-frontend/releases) and the open [v7.0 milestone](https://github.com/alphagov/govuk-frontend/milestones) before each upgrade. Fix deprecations when you see them, not when the major lands.

| Item | Status | Action here |
|------|--------|-------------|
| Sass `@import` | Deprecated by Dart Sass. GOV.UK Frontend moved to `@use` in 6.2.0 and removes `@import` in v7 | Already `@use`. Never add `@import`. Don't mix `pkg:` URLs with `@import` |
| Per-component `_<name>.scss` partials | Removed in v7 | Use `components/<name>` (`index`) entry points |
| Character count `maxwords` | Deprecated in 6.6.0 (`countType: "words"` with `maxlength`), removed in v7 | Not used today. Don't introduce it. Check backend limits before adopting `countType` |
| `govuk-drop-zone` class | Renamed `govuk-file-upload-wrapper` in 6.2.0, removed in v7 | Macros handle it. Never target the class in CSS |
| Date input `errorMessage` | Since 6.4.0 it sets item error classes automatically | Remove hand-added `govuk-input--error` item classes |
| Organisation colour names | Some deprecated in 6.5.0 | Don't use deprecated names |
| Trial components (Feedback, Language navigation) | 6.5.0, trial status, can change | Adopt only with design approval |
| Generic header | 6.3.0 | Candidate for Manage Cases chrome. Design decision |
| Functional colours, CSS custom properties, link styles | Roadmap and v6.7 work in progress | Expect override selectors and colours to need re-checking |
| Accessible autocomplete replacement | Roadmap, not released | Don't build a permanent local autocomplete ahead of it |

The GOV.UK Design System project boards ([43](https://github.com/orgs/alphagov/projects/43), [53](https://github.com/orgs/alphagov/projects/53)) need signed-in GitHub access with the `read:project` scope (`gh auth refresh -s read:project`). Treat them as signals only.

## Package-specific notes

### ui-component-lib

- Production header **composes** official macros in light DOM
  (`govukSkipLink`, inverse `govukServiceNavigation`, `govukPhaseBanner`,
  `govukInput`, `govukButton`). It has no `govukHeader` crown: Manage Cases is
  not on a GOV.UK domain. Layout tweaks belong in `govuk-overrides.css`
  loaded last — not in forked component HTML.
- Footer is a thin `hmctsUiFooter` → `govukFooter` wrapper.
- Gallery namespaces fixture `id`s via `uniquifyFixtureHtml` so many fixtures
  can share one page with `initAll()` — that helper is for the demo only; parity
  tests compare **un-namespaced** official output.

### Docweave

- Demos extend `govuk/template.njk` and import macros directly.
- Keep `govuk-frontend` on the same version as ui-component-lib unless
  staggered for a documented reason.
- Docweave does not yet run the full fixture parity suite; when touching demo
  components after an upgrade, prefer adding fixture asserts or at least
  re-rendering demos against the new macros.

## PR template for a govuk-frontend upgrade

Use this in the pull request body:

```markdown
## Summary
- Bump `govuk-frontend` from X.Y.Z → A.B.C in ui-component-lib (peer + dev) and Docweave.
- Release notes reviewed: <link(s)>.
- Breaking changes handled: <list or “none”>.

## HTML parity
- [ ] `test/govuk-parity.test.mjs` — 100% of visible fixtures byte-identical
- [ ] Contract composed-chrome asserts still green (footer / header / phase banner)
- [ ] No custom/lookalike HTML introduced to pass tests

## Verification
- [ ] `cd frontend/ui-component-lib && npm test`
- [ ] `cd frontend/docweave && npm test` (or package check script)
- [ ] `./gradlew :ui-component-lib:check` (and `:docweave:check` if demos/deps changed)
- [ ] Gallery smoke (`npm start` → `/components`) and override CSS reviewed
- [ ] Host peer bump / XUI coordination noted
```

## Common pitfalls

- Bumping only `devDependencies` and leaving a stale `peerDependencies` pin (or the reverse).
- Upgrading one frontend package and leaving the other on the old major.
- Normalising HTML in tests so “almost equal” passes — that hides real drift.
- Reintroducing Shadow DOM or bespoke header markup during an upgrade “to keep visuals”.
- Forgetting Sass recompile so CSS stays on the old release while HTML is new.
- Treating Design System roadmap items as released APIs.

## Related skills

- [govuk-and-markup](../govuk-and-markup/SKILL.md) — macros first, no lookalike HTML
- [testing](../testing/SKILL.md) — contract, consumer, and manual gates
- [security-and-dependencies](../security-and-dependencies/SKILL.md) — peer vs bundle, lockfiles
- [legacy-and-ai](../legacy-and-ai/SKILL.md) — majors need human approval

## References

- [Test if your HTML matches GOV.UK Frontend](https://frontend.design-system.service.gov.uk/testing-your-html/)
- [GOV.UK Frontend releases](https://github.com/alphagov/govuk-frontend/releases)
- [Use Nunjucks](https://frontend.design-system.service.gov.uk/use-nunjucks/)
- [Import CSS, assets and JavaScript](https://frontend.design-system.service.gov.uk/import-css-assets-and-javascript/)
- `frontend/ui-component-lib/lib/govuk-fixtures.mjs`
- `frontend/ui-component-lib/test/govuk-parity.test.mjs`
- `frontend/ui-component-lib/README.md` — fixture gallery section
