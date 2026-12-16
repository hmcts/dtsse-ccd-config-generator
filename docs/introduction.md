# Decentralised Data Persistence — Conceptual Introduction

- Persist case data in a service-owned database while CCD continues to orchestrate callbacks and authorisation.
- No big-bang rewrite: keep the familiar AboutToStart / MidEvent / AboutToSubmit / Submitted flow.
- The JSON payload stays intact—only the storage location and responsibility boundaries change.
- Data ownership aligns with business domain ownership.
- The SDK supplies migrations, transaction orchestration, idempotency, and optional Elasticsearch sync to smooth onboarding.


## As-is: centralised persistence

CCD orchestrates events and invokes service callbacks.

Each callback receives the full case JSON blob, performs validation, mutation, and side effects (emails, integrations, etc.), then returns a (possibly) changed blob to CCD for persistence.

CCD persists this blob verbatim in its case_data table.

```mermaid
sequenceDiagram
autonumber
participant UI as UI
participant CCD
participant Svc as Service

    UI->>CCD: Trigger Event (caseId, event)
    CCD->>Svc: POST callback(JSON)
    Svc-->>CCD: Return JSON' (validated/mutated)
    CCD-->>UI: Next state / response
```

## The decentralised option

CCD continues to orchestrate events and invokes service callbacks, but the service becomes the source of truth for case data.

```mermaid
sequenceDiagram
autonumber
participant UI as UI
participant CCD
participant Svc as Service
participant SDB as Service DB

    UI->>CCD: Trigger Event (caseId, event)
    CCD->>Svc: Read current case_data
    CCD->>Svc: POST /submit (JSON)
    Note right of Svc: Submit replaces existing AboutToSubmit/Submitted callbacks
    Svc->>SDB: Save case_data = ... 
    Svc-->>CCD: Return JSON' (for immediate UI/state)
    CCD-->>UI: response
```

- CCD loads your case type's data from your service instead of its case_data table.
- Your service persists both the authoritative case record and the event history inside your database (see schema overview).
- CCD still enforces authorisation, event definitions, and callback sequencing; you take on data modelling, retention, and migrations.

### Routing: telling CCD where your service lives

CCD Data Store needs to know which case types are decentralised and where their service is hosted. You configure this by setting a `CCD_DECENTRALISED_CASE-TYPE-SERVICE-URLS_<CaseType>` environment variable on the CCD Data Store API deployment (not your service). CCD then delegates persistence and read operations to the configured service URL instead of using its own database.

See [Routing configuration](./routing-configuration.md) for full details, including parameterised URL templates for preview environments.

### What changes for teams

- **Database provisioning:** Allocate a PostgreSQL database for your service to persist its case data.
- **Schema migrations:** The SDK provides Flyway scripts to create and manage a 'ccd' schema that resides in your database.
- **Read APIs:** Implement `CaseView<CaseType, StateEnum>` so CCD can read case data from your service.
- **Write to your database:** You can write to your database during the standard CCD event lifecycle callbacks.
- **CCD Data Store routing:** Configure the `CCD_DECENTRALISED_CASE-TYPE-SERVICE-URLS_<CaseType>` env var on CCD Data Store to point at your service (see [Routing configuration](./routing-configuration.md)).

## Read next

- [Routing configuration](./routing-configuration.md)
- [Decentralised runtime in detail](./decentralised-runtime.md)
- [Local system events](./system-events.md)
- [Concurrency considerations](./concurrency.md)
- [Migrating existing services](./fdw-data-migration.md)
- [Retain and dispose](./retain-and-dispose.md)
- [Decentralisation for existing services](./decentralisation-for-existing-services.md)
- [Elasticsearch indexing](./elasticsearch-indexing.md)
