# To run all tests

./gradlew check

# To run the sdk tests

./gradlew -i e2e:check

# To run the e2e tests

./gradlew -i e2e:cftlibTest

# Logging

gradlew `e2e:cftlibtest` runs a `CallbackLoggingFilter` that captures every HTTP request/response hitting the embedded CCD stack (callbacks plus persistence endpoints) and writes JSON lines to `build/logs/http-traffic.log`. Use that file when you need to inspect payloads instead of relying on stdout.

# Dirs

/sdk - contains the CCD SDK tooling

/frontend - shared Nunjucks/GOV.UK frontend packages (`ui-component-lib`, `docweave`). Follow [frontend/AGENTS.md](frontend/AGENTS.md) for GDS-aligned frontend work.

# Automated tests must adhere to guidance in docs/testing-strategy.md

# CCD & Architecture

Services & CCD are cyclically dependent

* ccd-data-store-api makes callbacks to services based on their ccd definitions.
* services may initiate ccd events by calling ccd-data-store-api

