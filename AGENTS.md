# To run all tests

./gradlew check

# To run the sdk tests

./gradlew :sdk:check

One module at a time: `./gradlew :sdk:<module>:check`, e.g. `./gradlew :sdk:doc-toolkit:check`.

# To run the e2e tests

./gradlew -i e2e:check

This runs the e2e app's unit tests and `e2e:cftlibTest`. To run only the cftlib tests:

./gradlew -i e2e:cftlibTest

# Logging

`e2e:cftlibTest` runs a `CallbackLoggingFilter` that captures every HTTP request/response hitting the embedded CCD stack (callbacks plus persistence endpoints) and writes JSON lines to `build/logs/http-traffic.log`. Use that file when you need to inspect payloads instead of relying on stdout.

# Dirs

/sdk - contains the CCD SDK tooling

/frontend - shared Nunjucks/GOV.UK frontend packages (`ui-component-lib`, `docweave`). Follow [frontend/AGENTS.md](frontend/AGENTS.md) for GDS-aligned frontend work.

# Frontend UI: GOV.UK Frontend is the contract

Above all else, the HTML and Nunjucks macros in `govuk-frontend` are the contract and the source of truth for any UI created from this repository. CSS changes rely on standard CSS specificity. `!important` is never used, under any circumstances, and neither are inline styles on HTML elements. Details: [frontend/AGENTS.md](frontend/AGENTS.md#the-contract-govuk-frontend-comes-first).

# Automated tests must adhere to guidance in docs/testing-strategy.md

# CCD & Architecture

Services & CCD are cyclically dependent

* ccd-data-store-api makes callbacks to services based on their ccd definitions.
* services may initiate ccd events by calling ccd-data-store-api


# Doc toolkit: bump RENDERING_VERSION when output changes

If a change to `sdk/doc-toolkit` means the same request could now produce a different PDF (layout, page numbering, conversion, or which files are accepted), bump `DocRequestJson.RENDERING_VERSION` in the same PR, on both 7.x and master.

The renderer does not read it. It is part of each stored request, so it changes the fingerprint `DocJobs.submit` uses to decide whether a document is up to date. Without the bump, documents already delivered are skipped and keep their old output, even when submitted again.

`DocRequestJsonTest` pins the stored JSON, so the bump fails it until you regenerate its goldens with `./gradlew -p sdk :doc-toolkit:test --tests '*DocRequestJsonTest' -PupdateGoldens`. It fails the same way when a change to `DocRequestJson` alters the stored JSON by accident, which would re-render every stored document.
