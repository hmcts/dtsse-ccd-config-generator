# CCD Config Generator ![Java CI](https://github.com/hmcts/dtsse-ccd-config-generator/actions/workflows/gradle.yml/badge.svg?branch=master) ![GitHub tag (latest SemVer)](https://img.shields.io/github/v/tag/hmcts/dtsse-ccd-config-generator?label=release)

Write CCD configuration in Java.

### Table of contents
* [Why](#why)
* [Architecture overview](docs/architecture.md)
* [Local development (this repository)](#local-development-this-repository)
* [Requirements](#requirements)
* [Installation](#installation)
  + [SDK libraries](#sdk-libraries)
  + [Config generation](#config-generation)
* [Getting started](#getting-started)
  + [Setting up the case type](#setting-up-the-case-type)
  + [Setting up the model](#setting-up-the-model)
  + [Setting up case states](#setting-up-case-states)
  + [Setting up user roles](#setting-up-user-roles)
  + [Adding events](#adding-events)
  + [Configuring the work basket and search fields](#configuring-the-work-basket-and-search-fields)
  + [Adding tabs](#adding-tabs)
* [Permissions](#permissions)
  + [Events](#events)
  + [Fields](#fields)
  + [States](#states)
  + [Case type (shuttering)](#case-type-shuttering)
  + [Service notice banner](#service-notice-banner)
  + [Role to access profile mappings](#role-to-access-profile-mappings)
  + [Case role jurisdiction](#case-role-jurisdiction)
* [Unwrapped types](#unwrapped-types)
  + [Permissions](#permissions-1)
  + [Lombok](#lombok)
  + [Jackson configuration](#jackson-configuration)
* [Customising the generated JSON](#customising-the-generated-json)
* [Documentation](#documentation)
* [Reference projects](#reference-projects)
* [Where to get help](#where-to-get-help)
* [Contributing](#contributing)
  + [Using a local SDK build in another project](#using-a-local-sdk-build-in-another-project)

## Why

* Compile-time type checking & auto-refactoring for CCD configuration
* Auto-generation of CCD schema based on your existing Java domain model (CaseField, ComplexType, FixedList etc)
* Avoid common CCD configuration mistakes with a simplified API
* Your application's code as the single source of truth
* Less boilerplate code with inline event callbacks

[Video guide](https://www.youtube.com/watch?v=sJfVXC6ihJU&list=PLrBWj5Zm4IGFwqewMqrMwQOkhMMDd5Tu4)

For a map of the repository's main parts and how they relate, see the [architecture overview](docs/architecture.md).

## Local development (this repository)

You need:

* Java 21. The Gradle wrapper fetches Gradle itself.
* Docker, for the local CCD stack (`bootWithCCD`) and the Testcontainers-based tests.
* SSH access to GitHub: most submodules under `test-projects/` use `git@github.com:` URLs.
* Node 26 (the version CI uses) for the frontend packages. `./gradlew check` runs `:ui-component-lib:check`
  and `:docweave:check`, which need it.
* Optional: Ghostscript (`GhostscriptCrossCheckTest` is skipped without it) and the PostgreSQL client tools
  (`verifyCcdMigration`).

`./gradlew check` is the full suite, including the consumer services under `test-projects/`. For a change
to the SDK alone, `./gradlew :sdk:check` is much quicker.

Clone with submodules, then bring up the local CCD stack from the e2e project:

```bash
git clone --recursive git@github.com:hmcts/dtsse-ccd-config-generator.git
cd dtsse-ccd-config-generator
./gradlew e2e:bootWithCCD
```

If you already cloned without submodules:

```bash
git submodule update --init --recursive
```

### Manage Cases GOV.UK shell (frontend demo)

After installing package deps once (`cd frontend/ui-component-lib && npm ci`),
you can start the ui-component-lib migration shell from the **repository root**:

```bash
npm start       # one-shot build + http://localhost:3001/cases
npm run dev     # watch rebuild + auto-restart (preferred while iterating)
```

See [`frontend/ui-component-lib/README.md`](frontend/ui-component-lib/README.md)
and [`frontend/AGENTS.md`](frontend/AGENTS.md).

## Requirements

* Gradle 8.14.5 or later for Spring Boot 4 (this repository uses 8.14.9)
* Java 21

## Versions and branches

| Branch | Releases | Spring Boot |
|---|---|---|
| `master` | 8.x | 4 |
| `7.x` | 7.x | 3 |

New work goes to `master`. Fixes that services still on Spring Boot 3 need are also made on `7.x`. A
doc-toolkit change that alters rendered output must go to both (see [AGENTS.md](AGENTS.md)).

Services moving to Spring Boot 4 should follow the
[Spring Boot 4 upgrade guide](docs/upgrading-to-spring-boot-4.md). It covers the required Jackson 2
configuration and the JSON contract issues found while upgrading the reference services.

## Installation

### Add HMCTS Azure Artifacts as a Gradle plugin repository

The plugin is hosted on [Azure Artifacts](https://hmcts.github.io/cloud-native-platform/common-pipeline/publishing-libraries/java.html) so you must add the following to your project's `settings.gradle`;

```gradle
pluginManagement {
    repositories {
        gradlePluginPortal()
        maven {
            url 'https://pkgs.dev.azure.com/hmcts/Artifacts/_packaging/hmcts-lib/maven/v1'
        }
    }
}
```

Add the plugin to your `build.gradle` file in the project containing your Java domain model:

```groovy
plugins {
  id 'hmcts.ccd.sdk' version '[latest version at top of page]'
}
```

And set the destination folder for the generated config

```groovy
ccd {
  configDir = file('build/ccd-definition')
}
```

### SDK libraries

Declare optional SDK libraries in `dependencies`, without versions. The plugin imports
`com.github.hmcts:ccd-sdk-bom` at the plugin's version into `implementation`, `configGeneration`, and
`cftlibImplementation` when the cftlib plugin is applied. The generator itself is added automatically.

For example, to run decentralised persistence, indexing and Service Bus publishing in your application:

```groovy
dependencies {
  implementation 'com.github.hmcts:decentralised-runtime'
  implementation 'com.github.hmcts:ccd-runtime-indexing'
  implementation 'com.github.hmcts:ccd-servicebus-support'
}
```

Only declare the libraries you need, including `ccd-data-migration-support` when using
`CcdDataMigrationTask`; `decentralised-runtime` does not bring it in. The BOM also covers
`ccd-config-generator`, `ccd-sdk-test-support`, `task-management`, `doc-toolkit`, `docweave`,
[`bank-holidays`](docs/bank-holidays.md) and [`job-utils`](docs/job-utils.md).
It supplies version constraints, not forced versions: normal Gradle conflict resolution still applies.

After completing a CCD data migration, follow the
[CCD data migration cleanup guide](docs/ccd-data-migration-cleanup.md) to remove migration-only FDW access.

If indexing should run only in the local cftlib stack, use this instead of the indexer's `implementation` declaration:

```groovy
dependencies {
  cftlibImplementation 'com.github.hmcts:ccd-runtime-indexing'
}
```

Declaring `decentralised-runtime` on `implementation` (or `runtimeOnly`) also enables the plugin's
decentralised cftlib configuration and Elasticsearch client compatibility constraint. It does not automatically
add an indexer; declare one on the appropriate configuration as shown above.

The old `ccd.decentralised`, `ccd.runtimeIndexing` and `ccd.caseEventServiceBus` flags still work but log
deprecation warnings during Gradle configuration. Replace enabled flags with the dependency declarations above
and remove disabled flags. When replacing `decentralised = true` with runtime indexing disabled, also add the
`cftlibImplementation` indexer dependency if you use cftlib; this preserves the old local indexing behaviour.

The decentralised indexer uses PostgreSQL `LISTEN`/`NOTIFY` for low latency indexing,
with `ccd.sdk.decentralised.poll-interval-ms` as a fallback.

Set `ELASTIC_SEARCH_HOSTS` to the Elasticsearch HTTP endpoint or a comma-separated list of endpoints. For example:
`ELASTIC_SEARCH_HOSTS=http://es-1:9200,http://es-2:9200`.

The indexer is enabled by default. To leave the runtime indexing library on the classpath while temporarily
disabling the decentralised Elasticsearch indexer, set
`CCD_SDK_DECENTRALISED_ES_INDEXER_ENABLED=false`.

### Config generation

The `generateCCDConfig` task generates the configuration in JSON format to the configured folder:

```shell
./gradlew generateCCDConfig
or
./gradlew gCC
```

If you need libraries that are only required when producing configuration artefacts, add them to the `configGeneration` configuration. These dependencies are available to `generateCCDConfig` without polluting your application's runtime classpath:

```groovy
dependencies {
  configGeneration 'com.example:ccd-config-support:1.2.3'
}
```

Once created it can be converted to an XLSX by using the [ccd-definition-processor](https://github.com/hmcts/ccd-definition-processor/):

```shell
mkdir -p build/xlsx
docker run --pull always --user $UID --rm \
  -v "$PWD/build/ccd-definition:/tmp/ccd-definition" \
  -v "$PWD/build/xlsx:/tmp/xlsx" \
  hmctspublic.azurecr.io/ccd/definition-processor:latest \
  json2xlsx -D /tmp/ccd-definition -o /tmp/xlsx/ccd-definition.xlsx

```
## Getting started

The generator is configured by providing one or more implementations of the [CCDConfig](sdk/ccd-config-generator/src/main/java/uk/gov/hmcts/ccd/sdk/api/CCDConfig.java) interface.

### Setting up the case type

```java
@Component
public class MyConfig implements CCDConfig<CaseData, State, UserRole> {

  @Override
  public void configure(ConfigBuilder<CaseData, State, UserRole> builder) {
    builder.caseType("MY_CASE_TYPE", "My Case Type", "Case type description");
    builder.jurisdiction("MY_JURISDICTION", "Jurisdiction", "Jurisdiction description");
    builder.hmctsServiceId("ABA1");
    builder.setCallbackHost(System.getenv().getOrDefault("API_URL", "http://localhost:4013"));
  }

}
```

For decentralised services using their own database for data persistence,
`hmctsServiceId("ABA1")` sets supplementary data key `HMCTSServiceId` to 'ABA1' and indexes it into Elasticsearch
for global search.

`builder.enableForDeletion()` sets the CaseType sheet's `EnableForDeletion=Y`, and
`builder.jurisdictionShuttered()` sets the Jurisdiction sheet's `Shuttered=Y`. Neither is consumed
by CCD at runtime today; both are definition-time flags carried for tooling/migration parity. This
is unrelated to [shuttering](#case-type-shuttering), which is the mechanism that actually restricts access.

`builder.printableDocumentsUrl(url)` sets the CaseType sheet's `PrintableDocumentsUrl` column, the
webhook the definition store calls to obtain a printable representation of a case. Omitted (the
default) leaves the column unset, matching output produced before this option existed.

The implementation of `CCDConfig` should reference three classes: one for the model, one for the states and one for the user roles. These are typically named: CaseData, State and UserRole.

### Setting up the model

The case fields and complex types are derived from a top level class, usually called `CaseData`.

This example has a single field `applicantName` and a label defined for that field:

```java
public class CaseData {

  @CCD(
    label = "Applicant name"
  )
  private String applicantName;
}
```

There are number of predefined types in CCD that are included in the library, such as a `YesOrNo` field:

```java
  @CCD(
    label = "They have agreed to receive notifications by email"
  )
  private YesOrNo agreedToReceiveEmails;
```

See [in-built types](sdk/ccd-config-generator/src/main/java/uk/gov/hmcts/ccd/sdk/type) for a complete list.

`FieldType` also covers base types the definition-store importer accepts but that only appear via
`typeOverride`, such as `WaysToPay`, `CaseHistoryViewer`, `AddressUK`/`AddressGlobal`/`AddressGlobalUK`,
`DateTime`, `Number`, `Fee`, `Organisation`, `OrganisationPolicy` and `ChangeOrganisationRequest`.
`JudicialUser` and `CaseQueriesCollection` are predefined complex types (like `CaseLink` or
`Document`) — reference `uk.gov.hmcts.ccd.sdk.type.JudicialUser` or
`uk.gov.hmcts.ccd.sdk.type.CaseQueriesCollection` as a field's Java type directly rather than
using `typeOverride`.

It is also possible to override the Java type for a CCD specific one. For example, a `String` that should be an `Email` type in CCD:

```java
  @CCD(
    label = "Applicant email address",
    typeOverride = Email
  )
  private String applicantEmail;
```

For rich text stored as an HTML string, use `FieldType.RichTextArea`:

```java
  @CCD(label = "Notes", typeOverride = FieldType.RichTextArea)
  private String notes;
```

A common pattern is to use a Java enum to represent a fixed list

```java
  @CCD(
    label = "Application type",
    typeOverride = FixedList,
    typeParameterOverride = "ApplicationType"
  )
  private ApplicationType applicationType;
}
```

Where `ApplicationType` is an enum that implements `HasLabel`:

```java
public enum ApplicationType implements HasLabel {
  @JsonProperty("soleApplication")
  SOLE_APPLICATION("Sole Application"),

  @JsonProperty("jointApplication")
  JOINT_APPLICATION("Joint Application");

  private final String label;
```

It is possible to add your own Java models as complex types:

```java
  private Application application;
```

Note that the property definition doesn't always require the `@CCD` annotation. All fields in the CaseData class will be added to the definition.

```java
public class Application {
  @CCD(label = "Date submitted")
  @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSS")
  private LocalDateTime dateSubmitted;
}
```

`LocalDateTime` classes are mapped to the CCD `DateTime` type so the complex type `Application` will have a single `DateTime` field.

### Setting up case states

The case states are implemented by an enum:

```java
public enum State {
  @CCD(
    label = "Holding",
    hint = "### Case number: ${[CASE_REFERENCE]}\n ### ${applicant1Name}\n"
  )
  Holding,

  @CCD(
    label = "Submitted",
    hint = "### Case number: ${[CASE_REFERENCE]}\n ### ${applicant1Name}\n"
  )
  Submitted;
}
```

By default the state's `Description` column is the same as its `Name` (i.e. `label`). Set
`@CCD(description = ...)` on the constant to give it a distinct `Description`:

```java
public enum State {
  @CCD(label = "Holding", description = "Case is on hold pending payment")
  Holding;
}
```

### Setting up user roles

The `UserRole` class should implement `HasRole` and define all the user roles that are relevant to the case type (both user and case roles).

```java
public enum UserRole implements HasRole {

  CASE_WORKER("caseworker", "CRU"),
  SOLICITOR("caseworker-solicitor", "CRU"),
  CASE_ACCESS_ADMINISTRATOR("caseworker-caa", "CRU"),
  CITIZEN("citizen", "CRU"),
  APPLICANT_1("[APPONE]", "CRU"),
  APPLICANT_2("[APPTWO]", "CRU"),
  CREATOR("[CREATOR]", "CRU"),

  @JsonValue
  private final String role;
  private final String caseTypePermissions;

}
```

The `caseTypePermissions` determine the user's access to the case type and can be overridden in order to implement [shuttering](#case-type-shuttering).

### Adding events

Events can be added by any class that implements `CCDConfig` and they should be defined as spring @Components which will be autowired at runtime.

```java
@org.springframework.stereotype.Component
public class MyConfig implements CCDConfig<CaseData, State, UserRole> {

  @Override
  public void configure(ConfigBuilder<CaseData, State, UserRole> builder) {
    builder.event("submit")
      .forStateTransition(State.Holding, State.Submitted)
      .grant(Permission.CRU, UserRole.APPLICANT_1)
      .aboutToSubmitCallback(this::aboutToSubmit)
      .fields()
        .label("labelSubmitApplicant", "## A heading in XUI")
        .mandatoryWithLabel(CaseData::getName, "Applicant name")
        .optionalWithLabel(CaseData::getEmail, "Applicant email")
        .complex(CaseData::getApplication)
          .mandatory(Application::getSubmittedDate)
          .done()
        .readonly(CaseData::getApplicationType)
    ;
  }

  // Callbacks are defined as method references
  private AboutToStartOrSubmitResponse<CaseData, State> aboutToSubmit(
    CaseDetails<CaseData, State> caseDetails,
    CaseDetails<CaseData, State> caseDetailsBefore) {
    //... validate/modify case data before save
  }
}
```

When you need to bind a collection of CCD `ListValue<T>` within an event page, use the `.list(CaseData::getSomeList)` helper. It unwraps the `ListValue` wrapper, so you can continue with `.complex(Item::getSomething)` or `.optional(Item::getFlag)` against the item type.

Callbacks are references to methods. The CCD Config Generator runtime library will handle the routing and execution of event callbacks.

An event can be marked significant on the CaseEvent sheet with `.significant()`:

```java
  builder.event("submit")
    .forStateTransition(State.Holding, State.Submitted)
    .significant()
    ...
```

This sets `SignificantEvent=Y`. It isn't consumed by CCD at runtime; it's a definition-time marker some services use in their own tooling.

An event can allow the caseworker to save a partial submission and resume it later with `.canSaveDraft()`:

```java
  builder.event("create")
    .initialState(State.Open)
    .canSaveDraft()
    ...
```

This sets `CanSaveDraft=Y`. The definition-store importer only allows this on create events (those with no pre-state); setting it on an event with a pre-state fails validation on import.

A field placed on an event can set `ShowSummaryContentOption` — its display order within the event's check-your-answers summary — with `.showSummaryContentOption(n)`, and `NullifyByDefault` — clear the field on submit unless a value is provided — with `.nullifyByDefault()`:

```java
  builder.event("create")
    ...
    .fields()
      .optional(CaseData::getInternalNote)
      .showSummaryContentOption(1)
      .optional(CaseData::getStaleFlag)
      .nullifyByDefault()
    ;
```

The definition-store importer rejects `NullifyByDefault=Y` together with a `DefaultValue` on the same field.

#### Overriding complex-type members on an event

`.complex(getter)` opens a complex field for a specific event and lets you override its members with `.mandatory`/`.optional`/`.readonly`. Each override becomes an `EventToComplexTypes` row keyed by the member's `ListElementCode` (dotted for nested members, e.g. `address.postcode`), letting you re-label, re-hint and conditionally show a member within that event only.

Members carry their per-event label and hint fluently with `.eventLabel(...)` and `.eventHint(...)` — the `EventElementLabel` and `EventHintText` columns — and a show condition via the existing positional argument:

```java
  builder.event("create")
    ...
    .fields()
      .complex(CaseData::getContact)
        .mandatory(Contact::getName)
          .eventLabel("Your full name")
        .optional(Contact::getEmail, "contactName=\"*\"")
          .eventLabel("Your email")
          .eventHint("We only use this to contact you")
        .complex(Contact::getAddress)
          .optional(Address::getPostcode)
            .eventLabel("Postcode")
            .pageId("2")
          .done()
        .done()
    ;
```

`.eventLabel`/`.eventHint` are the fluent equivalents of the trailing label/hint arguments on the positional `.optional`/`.mandatory` overloads, reachable without also threading a show condition or default value — and, unlike those overloads, available on `.readonly` too. `RetainHiddenValue` is carried through from the member's `retainHiddenValue` flag.

`.pageId(...)` sets the member row's `PageID`. The definition-store `EventToComplexTypes` parser does not read `PageID`, so this value does not change how CCD renders the member — it exists purely so a hand-authored definition carrying `PageID` on member rows round-trips through the SDK byte-for-byte. Rarely used columns not read by that parser (`SecurityClassification`, `Publish`, `ShowSummaryChangeOption` — each under ~1.5% of observed member rows) are intentionally left as raw passthrough rather than given SDK setters.

#### Per-field defaults and hidden-value retention

A field placed on an event can set its `CaseEventToFields.DefaultValue` to a raw string with
`.defaultValue(String)`, and can set `RetainHiddenValue=Y` — a value entered while the field is
visible survives it later being hidden by its show condition — with `.retainHiddenValue()`. Both
compose with every other fluent call, including `readonly`/`*NoSummary` field placements and any
`.publish(...)`/`.showSummaryContentOption(...)` calls on the same field:

```java
  builder.event("create")
    ...
    .fields()
      .optional(CaseData::getInternalNote, "otherField=\"*\"")
      .defaultValue("a literal default")
      .retainHiddenValue()
      .readonlyNoSummary(CaseData::getComputedNote)
      .caseEventFieldLabel("Computed note")
      .fieldShowCondition("internalNote=\"*\"")
    ;
```

`caseEventFieldLabel(String)`, `caseEventFieldHint(String)`, `fieldShowCondition(String)` and
`displayContextParameter(String)` are the same fluent, `lastField()`-style calls that set
`CaseEventFieldLabel`/`CaseEventFieldHint`/`FieldShowCondition`/`DisplayContextParameter` on the
field just placed — usable after any field-placement call, including `readonly`/`*NoSummary`
variants that return the `FieldCollectionBuilder` rather than the field itself.

### Configuring the work basket and search fields

There are five methods on the `ConfigBuilder` that allow the configuration of work basket input, work basket results, search input, search results and search cases fields. The first four share the same API:

```java
  builder.searchInputFields()
    .field(CaseData::getApplicationType, "Case type")
    .field(CaseData::getAgreedToReceiveEmails, "Agreed to emails")
    .caseReferenceField();
```

All five provide a `caseReferenceField()` convenience method. `searchCasesFields()` has its own builder, which also provides `stateField()`, `createdDateField()` and `lastModifiedDate()`.

On the work basket and search results fields a sort order can be specified with the `SortOrder` constants, through the configurer lambda described below:

```java
  builder.searchResultFields()
    .field(CaseData::getApplicationType, "Case type", f -> f.resultsOrdering(FIRST.DESCENDING))
    .field(CaseData::getAgreedToReceiveEmails, "Agreed to emails", f -> f.resultsOrdering(SECOND.ASCENDING))
    .caseReferenceField();
```

For the less common columns — searching *within* a complex field (`ListElementCode`), a `FieldShowCondition`, an explicit `ResultsOrdering`, or scoping a single row to a role — pass a configurer lambda as the third argument:

```java
  builder.searchInputFields()
    // one row per searched leaf of a complex field
    .field(CaseData::getApplicant, "Applicant surname",
        f -> f.listElementCode("surname").showCondition("caseName=\"x\""))
    .field(CaseData::getApplicant, "Applicant surname (admin)",
        f -> f.listElementCode("surname").role(HMCTS_ADMIN));

  builder.searchResultFields()
    .field(CaseData::getApplicant, "Applicant surname",
        f -> f.listElementCode("surname").resultsOrdering(FIRST.DESCENDING));
```

`FieldShowCondition` is valid only on the input sheets and `ResultsOrdering` only on the result sheets (the definition-store importer rejects the wrong one for a given sheet); `ListElementCode` is valid on all four. Calling the lambda once per element code emits one row each, so a complex field can expose several of its leaves.

The `searchCasesFields()` (`SearchCasesResultFields` sheet) builder takes the same lambda overload for its two extra columns — an `AccessProfile`/`UserRole` scope and the `UseCase`. Both default to an empty `UserRole` and `UseCase = orgcases` when unset; scope a field to several roles or use cases by calling it once per combination (both columns are part of the row's identity, so the rows stay distinct):

```java
  builder.searchCasesFields()
    .field(CaseData::getCaseName, "Case name")                               // orgcases, no role
    .field(CaseData::getCaseName, "Case name",
        f -> f.role(CASEWORKER).useCase("WORKBASKET"));
```

`DisplayContextParameter` and `ResultsOrdering` can be set either positionally — `field(id, label, displayContext, listElementCode, resultsOrdering)` — or through the lambda:

```java
  builder.searchCasesFields()
    .field("[CASE_REFERENCE]", "Case Number",
        f -> f.displayContextParameter("#DATETIMEDISPLAY(d MMMM yyyy)").resultsOrdering("1:ASC"));
```

Similarly, the `searchParty()` builder can declare several parties that share a `SearchPartyName` as long as they point at different collections (`SearchPartyCollectionFieldName`) — each is emitted as its own `SearchParty` row.

### Adding tabs

Tabs follow a similar API to events:

```java
  builder.tab("DraftTab", "Draft case tab")
    .forRoles(UserRole.CASEWORKER, UserRole.SOLICITOR)
    .showCondition("applicationType!=\"A\"")
    .field(CaseData::getApplicationType)
    .field(CaseData::getAgreedToReceiveEmails, "applicationType=\"C\"")
    .field(CaseData::getDateSubmitted, null, "#DATETIMEDISPLAY(d  MMMM yyyy)");
```

Adding in multiple user roles will create multiple versions of the tab visible to each user role. If a user has both roles they will see the tab twice.

The tab ID `"CaseHistory"` can be used to configure the special History tab and its order. Use the field
ID `"caseHistory"` for the history field itself:

```java
  builder.tab("CaseHistory", "History")
    .field("caseHistory");
```

If an app does not specify a tab with that ID then a default History tab will be automatically configured as the first tab.

## Permissions

CCD offers a wide array of authorization options. Where possible the CCD config generator will infer those permissions, but they can always be manually defined or overridden.

### Events

Permissions for events are granted on the event builder in two ways:

```java
  builder.event("submit")
    .forStateTransition(State.Holding, State.Submitted)
    .grant(Permission.CRU, UserRole.APPLICANT_1, UserRole.APPLICANT_2)
    .grant(new CaseworkerAccess())
```

The first takes an access level and list of roles. The second makes use of a class that implements `HasAccessControl`:

```java
public class CaseworkerAccess implements HasAccessControl {
  @Override
  public SetMultimap<HasRole, Permission> getGrants() {
    SetMultimap<HasRole, Permission> grants = HashMultimap.create();
    grants.putAll(CITIZEN, Permission.R);
    grants.putAll(SOLICITOR, Permission.R);
    grants.putAll(CASE_WORKER, Permission.CRU);
    grants.putAll(LEGAL_ADVISOR, Permission.CRU);

    return grants;
  }
}
```

### Fields

Field permissions are derived from events. When a field is used as part of an event the permissions on the event will be applied to the field as well.

Permissions can be added manually to individual fields:

```java
  @CCD(
    label = "They have agreed to receive notifications by email",
    access = {CaseworkerAccess.class, Solicitor.class}
  )
  private YesOrNo agreedToReceiveEmails;
```

### States

State access is derived from events.

- Roles with CREATE permissions get READ access to the pre and post states
- Roles with READ, UPDATE or DELETE permissions only get access to the post state

Note that using `.forAllStates()` on an event will give READ permissions to all states for the specified roles.

As with fields state access can be manually defined:

```java
public enum State {
  @CCD(
    label = "Holding",
    hint = "### Case number: ${[CASE_REFERENCE]}\n ### ${applicant1Name}\n",
    access = {CaseworkerAccess.class, Solicitor.class}
  )
  Holding,

  @CCD(
    label = "Submitted",
    hint = "### Case number: ${[CASE_REFERENCE]}\n ### ${applicant1Name}\n",
    access = {CaseworkerAccess.class}
  )
  Submitted;
}
```

### Case type (shuttering)

The recommended way to shutter a service in CCD and XUI is to only grant DELETE access to all roles. This can be done simply by adding:

```java
  configBuilder.shutterService();
```

Individual roles can be shuttered with:

```java
  configBuilder.shutterService(UserRole.SOLICITOR);
```

Roles can be excluded from a shutter with `shutterServiceExclude`, so they keep their normal permissions instead of being set to DELETE. The exclusion applies whether the shutter was requested for the whole service (`shutterService()`) or for individual roles (`shutterService(UserRole.SOLICITOR)`), and takes precedence over both:

```java
  configBuilder.shutterService();
  configBuilder.shutterServiceExclude(UserRole.CASEWORKER_WA_TASK_CONFIGURATION);
```

This is typically used to keep `caseworker-wa-task-configuration` out of a shutter, as dropping that role to DELETE can cause issues for Work Allocation / Task Management.

### Service notice banner

CCD allows one jurisdiction-wide service notice banner, shown by XUI. Configure it with:

```java
  configBuilder.banner(true, "Your system might be running slowly.",
      "https://status.example.com", "Check service status");
```

The `url`/`urlText` arguments are optional — pass `null` or `""` if the banner carries no link. Calling `banner(...)` more than once for the same case type overwrites the previous value, matching the importer's one-banner-per-jurisdiction rule. If `banner(...)` is never called, no `Banner.json` is generated.

### Role to access profile mappings

`caseRoleToAccessProfile` maps a case-type role (a `UserRole` / `HasRole` constant) to one or more
access profiles:

```java
  configBuilder.caseRoleToAccessProfile(UserRole.SOLICITOR)
    .accessProfiles("caseworker-solicitor");
```

Many definitions also map **organisational / IDAM roles that are not case-type roles** (e.g.
`caseworker-ia-system`). Adding these to the `UserRole` enum just to map them would register them and
emit an `AuthorisationCaseType` row. Use `roleToAccessProfile(String)` to map a role by name without
registering it — it emits only the `RoleToAccessProfiles` row and carries the same fluent options:

```java
  configBuilder.roleToAccessProfile("caseworker-ia-system")
    .accessProfiles("caseworker-ia-system", "caseworker-ia-caseofficer");
```

### Case role jurisdiction

Generated `CaseRoles` rows omit the `JurisdictionID` column by default. Call
`emitCaseRoleJurisdiction()` to stamp it (taken from `jurisdiction(...)`) on every case role:

```java
  configBuilder.emitCaseRoleJurisdiction();
```


## Unwrapped types

In some cases you might want to use a Java class for a property but not have it mapped to a complex type. Jackson provides an annotation `@JsonUnwrapped` that will flatten properties in a child class to the parent class. The CCD config generator treats the `@JsonUnwrapped` annotation as a sign that the class should be flattened into fields rather than a complex type.

In our earlier example we had separate fields for `applicant1Name` and `applicant1Email`, but it would be more idiomatic to move those fields into an `Applicant` class.


```java
  @JsonUnwrapped(prefix = "applicant1")
  @CCD(access = {CaseworkerAccess.class})
  private Applicant applicant1;
```

Then defined the properties inside the new model:

```java
@JsonNaming(PropertyNamingStrategies.UpperCamelCaseStrategy.class)
public class Applicant {
  @CCD(
    label = "First name",
    access = {SolicitorAccess.class}
  )
  private String name;

  @CCD(
    label = "Email address",
    typeOverride = Email
  )
  private String email;
}
```

The `applicant1` property can be giving a prefix that is appended to every field name. In this case the fields would be `applicant1Name` and `applicant1Email`, just as they were before. When a prefix is used the `@JsonNaming(PropertyNamingStrategies.UpperCamelCaseStrategy.class)` is mandatory.

### Permissions

When an unwrapped property is paired with an explicit permission (`@CCD(access = {CaseworkerAccess.class})`) that permission will be applied to the unwrapped properties.

Any permissions defined on an unwrapped field will be added to the parent. In the example above `applicant1Name` will have both `CaseworkerAccess.class` (from the `applicant1` property) and `SolicitorAccess.class` (from the `name` property).

In order to replace the access defined by the parent class use the `inheritAccessFromParent` option:

```java
  @CCD(
    label = "First name",
    access = {SolicitorAccess.class},
    inheritAccessFromParent = false
  )
  private String name;
```

Now `applicant1Name` will only have `SolicitorAccess.class`.

### Lombok

In almost all cases there are no issues combining the CCD config generator with Lombok generated code. However, it is necessary to add an explicit constructor with `@JsonCreator` to classes inside an unwrapped class.

For example, adding a `Document` to the `Applicant` class would require it to have an explicit constructor:

```java
public class Document {

  @JsonProperty("document_url")
  private String url;

  @JsonProperty("document_filename")
  private String filename;

  @JsonProperty("document_binary_url")
  private String binaryUrl;

  @JsonCreator
  public Document(
      @JsonProperty("document_url") String url,
      @JsonProperty("document_filename") String filename,
      @JsonProperty("document_binary_url") String binaryUrl
  ) {
    this.url = url;
    this.filename = filename;
    this.binaryUrl = binaryUrl;
  }
}
```

### Jackson configuration

Jackson does require some configuration in order to handle dates and the `HasRole` enum:

```java
@Configuration
public class JacksonConfiguration {

  @Primary
  @Bean
  public ObjectMapper getMapper() {
    ObjectMapper mapper = JsonMapper.builder()
      .configure(ACCEPT_CASE_INSENSITIVE_ENUMS, true)
      .enable(INFER_BUILDER_TYPE_BINDINGS)
      .serializationInclusion(JsonInclude.Include.NON_NULL)
      .build();

    SimpleModule deserialization = new SimpleModule();
    deserialization.addDeserializer(HasRole.class, new HasRoleDeserializer());
    mapper.registerModule(deserialization);

    JavaTimeModule datetime = new JavaTimeModule();
    datetime.addSerializer(LocalDateSerializer.INSTANCE);
    mapper.registerModule(datetime);
    mapper.registerModule(new ParameterNamesModule(JsonCreator.Mode.PROPERTIES));

    return mapper;
  }
}
```

Where `HasRoleDeserializer` is:

```java
public class HasRoleDeserializer extends StdDeserializer<HasRole> {
  static final long serialVersionUID = 1L;

  public HasRoleDeserializer() {
    this(null);
  }

  protected HasRoleDeserializer(Class<?> vc) {
    super(vc);
  }

  @Override
  public HasRole deserialize(JsonParser parser, DeserializationContext context) throws IOException {
    JsonNode node = parser.readValueAsTree();

    return Arrays
      .stream(UserRole.values())
      .filter(r -> r.getRole().equals(node.asText()))
      .findFirst()
      .get();
  }
}
```

## Customising the generated JSON

The output of the `generateCCDConfig` task is a folder containing JSON configuration, further customisation of which can be achieved using standard Gradle functionality.

For example, the below task will combine the output of the config generator with JSON definitions stored in a 'static' directory.

```groovy
task generateCCDDefinition(type: Copy) {
  from tasks.generateCCDConfig.outputs
  from file('static')
  into layout.buildDirectory.dir('json-definitions')
}
```

This static directory can contain JSON configuration for CCD features not covered by the config generator (eg. Challenge Questions).

## Documentation

Longer guides live in [`docs/`](docs/):

* Decentralised persistence
  + [Conceptual introduction](docs/introduction.md): start here
  + [Decentralisation for existing services](docs/decentralisation-for-existing-services.md)
  + [Decentralised runtime](docs/decentralised-runtime.md)
  + [Routing configuration](docs/routing-configuration.md)
  + [JSON runtime](docs/json-runtime.md)
  + [System events](docs/system-events.md)
  + [Concurrency](docs/concurrency.md)
  + [Elasticsearch indexing](docs/elasticsearch-indexing.md)
  + [Database auditing](docs/audit.md)
  + [Queue monitoring](docs/queue-monitoring.md)
  + [Retain and dispose](docs/retain-and-dispose.md)
* Migrating data into a decentralised service
  + [FDW data migration guide](docs/fdw-data-migration.md)
  + [CCD data migration task](docs/ccd-data-migration-task.md)
  + [Cleaning up after a migration](docs/ccd-data-migration-cleanup.md)
* SDK libraries
  + [Task management (API-first tasks)](docs/task-management/overview.md)
  + [Doc toolkit](docs/doc-toolkit/doc-toolkit.md)
  + [Job utils](docs/job-utils.md)
  + [Bank holidays](docs/bank-holidays.md)
* Testing
  + [Testing support](docs/testing-support.md)
  + [Testing strategy](docs/testing-strategy.md)
* [Upgrading to Spring Boot 4](docs/upgrading-to-spring-boot-4.md)
* [Manage Cases case view inventory](docs/manage-cases-case-view-inventory.md)

## Reference projects

To see a full working implementation of a CCD service using the CCD config generator check one of these projects:

- https://github.com/hmcts/nfdiv-case-api
- https://github.com/hmcts/adoption-cos-api

## Where to get help

If you are interested in using the CCD config generator or have a question the best place to ask is on [DTS slack](https://hmcts-dts.slack.com/archives/C01MDKSFEL8)

## Contributing

Pull requests are very welcome. Please ensure the [tests](sdk/ccd-config-generator/src/test/java/uk/gov/hmcts/ccd/sdk/E2EConfigGenerationTests.java) have been updated to cover any new or altered functionality. The tests are based on comparing the generated JSON output to [expected](sdk/ccd-config-generator/src/test/resources/CARE_SUPERVISION_EPO) - expected output should be added to/modified as necessary.

### Using a local SDK build in another project

To develop this repository itself, see [Local development (this repository)](#local-development-this-repository).

To link a local build of the CCD config generator into another service, use `publishToMavenLocal` then add:

```groovy
  implementation group: 'com.github.hmcts', name: 'ccd-config-generator', version: 'DEV-SNAPSHOT'
```

To the project dependencies.

## License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details.
