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

If configured in your CCD definition, the SDK computes and sets `SearchCriteria` for Global Search following CaseView loading, based on your CCD definition and the data returned by your view, which will subsequently be indexed into Elasticsearch.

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

## Task lists

A decentralised event with many pages can be worked through as a task list on a case tab: sections the user enters in any order the rules allow, each with a status. Declare the sections on the event; the SDK generates the tab and the fields behind it, and the runtime keeps the user's answers as they move between pages.

```java
configBuilder.decentralisedEvent("makeClaim", this::submit, this::start)
    .forStates(State.Draft)
    .grant(Permission.CRU, UserRole.SOLICITOR)
    .taskList(t -> t.tab("nextSteps").submitSection("checkAndSubmit"))
    .fields()
    .section("aboutYou", "About you and your contact preferences", s -> s
        .group("1. Your claim")
        .entryPage(data -> data.isWales() ? "aboutYouWales" : "claimantInformation") // default: first shown page
        .completedBy("contactPreferences")       // default: last shown page; may depend on the data
        .appliesWhen(data -> true)               // default: always
        .requires("otherSectionId"))             // sections declared earlier
    .page("claimantInformation", this::midEvent)
    .mandatory(CaseData::getClaimantName)
    .page("contactPreferences")
    .optional(CaseData::getContactEmail)
    .section("checkAndSubmit", "Check your answers and submit", s -> s.group("2. Submit"))
    .page("statementOfTruth")
    .mandatory(CaseData::getStatementOfTruth);
```

A section is Not available yet until the sections it requires have every question they show answered, Available until a question is answered, In progress until every question is answered and one of its `completedBy` pages has been saved, then Done. The submit section waits for every other section that applies to be Done, and the event cannot be submitted until they are. A section whose pages are all hidden for the current answers does not apply: it has no row on the tab, is ignored by `requires`, and does not hold up the submit.

The declaration is checked when the definition is generated, and the build fails when:

- the task list names no tab, has no section, or a section has no pages or an ID that is not letters and digits, optionally joined by hyphens;
- a section is declared twice or its pages are not contiguous, a page belongs to two sections or to none, or an event declares `section(...)` without `taskList(...)`;
- two sections of one event have IDs that are the same once camel-cased, such as `about-you` and `aboutYou`, or a section ID is used by another task list event of the case type;
- a generated field ID clashes with another task list event's, or with a case field;
- a completing page is not one of the section's pages; a `requires` names the section itself, an unknown section or one declared later; the submit section is not a declared section;
- a page or field show condition is one the SDK's `ShowConditionEvaluator`, which follows Manage Case's parser, cannot read;
- the event is external, is not decentralised, or creates the case, so its pages have no case to save progress on;
- a page has a mid-event callback URL, or the event an about-to-start callback URL, which bypass the SDK so progress could never be saved or brought back at start; use a handler instead.

A condition on case metadata such as `[STATE]` is evaluated against the case's state, reference, case type and jurisdiction; a condition on metadata the runtime does not hold, such as a date, is treated as true.

The results of `entryPage(Function)` and `completedBy(Function)` depend on the data, so they are checked at runtime, not when the definition is generated. An entry page that is not a page of the section, `null` included, is replaced by the section's first shown page, and a completing page that is not in the section is ignored; both are logged as warnings. A declared completing page that is hidden does not count; when every declared one is hidden, the last shown page of the section completes it.

### Generated definition

For each task list event the generator adds, on the tab named in `taskList(...)` (created when the service has not declared it, with a show condition that holds only while a task list is shown for the case, and a single tab for every user; only the roles granted on the task list events, history-only roles excluded, are given read on its generated fields, so CCD drops the tab for everyone else; a tab the service declared keeps its own roles and condition):

