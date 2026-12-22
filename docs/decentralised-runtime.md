# Decentralised Runtime

The decentralised runtime provides an out-of-the-box implementation of CCD’s decentralised persistence APIs so service
teams can shift case ownership without rebuilding everything from scratch.

## Onboarding

Apply the `hmcts.ccd.sdk` Gradle plugin and declare the runtime library without a version:

```groovy
ccd {
  configDir = file('build/definitions')
}

dependencies {
  implementation 'com.github.hmcts:decentralised-runtime'
  // For indexing in the local cftlib stack (requires the cftlib plugin):
  cftlibImplementation 'com.github.hmcts:ccd-runtime-indexing'
}
```

The SDK plugin imports its BOM to supply library versions and detects the declared runtime dependency to configure
decentralised cftlib support. The old `ccd.decentralised` flag is deprecated and logs a warning.
See [SDK libraries](../README.md#sdk-libraries) for configuration choices and migration from the old flags.

## Native Notice of Change endpoints

The native Notice of Change controller is disabled by default, so applications that do not use the feature do not register
the `/noc/verify-noc-answers` or `/noc/noc-requests` routes.

Applications providing both `validate(...)` and `submit(...)` handlers through `builder.noticeOfChange()` must explicitly
enable the controller:

```yaml
ccd:
  decentralised-runtime:
    noc:
      enabled: true
```

## Case views

Services must provide a [`CaseView<CaseType, StateEnum>`](../sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/CaseView.java) implementation per case type.

Your CaseView is the mechanism through which CCD accesses your case data: CCD provides a case reference, and your view must return a result in the format defined by your CCD definition.

How your view does this is an implementation detail; it could load a JSON blob, enrich the existing blob, or compose it from a
fully structured set of tables; the CaseView is now an API contract rather than a literal data model.

Case views can also inject dynamically rendered HTML/Markdown at runtime, avoiding the need to store presentation
fragments in the database.

If configured in your CCD definition, the SDK computes and sets `SearchCriteria` for Global Search following CaseView loading, based on your CCD definition and the data returned by your view, which will subsequently be indexed into Elasticsearch. The SDK reads your CCD definition from its definition snapshots (see [Definition snapshots](#definition-snapshots)), so a case type with no snapshot gets no `SearchCriteria`.

> **Mandatory:** Every decentralised case type must have an associated `CaseView`. Register separate beans per case type;
> the runtime fails fast if it cannot match a case type to a view or if multiple views match the same case type.

## Data persistence

The runtime provides a data persistence layer to handle the functions previously performed centrally by CCD.

### case_data & metadata persistence

Case records are persisted and updated in the `ccd.case_data` table, including legacy JSON blobs and other case metadata.

### Event history

Snapshots are recorded in the `ccd.case_event` table upon conclusion of each case event.

### Event metadata

Decentralised services can set the event history summary and description from server-side event handling. This is useful
when the metadata should be derived from the selected case data rather than typed manually in XUI.

For an emulated AboutToSubmit callback:

```java
return AboutToStartOrSubmitResponse.<CaseData, State>builder()
    .data(caseData)
    .eventMetadata(EventMetadata.builder()
        .summary("Selected documents added")
        .description("Documents: application.pdf, evidence.pdf")
        .build())
    .build();
```

For a decentralised submit handler:

```java
return SubmitResponse.<State>builder()
    .eventMetadata(EventMetadata.builder()
        .summary("Selected documents added")
        .description("Documents: application.pdf, evidence.pdf")
        .build())
    .build();
```

`EventMetadata` is consumed by the decentralised runtime when it writes `ccd.case_event`. It is SDK-internal metadata and
is not included in the callback response JSON returned to CCD.

### Reading event history

Services can look up a case's events by injecting `CaseEventHistory` (in
`sdk/decentralised-runtime`). Use it rather than querying `ccd.case_event`, whose schema is internal to the SDK.

```java
@Autowired
private CaseEventHistory caseEventHistory;

// Every event on the case, most recent first
List<CaseHistoryEvent> history = caseEventHistory.eventMetadata(caseReference);

// Only the given event types, most recent first. No ids gives no events.
List<CaseHistoryEvent> notes = caseEventHistory.eventMetadata(caseReference, List.of("caseworker-add-note"));
```

Each `CaseHistoryEvent` carries the event's id, event id and name, the resulting state, its summary and description, when
it was recorded (an `Instant`) and the user it is attributed to, including any proxy. Only event metadata is read: the case data
stored with each event is never loaded, so lookups stay cheap however long the history is.

This is a system-level API: every event is returned with no access checks, unlike CCD's History, which filters events by
the user's security classification. A service that shows these events to users is responsible for authorising what each
user may see.

### Reading a case

Background code, such as a doc job handler, a scheduled task or a system event, can load a case as the service's own type
by injecting `CaseRepository` with the case type's case and state classes. No bean needs to be declared, and a service with
several case types injects one per case type.

```java
@Component
@RequiredArgsConstructor
class FinalDecisionNotifications {
  private final CaseRepository<CaseData, State> cases;

  void send(long caseReference) {
    CaseData data = cases.find(caseReference).orElseThrow().data();
  }
}
```

`find` returns what the case type's `CaseView` returns for the case, with its typed state and revision, or empty if
there is no such case. If the case's view does not produce the declared types it fails with an `IllegalStateException`. No lock
is taken; within a transaction, such as an event or a system event, it sees that transaction's writes. Each call costs what the
`CaseView` costs, and it must not be called from a `CaseView`. A view may depend on a bean that holds a repository, as long as
the view does not use it while presenting a case.

This is a system-level API: the case is returned with no access checks. A service that shows it to users is responsible for
deciding what each user may see.

### Optimistic locking of legacy JSON blobs

The SDK implements optimistic locking on the legacy JSON blob in `ccd.case_data` via the `version` column.

Concurrent changes to these blobs will be rejected as they are now by centralised CCD.

> Decentralised services are responsible for implementing appropriate concurrency controls for data persisted outside of this blob


### Idempotency

The SDK implements the required idempotency model for CCD's persistence API.

Completed requests are associated with their idempotency key in the `ccd.case_event.idempotency_key` column.

If an incoming request has already been processed, the runtime replays the stored response.

### SDK managed database schema

To fulfil the aforementioned responsibilities, the SDK provisions and manages a dedicated `ccd` schema within your application's database.

The SDK targets PostgreSQL 15 for the decentralised runtime. Service-owned databases should use PostgreSQL 15 as the supported baseline.

The SDK runs its Flyway migrations before the application's Flyway migrations. This allows an application-owned migration
to add service-specific indexes or constraints to SDK-managed tables while keeping the two migration histories separate.
Spring Boot `@JdbcTest`, `@DataJdbcTest`, `@DataJpaTest` and `@JooqTest` slices automatically include the same ordering,
so tests do not need to import the SDK Flyway auto-configuration explicitly.

An application that supplies its own `FlywayMigrationStrategy` takes ownership of migration execution and must preserve
the SDK-before-application ordering.

- `case_data` mirrors CCD’s `case_data` table, including metadata such as state, security classification, TTL and the JSON payload.
- `case_event` mirrors CCD’s `case_event` table and adds an idempotency key.
- `es_queue` tracks cases that require Elasticsearch indexing
- `message_queue_candidates` mirrors CCD’s Service Bus transactional outbox table.


```mermaid
erDiagram
    CASE_DATA {
        bigint reference PK
        bigint id
        int version
        timestamp created_date
        varchar jurisdiction
        varchar case_type_id
        varchar state
        jsonb data
        jsonb supplementary_data
        bigint case_revision
    }
    CASE_EVENT {
        bigint id PK
        bigint case_data_id FK
        timestamp created_date
        int case_type_version
        varchar event_id
        int version
        bigint case_revision
        varchar state_id
        varchar user_id
        jsonb data
        uuid idempotency_key
    }
    CASE_EVENT_AUDIT {
        bigint id PK
        bigint case_event_id FK
        uuid user_id
        jsonb data
    }
    ES_QUEUE {
        bigint reference FK
        bigint case_revision
        timestamptz enqueued_at
    }
    MESSAGE_QUEUE_CANDIDATES {
        bigint id PK
        bigint reference FK
        varchar message_type
        timestamp time_stamp
        timestamp published
        jsonb message_information
    }

    CASE_DATA ||--o{ CASE_EVENT : "case_data_id"
    CASE_EVENT ||--o{ CASE_EVENT_AUDIT : "case_event_id"
    CASE_DATA ||--o{ ES_QUEUE : "reference"
    CASE_DATA ||--o{ MESSAGE_QUEUE_CANDIDATES : "reference"
```

## Elasticsearch indexing

The SDK maintains a queue of cases requiring Elasticsearch indexing in `ccd.es_queue`. See [Elasticsearch indexing](./elasticsearch-indexing.md) for details.

- **Reindex helper:** `CaseReindexingService` (in `sdk/decentralised-runtime`) lets you count and enqueue cases modified since a given date. Autowire the bean and call `enqueueCasesModifiedSince(LocalDate)` to repopulate `ccd.es_queue` without bumping `case_revision`; the decentralised indexer uses `EXTERNAL_GTE` so same-revision rewrites are accepted while older revisions still conflict. A successful reindex automatically clears older `ccd.es_dead_letter_queue` rows for the same case reference and `index_id`.

To run the indexer in your application, declare it on `implementation` instead of `cftlibImplementation`:

```groovy
dependencies {
  implementation 'com.github.hmcts:ccd-runtime-indexing'
}
```

Configure the target cluster with `ELASTIC_SEARCH_HOSTS`; multiple hosts can be supplied as a comma-separated
list, for example `ELASTIC_SEARCH_HOSTS=http://es-1:9200,http://es-2:9200`.


## Transaction control

The SDK wraps every case event inside a database transaction covering:

- idempotency check and case-level lock acquisition
- Invocation of the AboutToSubmit callback (if defined)
- upsert of `ccd.case_data`
- insert into `ccd.case_event` (audit history)
- insert into the Elasticsearch queue table

The common transaction ordering lives in [`CaseEventTransactionCoordinator`](../sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/CaseEventTransactionCoordinator.java) and is used by both CCD submissions and [local system events](./system-events.md). If a concurrent update to `ccd.case_data` is detected, a `409 CONFLICT` is returned and the transaction rolls back, aligning behaviour with CCD.

### Case event hooks

A `CaseEventHook` bean runs inside every locally saved event, system events included, once the case row is written and before the event's audit snapshot is taken. It gets a `CaseEventContext`: the case reference, case type, jurisdiction, event id, audit record id and the case's new revision, which increases with every event.

```java
@Component
class CaseSummaryHook implements CaseEventHook {
    public void afterCaseEvent(CaseEventContext event) {
        summaries.queue(event.caseReference(), event.revision());
    }
}
```

A hook runs in the event's transaction under the case lock, so what it writes commits only if the event does. A hook that throws fails the event. Hooks read the case and write only their own tables; changing the case belongs in the submit handler. Replayed (idempotent) submissions do not run hooks. The [doc toolkit](./doc-toolkit/doc-toolkit.md) uses a hook to keep documents up to date with their case.

### After the commit

A submit handler can register work to run once its event has committed, before the response is returned, with `afterCommit(Runnable)`. Nothing runs if the event does not commit.

An action that throws fails the request although the event has committed, as any failure after the commit would. A retry with the same idempotency key returns the case as the event left it, without running the actions again.

A typical use is closing the Work Allocation task the user came from. The handler queues the task's completion in the event's transaction, so it is only sent if the event commits and is retried if sending fails, then waits for it after the commit, so the task has gone from the user's list when their page reloads:

```java
public record ReviewDecision(String taskId, boolean approved) {
}

private ExternalSubmitResponse<State> submit(ExternalSubmitRequest<ReviewDecision> submit) {
    ReviewDecision decision = submit.payload();
    reviews.record(submit.caseReference(), decision.approved());

    // Queued in the event's transaction: it exists only if the event commits.
    var completion = taskCompletions.schedule(decision.taskId());

    // Once the event has committed, before the response: wait for the completion to be sent.
    submit.afterCommit(completion::await);

    return ExternalSubmitResponse.accepted("Review recorded", "Recorded a review decision");
}
```

A decentralised event's handler registers work the same way, through `EventPayload.afterCommit(Runnable)`.

## Supplementary data

Supplementary data operations are implemented and persisted in the `ccd.case_data` table via [`SupplementaryDataService`](../sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/SupplementaryDataService.java), using PostgreSQL’s JSON functions to apply `$set`/`$inc` style updates atomically.

## Definition snapshots

Global Search's `SearchCriteria` and message publishing both need your CCD definition at runtime. The SDK reads it from definition snapshots: one JSON file per case type, named after it, such as `CIVIL.json`. cftlib's `dumpCCDDefinitions` task writes them to `build/cftlib/definition-snapshots`: it starts your application with CCD, imports your definition and writes what CCD's definition store holds.

By default the SDK reads them from `build/cftlib/definition-snapshots`, relative to the application's working directory. Set `ccd.definition-snapshots.location` to read them from another Spring resource location:

```yaml
ccd:
  definition-snapshots:
    # Snapshots packaged into the jar, under definition-snapshots/
    location: classpath:definition-snapshots/
```

A test can point this at snapshots of its own in its test resources. A location that does not exist, or has no `.json` files, gives no snapshots.

## Message publishing to Azure Service Bus

Messaging is on by default: each event is written to the transactional outbox table, `message_queue_candidates`, based on your CCD definition, mirroring CCD's implementation.

The definition comes from the [definition snapshots](#definition-snapshots), which deployed services must ship. With messaging on, the application fails to start if there are no snapshots, and an event whose case type has no snapshot fails and rolls back rather than committing without its message.

A service that does not publish CCD messages must turn messaging off:

```yaml
ccd:
  messaging:
    enabled: false
```

The startup check is skipped for `generateCCDConfig`, cftlib tasks and Gradle `Test` tasks, which start the application before snapshots are written. The SDK plugin does this by setting `ccd.messaging.require-snapshots-on-startup` to false for those tasks.

The SDK's `ccd-servicebus-support` module provides:

- a `JmsTemplate` configured for Azure Service Bus
- a publisher governed by the `ccd.servicebus.*` properties. It runs on its own thread and sends case events as soon as they are committed, woken by PostgreSQL `LISTEN`/`NOTIFY` in the same way as the ES indexer. It also publishes every 10 seconds (`ccd.servicebus.poll-interval`), so a missed notification only delays a message until the next poll. Services do not need to configure a schedule
- a startup validator that simply opens a producer on the configured destination and closes it immediately.

Add it without a version; the SDK plugin's BOM supplies it:

```groovy
dependencies {
  implementation 'com.github.hmcts:ccd-servicebus-support'
}
```

This replaces the deprecated `ccd.caseEventServiceBus` flag.

The validator runs during application boot and fails the service fast if the topic does not exist or the supplied credentials lack `Send` rights.

Messages that are late being published are reported by [queue monitoring](queue-monitoring.md).

## Scheduled jobs and running several replicas

Several SDK modules run work from Spring's `@Scheduled`:

| Job | Module | Default schedule | Runs on |
|---|---|---|---|
| `TaskOutboxPoller` | `task-management` | every second | every replica; each claims a different batch |
| `RetainAndDisposeTask` | `decentralised-runtime` | 02:00 daily | one replica at a time (advisory lock) |
| `BankHolidaysRefresher` | `bank-holidays` | daily | every replica |

All of them, and any `@Scheduled` methods of your own, share the application's one task scheduler. Spring Boot gives it **one thread** unless you configure more, so a job that runs for a long time delays every other job on that replica. For example, a retain and dispose run that makes thousands of CCD calls stops task outbox publishing on its replica until it finishes. Service Bus publishing runs on its own thread and is not affected.

Give the scheduler a thread for each SDK job you use, plus your own:

```yaml
spring:
  task:
    scheduling:
      pool:
        size: 4
```

With `spring.threads.virtual.enabled: true` Spring Boot schedules on virtual threads instead, and this limit does not apply.

The task outbox and Service Bus publisher lock the rows they claim with `for update skip locked`, so adding replicas adds throughput. One replica's outbox throughput is roughly `task-management.outbox.poller.batch-size` (default 5) records per poll, and it sends them to Task Management one at a time.

A claimed outbox record belongs to its poller for `task-management.outbox.poller.processing-timeout` (default 5 minutes). The poller restarts that timeout just before it sends each record, so a slow record doesn't use up the time of the records after it. But a record still waiting in the batch when the timeout passes can be claimed by another replica. The first poller then skips it, so it isn't sent twice, but that replica's work on it was wasted. If the outbox builds a backlog, add replicas first. Raise the batch size only while a whole batch fits well within the processing timeout. The client uses Feign's default timeouts (10 seconds to connect, 60 to read), and a complete or cancel makes two calls. So when Task Management is slow, a batch of 5 can take over 10 minutes.

If a replica stops while it holds a batch, its unsent records are picked up when the processing timeout passes.

## External events

An external event is one a bespoke frontend, such as a citizen or judicial journey, drives through CCD's API.

External events may have bespoke payloads for both event start and event submission:

```java
// What the frontend is sent when it starts the event, and what it submits.
public record MakeOrderStart(String caseName, List<String> parties) {}
public record MakeOrderRequest(String orderType, String notes) {}

public static final ExternalEventId<MakeOrderStart, MakeOrderRequest> MAKE_ORDER =
    ExternalEventId.of("makeOrder", MakeOrderStart.class, MakeOrderRequest.class);

configBuilder.externalEvent(MAKE_ORDER, this::submit)
    .forStates(State.CASE_ISSUED)
    .name("Make an order")
    .grant(Permission.CRUD, UserRole.JUDGE)
    .onStart(this::start);

// Given the case reference and the user; answers the payload the frontend is sent.
private ExternalStartResponse<MakeOrderStart> start(ExternalStartRequest start) {
    return ExternalStartResponse.started(new MakeOrderStart(...));
}

// Given the case reference, the payload the frontend submitted and the user.
private ExternalSubmitResponse<State> submit(ExternalSubmitRequest<MakeOrderRequest> submit) {
    MakeOrderRequest order = submit.payload();
    ...
    return ExternalSubmitResponse.accepted("Order draft saved", "Saved an order as a draft");
}
```

The submit handler is required. It answers `accepted(summary, description)`, optionally `.movingTo(state)`, or `rejected(errors)`, which the frontend receives as a 422.

The start handler is optional. It answers `ExternalStartResponse.started(payload)` or `rejected(errors)`. Without one the event has no about-to-start callback and the frontend is sent no payload.

Both requests carry `user()`: the IDAM id and roles of the user driving the event, and their bearer token for the handler's calls to downstream services such as CDAM.

A handler rejects either by returning a rejection, or, from code below the handler where returning one is awkward, by throwing one:

```java
throw ExternalRejection.because("Choose an order type");
```

Both have the same effect: the frontend receives the errors, and a submission's database writes are rolled back.

The payloads travel in the case field named by `DecentralisedConfigBuilder.PAYLOAD_FIELD`, `sdkEventPayload`, which the SDK defines for the case type with create and read permission for the event's roles.

The frontend reads the start payload from that field of the start-event response, as a JSON string, and posts its own payload back in the same field. The SDK handles serialisation with the application's `ObjectMapper`.

Like decentralisedEvents, external events cannot mutate the `ccd.case_data.data` json blob column.

## Event submission flow

```mermaid
flowchart TB
  A["HTTP POST /ccd-persistence/cases<br/>ServicePersistenceController.createEvent"] --> LOCK["Acquire case-level UPDATE lock"]

  subgraph TX [DB transaction]
    LOCK --> LCK{Idempotency check<br/>Event already processed?}
    LCK -->|Already processed| HIT[[Replay prior response]]
    LCK -->|New request| HANDLER{Legacy or decentralised event?}

    HANDLER -->|decentralised| NEW["Run app submitHandler(...)"]
    HANDLER -->|legacy| LEG["run about-to-submit callback</br> (if defined)"]

    LEG --> SNAP["Filter @External fields"]
    SNAP --> BLOB["Update legacy case_data blob</br>(if changed)"]
    NEW --> UPS
    BLOB --> UPS["Upsert case<br/>update case metadata</br>increment case revision"]

    UPS --> VIEW["Load CaseView</br>compute & inject SearchCriteria</br>insert into ccd.case_event"]
    VIEW --> BUS["enqueue message_queue_candidates</br>(optional)"]
  end

  HIT --> HTTP200[[200 OK]]
  BUS -->|Legacy flow| SUBM["Run submitted callback</br>(if-defined)"]
  BUS -->|Decentralised flow| HTTP200
  SUBM --> HTTP200

  click A "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/ServicePersistenceController.java#L58" "ServicePersistenceController.java" _blank
  click C "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/CaseSubmissionService.java#L36" "CaseSubmissionService.java" _blank
  click LOCK "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/IdempotencyEnforcer.java#L31" "Acquire lock" _blank
  click LCK "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/IdempotencyEnforcer.java#L22" "IdempotencyEnforcer.lockCaseAndGetExistingEvent" _blank
  click NEW "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/DecentralisedSubmissionHandler.java#L27" "DecentralisedSubmissionHandler.apply" _blank
  click LEG "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/LegacyCallbackSubmissionHandler.java#L51" "LegacyCallbackSubmissionHandler.apply" _blank
  click SNAP "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/LegacyCallbackSubmissionHandler.java#L195" "snapshotWithFilteredFields" _blank
  click UPS "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/CaseDataRepository.java#L105" "CaseDataRepository.upsertCase" _blank
  click VIEW "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/CaseProjectionService.java#L52" "CaseProjectionService.load" _blank
  click AUD "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/AuditEventService.java#L67" "AuditEventService.saveAuditRecord" _blank
  click BUS "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/MessagePublisher.java#L79" "MessagePublisher.publishEvent" _blank
  click HANDLER "https://github.com/hmcts/dtsse-ccd-config-generator/blob/9fe79e8e30e98faf96dc3411d069b09a08a2a295/sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/CaseSubmissionService.java#L42" _blank
```
