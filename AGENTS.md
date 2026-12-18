# To run all tests

./gradlew check

This is the full, slow suite. It also runs the consumer services checked out under `test-projects/` and the frontend packages, so it needs the submodules (`git submodule update --init --recursive`, SSH access to GitHub), Docker and Node. For a change to the SDK alone, run `./gradlew :sdk:check`.

# To run the sdk tests

./gradlew :sdk:check

One module at a time: `./gradlew :sdk:<module>:check`, e.g. `./gradlew :sdk:doc-toolkit:check`.

# To run the e2e tests

./gradlew -i e2e:check

This runs the e2e app's unit tests and `e2e:cftlibTest`. To run only the cftlib tests:

./gradlew -i e2e:cftlibTest

# Logging

`e2e:cftlibTest` runs a `CallbackLoggingFilter` that captures every HTTP request/response hitting the embedded CCD stack (callbacks plus persistence endpoints) and writes JSON lines to `test-projects/e2e/build/logs/http-traffic.log`. Use that file when you need to inspect payloads instead of relying on stdout.

# Dirs

/sdk - the CCD SDK, an included Gradle build. Its modules, all published to Azure Artifacts as `com.github.hmcts:<module>`:

* `ccd-config-generator` - typed config API and CCD definition JSON generation
* `ccd-gradle-plugin` - Gradle plugin services apply (`generateCCDConfig`)
* `decentralised-runtime` - case persistence, callbacks, audit and projection for decentralised services
* `ccd-runtime-indexing` - Elasticsearch indexing for decentralised cases
* `ccd-servicebus-support` - Service Bus publishing of case events
* `ccd-data-migration-support` - moving existing case data out of CCD
* `ccd-sdk-test-support` - integration-test helpers
* `task-management` - task outbox to Work Allocation
* `doc-toolkit` - document jobs, PDF rendering and bundling
* `docweave` - template API behind the DocWeave editor
* `bank-holidays`, `job-utils` - supporting services
* `ccd-sdk-bom` - bill of materials

/frontend - shared Nunjucks/GOV.UK frontend packages (`ui-component-lib`, `docweave`). Follow [frontend/AGENTS.md](frontend/AGENTS.md) for GDS-aligned frontend work.

/docs - feature guides. [docs/architecture.md](docs/architecture.md) maps the main parts.

/test-projects - `e2e` is this repository's own test app. The others are git submodules of real services, used as consumer tests.

/scripts - CCD data migration (FDW) scripts. /projects - design notes and ADRs for decentralisation work.

# Branches

`master` carries the 8.x releases (Spring Boot 4). `7.x` carries the 7.x releases for services still on Spring Boot 3. New work goes to master. A fix those services need is also made on 7.x.

# Frontend UI: GOV.UK Frontend is the contract

Above all else, the HTML and Nunjucks macros in `govuk-frontend` are the contract and the source of truth for any UI created from this repository. CSS changes rely on standard CSS specificity. `!important` is never used, under any circumstances, and neither are inline styles on HTML elements. Details: [frontend/AGENTS.md](frontend/AGENTS.md#the-contract-govuk-frontend-comes-first).

# Testing

Automated tests must follow [docs/testing-strategy.md](docs/testing-strategy.md). A PR that deviates from it explains why.

# CCD & Architecture

Services & CCD are cyclically dependent

* ccd-data-store-api makes callbacks to services based on their ccd definitions.
* services may initiate ccd events by calling ccd-data-store-api


# Doc toolkit: bump RENDERING_VERSION when output changes

If a change to `sdk/doc-toolkit` means the same request could now produce a different PDF (layout, page numbering, conversion, or which files are accepted), bump `DocRequestJson.RENDERING_VERSION` in the same PR, on both 7.x and master.

The renderer does not read it. It is part of each stored request, so it changes the fingerprint `DocJobs.submit` uses to decide whether a document is up to date. Without the bump, documents already delivered are skipped and keep their old output, even when submitted again.

`DocRequestJsonTest` pins the stored JSON, so the bump fails it until you regenerate its goldens with `./gradlew -p sdk :doc-toolkit:test --tests '*DocRequestJsonTest' -PupdateGoldens`. It fails the same way when a change to `DocRequestJson` alters the stored JSON by accident, which would re-render every stored document.