- a label for each status of each section, shown by a show condition on the section's status field, so Manage Case can translate the fixed text. The link is `/cases/case-details/<jurisdiction>/<caseType>/${[CASE_REFERENCE]}/trigger/<event>/<event>${<section>EntryPage}`;
- a heading for each `group(...)`, shown only while at least one section of the group, which runs to the next named group, has a status (`<section>Status="*"`, joined with `OR`), so a group whose sections do not apply shows no heading;
- hidden case fields `<section>Status`, `<section>EntryPage` and `<event>TaskListShown`, for which `TaskListTab.notShownCondition(eventId)` returns the condition `<event>TaskListShown!="Yes"` that a service uses to hide wording that stands in for the task list. A section ID such as `about-you` is written `aboutYou`. Section IDs name case fields, so the generated IDs must be unique across a case type's task list events, after camel-casing, and must not clash with a case field.
- Label IDs are `taskList_<section>_<status>` and `taskList_<section>_group`, with the section written as in the field IDs. CCD allows a case field ID 70 characters, so the build fails with the ID named when a generated ID is longer; shorten the event or section ID.
- On a tab the service declared, the labels follow the tab's own fields. To place them among those fields, add `.taskList("<eventId>")` to the tab builder at the point the list should appear; the build fails when no task list event with that id uses the tab.

Every page of the event gets a mid-event callback, served by the SDK, that saves progress.

### Runtime

The service provides a draft store, which the runtime uses for every task list event:

```java
@Component
class ClaimDraftStore implements TaskListDraftStore {
    Optional<String> load(long caseReference, String eventId) { ... }          // the draft as JSON
    void patch(long caseReference, String eventId, TaskListDraftChanges changes) { ... }
    void reset(long caseReference, String eventId) { ... }
}
```

A draft is one JSON object of case data keys with the saved pages under `savedPageIds`. `patch` receives the keys to set whole and to remove and the pages to record or withdraw; `patch` must be atomic per draft, so two concurrent patches both take effect with no lost update. A store that keeps the document as one value reads it, calls `changes.applyTo(existing)` and writes the result in one transaction that locks the row (`SELECT ... FOR UPDATE`), or writes with a version check and repeats the read, apply and write when another patch got in first; `applyTo` has no side effects, so repeating it is safe. The store reads the current user or organisation from the service's own context to choose the draft.

With a task list event, the runtime:

- at start, mid-event and submit, puts the saved draft underneath the payload, because Manage Case sends only the pages the user visited in the session. The draft wins for the answers the user can give; a key the user cannot answer, such as one a callback wrote, keeps the stored case's value when it has one. The answers of pages whose show condition is false are left out (at submit, every hidden page's answers, stored values included);
- after each page's handler, writes back what changed, records the page as saved unless its handler returned errors (warnings do not stop it: CCD holds the user at the page itself until they acknowledge them), replaces the page's own answers whole, removes those the user emptied or a callback cleared, and withdraws the confirmation of the page's section when an earlier answer in it changed;
- when the case is viewed in a state the event can start from, works out each section's status from the answers and saved pages and fills the generated fields;
- refuses a submission with the submit section's error until every section that applies is Done, and discards the draft once a successful submission has committed, so a rollback leaves it.

A service tunes this with a `TaskListHooks<CaseData>` bean, every method of which is optional: `usesTaskList(caseReference, eventId)` to switch the task list off for some users (for example citizens), `deriveRouting(data)` to work out the flags its callbacks set and show conditions read, `ignoredDraftKeys(draft)` for keys that are routing rather than answers, `completesEvent(data)` to tell a final submission from a save for later, and `submitWithoutDraftAllowed(caseReference, eventId, data)` (or the data-only form) to let a completing submission through when the event has no draft or an empty one, as for a service that submits the event from an API with the full payload. Without it such a submission is held to the task list. As an empty draft counts as none, a service that must refuse a stale submit after it emptied the draft decides from its own store in this hook, for example allowing only when no draft row has ever existed for the case and event. `EventPages.pageLabel(pageId)` gives the label a page declares with `pageLabel(...)`. A draft with no `savedPageIds` has no progress. A hooks bean must be a class implementing `TaskListHooks<CaseData>` (or override `caseTypeIds()`), and only one may be for each case type; otherwise the first use fails with an error naming the bean. A draft with no answers and no saved pages, empty or missing, is treated as no draft. If the draft store fails when the draft is discarded after the commit, the failure is logged and the request still succeeds; the leftover draft is harmless.

### Summary page, start again and wording

Three options of `taskList(...)` are opt-in. Manage Case's own check your answers page lists only the pages visited in the current session, so a task list event needs a summary of its own, and a user who has saved answers needs a way to delete them.

```java
.taskList(t -> t
    .tab("nextSteps").submitSection("checkAndSubmit")
    .summaryPage("checkAnswers", "Check your answers", "Check your answers before you continue to the statement of truth.")
    .summaryUnavailable("<p class=\"govuk-body\">Your answers cannot be shown right now.</p>")
    .startAgain("Start again", "Start your claim again",
        "If you start again, all the answers you have given so far will be deleted. You cannot undo this.",
        "Do you want to delete your answers and start again?", "Continue")
    .intro("Provide more details about your claim", "Your answers will be saved from this point.",
        "Resume claim", "You've already answered some questions about this claim.")
    .cancelLink("Cancel", "/cases"))
```

All the wording comes from the service. The older `tab.taskList(eventId)` marker on a declared tab still places the list, and the three options' labels go round it.

**Summary page.** `summaryPage(pageId, label, intro)` adds a read-only page as the first page of the submit section; `summaryPage(sectionId, pageId, label, intro)` opens the named section instead. The page holds a hidden text field `<event>Summary`, a label for the intro and a label `${<event>Summary}`. The page ID must not be a page the event declares. The page has the show condition `<event>Summary="*"`, so it is shown only once the runtime has filled the summary, and not, empty, when the service turns the task list off for a user. The runtime fills the field with GOV.UK summary-list HTML when the event starts and when the user continues from a page that can come directly before the summary page: the page before it, and the pages before that for as long as the pages between have a show condition and so may be hidden. The summary groups the answers by section in declared order and lists only shown pages and the editable questions with an answer; questions are labelled as their page asks them, with `${field}` placeholders replaced, a question without a label takes its page's `pageLabel`, and everything is HTML-escaped. It is worked out from the saved draft merged over the case, with the routing the service derives, as the statuses are. Values are formatted by type: Yes or No, enums (`HasLabel` gives the label), dates, money (`@CCD(typeOverride = MoneyGBP)`), addresses, dynamic lists, collections, documents, and the members of a complex as rows of their own. A summary that cannot be built is logged (the exception class only, as its message can quote answers) and the field is set to empty, which hides the page and replaces a summary kept from an earlier page; `summaryUnavailable(html)` on the task list builder sets HTML (not escaped) that the field holds instead, so the page is still shown. The build fails when `summaryUnavailable` is set without a summary page. A service writes an answer itself with `TaskListHooks.formatSummaryValue(SummaryField field, JsonNode value)`, which returns plain text that the SDK escapes (a new line becomes a line break), and an empty result leaves the answer to the SDK. `SummaryField` gives the dotted `id` (a complex member is `parent.member`), the Java `type` as a Jackson `JavaType` and the `member` (the case data's field or getter, an `AnnotatedElement`), so a service can read its own annotations such as `@JacksonMoneyGBP`. The hook is also called for each item of a collection, whatever the item is, after the call for the whole collection: the `id` and `member` are the collection's, `type` is the type of its items and `item` is true, which tells it from the call for the whole collection. `money` is true for a member declared `@CCD(typeOverride = MoneyGBP)`. Text it returns for an item stands in for that item, and items that mix such text with nested lists are shown as separate blocks. The shorter `formatSummaryValue(String fieldId, JsonNode value)` is what the longer one calls by default. `SummaryValues.isAddress(JsonNode)` and `SummaryValues.ADDRESS_PARTS` tell an address from another complex, as the SDK does. The summary field is never saved in the draft, and like the other generated fields it is removed from the case data a callback or handler is given and ignored when reading it.

**Start again.** `startAgain(linkText, eventName, warning, question)` adds a decentralised event `<event>StartAgain` for the same states as the task list event, hidden from the next step list, with one page holding the warning and a mandatory Yes or No field `<event>StartAgainConfirm`. The event name is at most 30 characters. By default the event has the grants of the task list event's roles that are not history-only and whose grant includes C, so a read-only role gets none; `startAgainRoles(HasRole...)` limits it to the roles named instead, each of which must meet the same rule, so a role the service does not want asked the question, such as a citizen, never gets it. Only the roles of the event read the tab's link to it. `startAgain(linkText, eventName, warning, question, endButtonLabel)` also sets the label of the event's end button, which is "Save and continue" otherwise. On a Yes the runtime calls `TaskListDraftStore.reset(caseReference, eventId)` for the task list event in the event's submit handler, so a failing store fails the event and Manage Case shows an error instead of saying the answers were deleted; on a No it does nothing. A Yes is refused with the error "You cannot start this again", and nothing is reset, when `TaskListHooks.usesTaskList` is false for the user. The case's state is unchanged and the answer is not kept in the event data. The tab gets a link to the event, shown while any section is In progress or Done.

**Intro and cancel link.** `intro(startHeading, startText, resumeHeading, resumeText)` adds a heading and text above the list, the first while no section is In progress or Done and the second after. `cancelLink(text, href)` adds a link below the list, shown whenever the task list is. They, and the start again link, are shown by the hidden field `<event>TaskListStarted`, which holds Yes once any section is In progress or Done and No before, because a show condition naming every section could outgrow the 1000 characters CCD allows.

The build also fails when the summary page names a section that is not declared, or the event has none to default to; when the generated IDs are longer than 70 characters or clash with a case field or another event; when the start again event name is too long; or when the service already declares an event `<event>StartAgain`.

Not covered: Welsh translation of the labels beyond their being fixed text, and of the wording the service supplies.

## Supplementary data

Supplementary data operations are implemented and persisted in the `ccd.case_data` table via [`SupplementaryDataService`](../sdk/decentralised-runtime/src/main/java/uk/gov/hmcts/ccd/sdk/impl/SupplementaryDataService.java), using PostgreSQL’s JSON functions to apply `$set`/`$inc` style updates atomically.

## Message publishing to Azure Service Bus

Messaging is on by default: each event is written to the transactional outbox table, `message_queue_candidates`, based on your CCD definition, mirroring CCD's implementation.

The definition comes from the snapshots in `build/cftlib/definition-snapshots`, which deployed services must ship in their image. With messaging on, the application fails to start if there are no snapshots, and an event whose case type has no snapshot fails and rolls back rather than committing without its message.

A service that does not publish CCD messages must turn messaging off:

```yaml
ccd:
  messaging:
    enabled: false
```

The startup check is skipped for `generateCCDConfig`, cftlib tasks and Gradle `Test` tasks, which start the application before snapshots are written. The SDK plugin does this by setting `ccd.messaging.require-snapshots-on-startup` to false for those tasks.

The SDK's `ccd-servicebus-support` module provides:

- a `JmsTemplate` configured for Azure Service Bus
- a scheduled publisher (`CcdCaseEventScheduler`) governed by the `ccd.servicebus.*` properties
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
| `CcdCaseEventScheduler` | `ccd-servicebus-support` | every 10 seconds | every replica; each claims different cases |
| `RetainAndDisposeTask` | `decentralised-runtime` | 02:00 daily | one replica at a time (advisory lock) |
| `BankHolidaysRefresher` | `bank-holidays` | daily | every replica |

All of them, and any `@Scheduled` methods of your own, share the application's one task scheduler. Spring Boot gives it **one thread** unless you configure more, so a job that runs for a long time delays every other job on that replica. For example, a retain and dispose run that makes thousands of CCD calls stops task outbox and Service Bus publishing on its replica until it finishes. If Task Management is slow, the outbox poller does the same to Service Bus publishing.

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
