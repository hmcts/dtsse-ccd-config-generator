# Manage Cases case view: inventory for decentralised frontends

## Purpose

Service teams that decentralise their case types will need to show their own cases. They also need those case views to look and behave the same as each other and as Manage Cases (ExUI). Today the case view, the page a user reaches by selecting a case (`/cases/case-details/...`), is drawn by ExUI, from two codebases:

- [`ccd-case-ui-toolkit`](https://github.com/hmcts/ccd-case-ui-toolkit), the Angular library that renders CCD case data;
- [`rpx-xui-webapp`](https://github.com/hmcts/rpx-xui-webapp), the Manage Cases application, which hosts the toolkit and adds its own tabs, pages and backend-for-frontend (BFF) routes.

This page lists everything those two codebases put on, or reach from, the case view. For each item it gives what drives it in the CCD definition, what it calls, and what a user sees. Use it to:

- see the full scope of a replacement before planning it;
- decide what belongs in a shared library (`frontend/ui-component-lib`) and what each service builds itself;
- order the work and track it against what exists today.

It is an inventory, not a design. Where it suggests a GOV.UK Design System component for an item, that is a starting point for the library's design, not a decision.

**Audience:** maintainers of `frontend/ui-component-lib`, service teams planning a decentralised frontend, and anyone sizing the work to move the case view off ExUI.

## Scope and sources

The inventory was taken from these commits. Paths in this page are relative to each repository.

| Repository | Commit | Notes |
|---|---|---|
| `hmcts/ccd-case-ui-toolkit` | `491b22954` (master, 15 Dec 2026, package version 7.4.30) | `rpx-xui-webapp` pins 7.4.28; nothing on the case view differs between the two. |
| `hmcts/rpx-xui-webapp` | `880fbd2e1` (master, 14 Dec 2026) | |

Shared toolkit code lives under `projects/ccd-case-ui-toolkit/src/lib/shared/`. The tables below shorten that to `shared/`.

**In scope:**
- the case view page itself;
- every tab and field renderer that can appear on it;
- the pages reached directly from it: print, event history, access requests, restricted access, the document viewer, and query management;
- the backend calls and configuration behind all of these.

**Out of scope:**
- The pages of each event journey (the multi-page "wizard" behind Next step). This page lists where they are and what starts them, not each write component in detail.
- The Case list, Find case, My work, All work, Search, Create case and Notice of change pages. Those already have shells in `ui-component-lib`.

## Summary

- **The case view is data-driven.** The page asks CCD data store for one JSON document, the *case view*, which holds:
  - the case's tabs, as the definition's `CaseTypeTab` sheet sets them out;
  - the fields on each tab, with values;
  - the events the user can start;
  - the state's title.

  The toolkit renders that document. It has no per-service code except one hard-coded default tab (see [Tab selection](#tab-selection-and-the-url)).
- **What has to be recreated** comes in four layers:
  1. **The page shell:** heading, Next step, print link, banners and tabs.
  2. **Field renderers:** 32 read renderers, one per CCD field type or launcher, chosen by a single switch (`PaletteService`).
  3. **Tab-level components:** History, Case File View, Linked cases, Queries, Case flags, Payment history and Ways to pay, each enabled by putting a special field on a tab.
  4. **Host tabs:** three tabs Manage Cases injects itself (Tasks, Roles and access, Hearings), which depend on Work Allocation, Access Management and HMC.
- **The tab-level components are the largest pieces.** Three of them embed separate HMCTS web components:
  - `@hmcts/ccpay-web-component` for payments;
  - `@hmcts/media-viewer` for documents;
  - the Angular Elements behind the three host tabs.
- **Most behaviour depends on backend calls a decentralised frontend will also need.** Around 30 endpoints across CCD data store, CDAM, payments, reference data, Work Allocation, Access Management and HMC; see [Backend dependencies](#backend-dependencies).
- **Coverage today:** `hmctsUiCaseDetails` in `ui-component-lib` (pull request #1477) renders:
  - the heading and Next step;
  - `govukTabs`;
  - field groups as summary cards, including nested complex and collection fields;
  - a case file folder list;
  - a refunds table.

  It is driven by host-supplied data, not by the CCD case view JSON. See [Coverage in ui-component-lib](#coverage-in-ui-component-lib) for the gap list.

## How the page is assembled

1. **Route.** Manage Cases mounts the page at two equivalent URLs, `/cases/case-details/:cid` and `/cases/case-details/:jurisdiction/:caseType/:cid`. In `rpx-xui-webapp` this is `src/cases/case-feature.routes.ts`. Legacy paths (`/case/:cid`, `/v2/case/:cid`, `/case/:jid/:ctid/:cid`) redirect there from `src/app/app.routes.ts`.
2. **Resolve.** The toolkit's `CaseResolver` (`shared/components/case-viewer/services/case.resolver.ts`) fetches the case view:
   - `GET {caseDataUrl}/internal/cases/{cid}`
   - Accept header `application/vnd.uk.gov.hmcts.ccd-data-store-api.ui-case-view.v2+json`
   - header `experimental: true`

   It stores `{caseId, jurisdiction, caseType}` in session storage as `caseInfo`. It maps errors as follows:

   | Response | Goes to |
   |---|---|
   | 400 | `/search/noresults` |
   | 403 | `/cases/restricted-case-access/{cid}` |
   | 404 | `/search/noresults` |
   | 404 straight after an event submit | `/list/case` |
   | anything else | `/error` |
3. **Choose the view.** `CaseViewerComponent` (`ccd-case-viewer`) reads the metadata fields `[ACCESS_PROCESS]` and `[ACCESS_GRANTED]`. The user gets the full view unless both of these hold:
   - access is challenged or specific;
   - access has not been granted beyond `BASIC`.

   In that case they get the basic-access view.
4. **Build tabs.** The full view sorts tabs and their fields by `order`, then drops tabs whose `show_condition` fails. It then adds the host's prepended tabs (Tasks, Roles and access) and appended tab (Hearings).
5. **Render fields.** Each tab becomes a two-column table. Every field passes through:
   - an empty-value filter;
   - show-condition evaluation;
   - `${field}` label substitution;
   - `PaletteService`, which picks a read component by field type.
6. **Next step.** "Go" announces a navigation. Manage Cases then routes to `trigger/:eid`, where the event journey starts. Event ids starting `ext:` are instead redirected to the service's own frontend (see [Decentralised event redirect](#decentralised-event-redirect)).

## Page shell

These parts surround the tabs on every case view. Unless the Source column says otherwise, they come from `CaseFullAccessViewComponent` (`shared/components/case-viewer/case-full-access-view/`), in this order down the page.

| # | Part | What drives it | What the user sees | Source |
|---|---|---|---|---|
| 1 | Error summary | `errorNotifierService` (not 401/403) | "Something went wrong" with a "Contact us" link | `case-full-access-view.component.html` |
| 2 | Callback validation summary | `details.field_errors` on a callback error | "The callback data failed validation" with the field errors | same |
| 3 | Callback errors and warnings | Errors from a failed event start | "Errors" and "Warnings" lists. With warnings only, Go becomes "Ignore Warning and Go" | `ccd-callback-errors`, `shared/components/error/` |
| 4 | Activity banner | `activityUrl` set and the user authorised | "This case is being updated by X" or "X is viewing this case". Polls in batches | `ccd-activity`, `shared/components/activity/` |
| 5 | Case heading | The state's `TitleDisplay` (`state.title_display`) | The title, rendered as markdown with `${field}` values substituted. Without a title: an `h1` "#1234-5678-9012-3456" | `ccd-case-header`, `shared/components/case-header/` |
| 6 | Print link | `case_type.printEnabled`, and the case is not a draft | "Print" link to the `print` route | same template |
| 7 | Next step | `triggers` in the case view, which data store has already filtered by state and role | A labelled select (`#next-step`) of event names sorted by `order`, with each event's description as the option title, and a Go button. With one event, the placeholder is omitted | `ccd-event-trigger`, `shared/components/event-trigger/` |
| 8 | Case flags banner | First tab holding a `FlagLauncher` field, unless its parameter is `#ARGUMENT(READ,EXTERNAL)` | "Important: There are N active flags on this case." with a "View case flags" link to that tab. Prefixed "POTENTIALLY VIOLENT PERSON." when an active PF0021 flag exists | `ccd-notification-banner` |
| 9 | Tabs | `CaseTypeTab` rows, plus host tabs | Angular Material tab group; see [Tabs](#tabs) | `mat-tab-group` |
| 10 | Alerts | Messages from `AlertService` (for example "Case #… has been updated with event: …") | Success, warning or error banner above the page | `exui-alert` in `rpx-xui-webapp` `src/cases/components/case-alert/`, hosted by `CaseHomeComponent` |

**Event list filtering.** Data store has already filtered the events by state and permissions. The only client-side filter is the configured `events_to_hide` list. In Manage Cases this hides `queryManagementRespondQuery` (`src/assets/config/config.json`).

**What Go does** (`applyTrigger`):

| Event | Result |
|---|---|
| `queryManagementRaiseQuery` | Goes to `/query-management/query/{cid}` |
| `DELETE` on a draft | Opens a confirmation dialog, then deletes the draft |
| Any event on a draft | Resumes the draft |
| Anything else | Announces `EVENT_TRIGGERED`; the host navigates |

## Tabs

### Where tabs come from

- **CCD tabs.** One per `CaseTypeTab` tab id that has at least one field the user can read; data store does the permission filtering. Each tab has an id, a label, an `order` and an optional tab `show_condition`. Its fields have their own `order` and `show_condition`.
  - Duplicate labels get underscores appended ("Notes", "Notes_").
  - Tabs are not filtered by role on the client; data store returns only what the user may see.
  - In the config generator SDK these are `ConfigBuilder.tab(...)` with `Tab.TabBuilder` (`sdk/ccd-config-generator/src/main/java/uk/gov/hmcts/ccd/sdk/api/Tab.java`). Methods: `field`, `label`, `collection`, `forRoles`, `showCondition`, and the field `displayContextParameter`.
- **Host tabs**, which Manage Cases adds:

  | Tab | Position | Can a definition place it? |
  |---|---|---|
  | Tasks | before the CCD tabs | yes: a field with id `tasklauncher` (case-insensitive) |
  | Roles and access | before the CCD tabs | yes: a field with id `roleslauncher` |
  | Hearings | after the CCD tabs | yes: a field with id `hearingslauncher` |

  When the definition places one of these tabs, the toolkit renders the host's component in it, and the host's own copy of that tab is dropped (`case-full-access-view.component.ts` around line 548). See [Host tabs](#host-tabs).

### Tab selection and the URL

- The selected tab is in the URL fragment, as the tab's (translated) label: `#Case%20Details`. Changing tab navigates to `/cases/case-details/{j}/{ct}/{cid}#<label>`. Loading a URL with a fragment selects the tab whose label matches, ignoring case and spaces.
- `/cases/case-details/{j}/{ct}/{cid}/tasks`, `/roles-and-access` and `/hearings` select those host tabs, then rewrite the URL to the label fragment. Other journeys use these paths to return to the right tab.
- With no fragment, the first match wins:
  1. the first tab with `defaultFocus`;
  2. a hard-coded default per case type: only `PRLAPPS → Summary`, in `shared/services/fields/fields.utils.ts`;
  3. the first tab without an `order`;
  4. the first tab.
- Tab content is rendered lazily, on first selection.

### Tab content layout

Each CCD tab is a `<table>` with `aria-label="case viewer table"`.

- **Simple fields** are a row: `<th scope="row">` holds the label, `<td>` holds the value.
- **Compound fields** draw their own label, in a full-width row. Compound types:
  - Complex
  - Label
  - the address types
  - Organisation
  - CasePaymentHistoryViewer
  - CaseHistoryViewer
  - WaysToPay
  - ComponentLauncher
  - FlagLauncher
  - CaseFlag

  CaseLink, JudicialUser and StaffUser are excluded and get a normal row (`shared/components/palette/utils/is-compound.pipe.ts`).
- **Case File View** shows no label at all.

## Tab-level components

These "launcher" components take over a whole tab. A definition enables each one by putting a particular field on a tab. They are the main pieces a service needs beyond plain field rendering.

| Component | How a definition enables it | What the user sees | Backend calls | Source (toolkit unless stated) | Embedded libraries |
|---|---|---|---|---|---|
| **History** | A field of type `CaseHistoryViewer` | A "History" table (Event, Date, Author). Selecting a row shows the event's date, author, end state, summary and comment in a side panel (`aria-live="polite"`). Event names open `event/{id}/history` in a new tab. External users (`pui-case-manager`) see names unlinked; Draft events are unlinked. A document icon marks a significant item | None for the list; it uses the field value (the case's events). The event history page calls `GET getCaseHistoryUrl(cid, eid)` | `shared/components/palette/history/` (`ccd-event-log`, `ccd-event-log-table`, `ccd-event-log-details`); page `shared/components/case-history/` | none |
| **Case File View** | `ComponentLauncher` with `#ARGUMENT(CaseFileView)` | Heading "Case file". A document tree by category, with search, sort and folder toggles; a draggable splitter; and an inline document viewer (annotations, redactions, multimedia). Users with update permission on the field can move documents between categories. HTML documents open in a new tab | `GET /categoriesAndDocuments/{cid}`; `PUT /documentData/caseref/{cid}` (`case_version`, `attribute_path`, `category_id`) to move | `shared/components/palette/case-file-view/`; `shared/services/case-file-view/case-file-view.service.ts` | `@hmcts/media-viewer` (ICP on when the jurisdiction is in `icp-jurisdictions`) |
| **Linked cases** | `ComponentLauncher` with `#ARGUMENT(LinkedCases)`; reads the `caseLinks` field | "Linked cases", with "This case is linked to" and "This case is linked from" tables: case name and number, type or service, state, reasons. On error: "Reload the Linked cases tab" | RD common data `GET /lov/categories/CaseLinkingReasonCode`; the case view for each linked-to case; `GET /getLinkedCases/{cid}` for linked-from; jurisdictions for names | `shared/components/palette/linked-cases/` | none |
| **Queries** | `ComponentLauncher` with `#ARGUMENT(QueryManagement)`; reads every non-empty `CaseQueriesCollection` complex field on the same tab | A list of queries per collection, and query details with attachments. Non-internal, non-judicial users get "Ask a follow-up question" or "Your query is under review"; closed queries say so. Raising and responding happen on the separate query management page | Re-fetches the case view | `shared/components/palette/query-management/`; page `rpx-xui-webapp` `src/cases/containers/query-management-container/` | none |
| **Case flags** | A field of type `FlagLauncher`. Its `#ARGUMENT(...)` sets the mode (`READ,EXTERNAL`, `CREATE`, `UPDATE`, `VERSION2.1`) | Heading "Case flags": one table per party and a "Case level flags" table. Columns: flag, comments, creation date, last modified, status. Active potentially-violent-person flags (PF0021) come first. Internal users see party flags merged by `groupId`. In `READ,EXTERNAL` mode: "Support requested", party tables only | None on read. All flag data is in the case's `Flags` / `CaseFlag` complex fields | `shared/components/palette/case-flag/` | none |
| **Payment history** | A field of type `CasePaymentHistoryViewer` | Warning "Recent payments may take a few minutes to reflect here.", then the payments web component's case transactions view: service requests, payments, remissions, refunds | Made by the web component: payments, bulk scan payments, refunds, notifications | `shared/components/palette/payment/` | `@hmcts/ccpay-web-component` (`VIEW=case-transactions`) |
| **Ways to pay / service requests** | A field of type `WaysToPay` | The payments web component in service request mode, letting the user pay an outstanding service request. Card payments return to `payment_return_url`. Shown only when the user has roles | As above | `shared/components/palette/waystopay/` | `@hmcts/ccpay-web-component` (`SERVICEREQUEST=true`) |

The "Service Request" tab in a case view is a CCD tab holding a `WaysToPay` or `CasePaymentHistoryViewer` field. The message and Refunds table seen there come from the payments web component, not from Manage Cases.

## Host tabs

`rpx-xui-webapp` registers three Angular Elements in `src/cases/cases.module.ts`:

- `exui-tasks-ce`
- `exui-roles-and-access-ce`
- `exui-case-hearings-ce`

The toolkit renders those tags inside the matching tabs. A replacement must provide equivalent components, or leave these tabs out.

| Tab | Shown when | What the user sees | Backend calls | Source (`rpx-xui-webapp`) |
|---|---|---|---|---|
| **Tasks** | All of:<br>• the case type has Work Allocation release 2 or later in the WA service config (hard-coded per environment in `src/app/services/ccd-config/launch-darkly-defaults.constants.ts`)<br>• the user has a judicial, admin, CTSC or legal operations role<br>• the jurisdiction is in `waSupportedJurisdictions` (`/api/wa-supported-jurisdiction/get`)<br>• the user is not `pui-case-manager` | "Active tasks": title, priority, due date, assignee, Manage links (Assign to me, Reassign, Unassign, Cancel, Mark as done) and Next steps. Next steps is the task description markdown with `?tid=<taskId>` added to each link, so the event completes the task. A task alert banner lists task warnings | `POST /workallocation/case/task/:caseId`; `POST /workallocation/caseworker/getUsersByIdamIds`; `POST /api/role-access/roles/getJudicialUsers`; `POST /workallocation/task/:id/claim` | `src/cases/containers/tasks-container/`, `src/cases/components/case-task/`, `src/cases/components/task-alert-banner/` |
| **Roles and access** | Same as Tasks | Sections for Judiciary, Legal Ops, Admin and CTSC (who holds which case role), then Exclusions with an Add link. Case allocators get "Allocate a … role" links, and reallocate and remove actions that start the role-access journeys | `POST /api/role-access/roles/post` and `/exclusions/post` (both Access Management queries); judicial and staff name look-ups; `GET /api/user/details` (`isCaseAllocator`) | `src/cases/containers/roles-and-access-container/`, `src/cases/components/roles-and-access/`, `src/role-access/` |
| **Hearings** | The jurisdiction and case type are in `hearingJurisdictionConfig` (server config in `api/configuration/hearingConfigs/`; in production: SSCS, PRIVATELAW, IA, CIVIL), **and** the user has `hearing-manager`, `hearing-viewer` or `listed-hearing-viewer` | "Upcoming" and "Past or cancelled" hearings. `hearing-manager` users get "Request a hearing", and view, edit, cancel, actuals and link actions. `listed-hearing-viewer` users see only listed hearings | `GET api/hearings/getHearings?caseId` (HMC); `POST api/hearings/loadServiceHearingValues` (the service's `/serviceHearingValues` callback); `GET api/prd/lov/getLovRefData` | `src/cases/containers/case-hearings/`, `src/cases/components/case-hearings-list/`, `src/hearings/` |

## Field renderers

`PaletteService.getFieldComponentClass` (`shared/components/palette/palette.service.ts`) chooses the renderer:

- by `field_type.type`;
- for `Complex`, also by `field_type.id`;
- for `ComponentLauncher`, by the `#ARGUMENT(...)` value.

An unknown type renders "Field type not supported". Every type below has a write counterpart used in event journeys, unless the table says otherwise.

| Field type | Read renderer (selector) | What the case view shows | Backend on read | Suggested Design System basis |
|---|---|---|---|---|
| `Text`, `Postcode` | `ccd-read-text-field` | The value as text | none | summary list value |
| `TextArea` | `ccd-read-text-area-field` | Text with line breaks kept | none | summary list value with line breaks |
| `RichTextArea` | `ccd-read-rich-text-area-field` | Sanitised HTML. Allowed: `b`, `blockquote`, `br`, `em`, `h1`–`h6`, `hr`, `i`, `li`, `ol`, `p`, `strong`, `u`, `ul`, plus indents | none | sanitised HTML in a summary list value |
| `Number` | `ccd-read-number-field` | The number. Any 16-digit run is formatted as a case reference | none | summary list value |
| `YesOrNo` | `ccd-read-yes-no-field` | "Yes" or "No" (accepts `Y`, `YES`, `true`, `N`, `NO`, `false`); anything else shows nothing. Translated | none | summary list value |
| `Email` | `ccd-read-email-field` | A `mailto:` link | none | `govuk-link` |
| `PhoneUK` | `ccd-read-phone-uk-field` | The value as text | none | summary list value |
| `Date`, `DateTime` | `ccd-read-date-field` | "5 Jan 2024" or "5 Jan 2024, 3:04:05 PM" by default; `#DATETIMEDISPLAY(format)` overrides it. Date-only values are treated as UTC | none | summary list value |
| `MoneyGBP` | `ccd-read-money-gbp-field` | Pence as pounds: `1234` → "£12.34" | none | summary list value |
| `FixedList`, `FixedRadioList` | `ccd-read-fixed-list-field`, `ccd-read-fixed-radio-list-field` | The label for the stored code, translated | none | summary list value |
| `MultiSelectList` | `ccd-read-multi-select-list-field` | One row per selected label | none | list in a summary list value |
| `DynamicList`, `DynamicRadioList` | `ccd-read-dynamic-list-field`, `ccd-read-dynamic-radio-list-field` | The selected label, from `list_items` or `formatted_value` | none | summary list value |
| `DynamicMultiSelectList` | `ccd-read-dynamic-multi-select-list-field` | One line per selected label | none | list in a summary list value |
| `Complex` (default) | `ccd-read-complex-field` | A titled panel of label and value rows; nested complex fields nest as further panels. Also covers `AddressGlobal`, `OrganisationPolicy`, `ChangeOrganisationRequest`, `Flags` and `CaseQueriesCollection`, which have no renderer of their own | none | summary card, nested summary cards (as `hmctsUiCaseDetails` does) |
| `Complex` with any `display_context_parameter`, for example `#TABLE(a,b)` | `ccd-read-complex-field-collection-table` | A sortable table of the listed columns. Each row expands to show the remaining fields | none | `govukTable`, with a sortable table pattern and `govukDetails` per row |
| `Complex` `AddressUK`, `AddressGlobalUK` | generic complex panel | Address lines as rows. The write version adds a postcode look-up | write only: `GET /api/addresses` | summary card |
| `Complex` `OrderSummary` | `ccd-read-order-summary-field` | "Order Summary": Code, Description and Amount per fee, then a Total | none | `govukTable` |
| `Complex` `CaseLink` | `ccd-read-case-link-field` | The linked case number as a link (`/v2/case/{ref}`, new tab) | none | `govuk-link` |
| `Complex` `Organisation` | `ccd-read-organisation-field` | Organisation name and address | `GET` professional reference data active organisations (whole list, cached) | summary card |
| `Complex` `JudicialUser` | `ccd-read-judicial-user-field` | "Full name (email)" | `POST api/prd/judicial/searchJudicialUserByPersonalCodes` | summary list value |
| `Complex` `StaffUser` | `ccd-read-staff-user-field` | The staff member's name, with a spinner while it loads | `POST {workAllocationApiUrl}/caseworker/getUserByIdamId`, falling back to the judicial look-up | summary list value |
| `Collection` | `ccd-read-collection-field` | One entry per item, labelled "{label} 1", "{label} 2"; complex items as panels. With `#TABLE(...)`, the table renderer above | none | summary cards per item, or `govukTable` |
| `Document` | `ccd-read-document-field` | The file name as a link-style button. It opens `/media-viewer` in a new tab, handing the document over with `postMessage`. HTML documents open directly | The case view (for jurisdiction). URLs are rewritten to CDAM (`/documentsv2`) unless the case type is in the CDAM exclusion list | `govuk-link`; document viewer is separate |
| `Label` | `ccd-label-field` | Markdown, with `${field}` substitution. Same component in read and write | none | GOV.UK body text from markdown |
| `CasePaymentHistoryViewer` | `ccd-case-payment-history-viewer-field` | See [Tab-level components](#tab-level-components). No write counterpart | payments web component | n/a: embedded web component |
| `WaysToPay` | `ccd-ways-to-pay-field` | See [Tab-level components](#tab-level-components). No write counterpart | payments web component | n/a |
| `CaseHistoryViewer` | `ccd-case-history-viewer-field` | See [Tab-level components](#tab-level-components). No write counterpart | none | `govukTable` plus a details panel |
| `FlagLauncher` | `ccd-read-case-flag-field` | See [Tab-level components](#tab-level-components). Write: a multi-page create and manage flags journey | none | `govukTable` per party |
| `ComponentLauncher` `#ARGUMENT(CaseFileView)` | `ccd-case-file-view-field` | See [Tab-level components](#tab-level-components). Same component in read and write | case file APIs | `govukDetails` folders (as `hmctsUiCaseDetails` does) plus a viewer |
| `ComponentLauncher` `#ARGUMENT(LinkedCases)` | `ccd-read-linked-cases-field` | See [Tab-level components](#tab-level-components). Write: the link and unlink journey | linked case APIs | `govukTable` ×2 |
| `ComponentLauncher` `#ARGUMENT(QueryManagement)` | `ccd-read-query-management-field` | See [Tab-level components](#tab-level-components). Raising and responding are separate pages | case view | `govukTable`, `govukSummaryList` |
| anything else | `ccd-unsupported-field` | "Field type not supported" | none | n/a |

### Rules that apply to every field

- **Empty values are hidden.** `ccdReadFieldsFilter` (`shared/pipes/complex/ccd-read-fields-filter.pipe.ts`) drops `null`, `''`, `{}` and `[]`.
  - A complex field is kept only if at least one descendant has a visible value.
  - Labels with text are always kept.
  - Payment, history, flag and launcher fields are always kept.
- **Show conditions.** Fields with `display_context` `HIDDEN`, or a failing `show_condition`, are rendered but hidden (`[hidden]`).
  - Conditions can refer to fields on any tab, and to metadata fields such as `[STATE]`.
  - The grammar (`=`, `!=`, `CONTAINS`, `AND`, `OR`, brackets) is a PEG parser in `shared/directives/conditional-show/`.
  - Fields with a show condition get a grey left bar.
- **Label substitution.** `${field}` and `${complex.field}` placeholders in labels and hints are replaced with case values (`shared/directives/substitutor/`). `[NOCACHE]` is stripped. Substitution is re-applied when the language changes.
- **Translation.** Labels, Label fields and fixed list labels go through `rpxTranslate` for Welsh. Hint text is not shown in read mode.
- **Markdown** (`ccd-markdown`, `ngx-markdown`):
  - Two trailing spaces start a new line.
  - Links are created only for same-origin or relative URLs, and relative links are routed in the app.
  - Case references in the text are formatted.
- **Case references.** Any 16-digit number in a Number field, markdown or alert is shown as `1234-5678-9012-3456`, except inside URLs (`shared/pipes/case-reference/`).
- **Read permission is enforced by data store.** Fields the user cannot read are not in the case view. The client checks permissions only for:
  - moving documents in Case File View;
  - adding and removing collection items in write mode;
  - the external case flags mode;
  - query follow-up buttons.

## Pages reached from the case view

| Page | Route | Driven by | What it does | Source |
|---|---|---|---|---|
| Event journey | `trigger/:eid` | Next step | `EventStartGuard` checks Work Allocation for tasks this event completes. It redirects to `event-start`, `multiple-tasks-exist` and similar pages when a task decision is needed. `EventTriggerResolver` then fetches the start-event trigger (`GET /internal/cases/{cid}/event-triggers/{eid}`) and the multi-page event wizard runs | toolkit `shared/components/case-viewer/case-event-trigger/`, `shared/components/event-start/`, `shared/components/case-editor/` |
| Print | `print` | `printEnabled` | Lists printable documents (`GET /cases/{cid}/documents`) with links through the print service | toolkit `shared/components/case-viewer/printer/` |
| Event history | `event/:eid/history` | History tab links | Event details, then every tab's fields as they were at that event | toolkit `shared/components/case-history/` |
| Basic-access view | (same URL) | Challenged or specific access, not granted | Information banner and a summary list: case name, service, state, court or hearing centre, access type. Then "Request access" or "Cancel" | toolkit `shared/components/case-viewer/case-basic-access-view/` |
| Challenged access request | `challenged-access-request` | Basic-access view | "Why do you need to access this case?" with radios and conditional inputs. Grants access until midnight (`POST /api/challenged-access-request`); success panel | toolkit `case-challenged-access-request/`, BFF `api/challengedAccess/` |
| Specific access request | `specific-access-request` | Basic-access view | Asks for a reason, then creates a request and a review task (`POST /api/specific-access-request`); "Request sent" panel | toolkit `case-specific-access-request/`, BFF `api/specificAccessOrchastrator/` |
| Restricted case access | `/cases/restricted-case-access/:cid` | 403 on the case view | Restriction banner and a "Users with access" table | `rpx-xui-webapp` `src/cases/containers/restricted-case-access-container/` |
| Document viewer | `/media-viewer` | Document fields | Full-page viewer with annotations, redactions, ICP and multimedia | `rpx-xui-webapp` `src/app/components/media-viewer-wrapper/` |
| Query management | `/query-management/query/:cid[/:qid[/:dataid]]` | Raise a query event; query follow-up links | Raise, follow up or respond to a query. Qualifying questions and messages come from LaunchDarkly `qm-qualifying-questions` and `qm-service-messages` | `rpx-xui-webapp` `src/cases/containers/query-management-container/` |

### Decentralised event redirect

`CaseHomeComponent` (`rpx-xui-webapp` `src/cases/containers/case-home/case-home.component.ts`) handles events whose id starts `ext:` differently. It does a full page redirect to the service's frontend:

`<webUrl>/cases/{cid}/event/{eventId}?...&expected_sub=<idamId>`

`webUrl` comes from `decentralisedCaseTypeConfig` in `/external/config/ui`; the default is `PCS → https://pcs.platform.hmcts.net`. This is the existing hand-off point between Manage Cases and a decentralised frontend.

## Backend dependencies

A replacement case view needs these, directly or through its own BFF. Manage Cases proxies them in `api/proxy.config.ts`, and every proxy adds the user's token and a service-to-service token.

| Purpose | Endpoint (as Manage Cases calls it) | Downstream service |
|---|---|---|
| Case view | `GET /data/internal/cases/{cid}` (v2 case view Accept header) | CCD data store |
| Start an event | `GET /data/internal/cases/{cid}/event-triggers/{eid}` | CCD data store |
| Event history | `GET` case history URL for `{cid}`, `{eid}` | CCD data store |
| Drafts | draft get and delete | CCD data store |
| Print documents | `GET /data/cases/{cid}/documents`, `/print` | CCD data store, CCD API gateway |
| Activity | `GET` and `POST /activity/cases/{ids}/activity` | CCD API gateway |
| Case file | `GET /categoriesAndDocuments/{cid}`, `PUT /documentData/caseref/{cid}` | CCD data store |
| Linked cases | `GET /getLinkedCases/{cid}`; `GET /refdata/commondata/lov/categories/CaseLinkingReasonCode` | CCD data store; RD common data |
| Documents | `/documentsv2` (CDAM), `/documents` (dm-store, for excluded case types), `/hearing-recordings` | CDAM; document store; EM HRS |
| Annotations, redaction, ICP | `/em-anno`, `/api/markups`, `/api/redaction`, `/icp` | EM services |
| Payments | `/payments`, `/api/refund`, `/api/notification` | Payments, refunds, notifications |
| Organisations | professional reference data (active organisations) | PRD |
| Judicial and staff users | `api/prd/judicial/*`, `/workallocation/caseworker/getUsersByIdamIds` | JRD; caseworker reference data |
| Court or hearing centre | `POST /api/locations/getLocationsById` | Location reference data |
| Tasks | `/workallocation/case/task/:caseId`, `/workallocation/task/:id/*`, `/workallocation/case/tasks/:cid/event/:eid/...`, `/workallocation/searchForCompletable` | Work Allocation task management |
| Roles and access | `/api/role-access/*`, `/api/am/*`, `/api/user/details` | Access Management |
| Access requests | `/api/challenged-access-request/*`, `/api/specific-access-request/*` | Access Management; WA workflow; LAU |
| Hearings | `/api/hearings/*` | HMC; the service's hearing values callback |
| Translation | `/api/translation` | Translation service |
| UI configuration | `/external/config/ui` | Manage Cases BFF |

## Configuration and feature flags

**LaunchDarkly keys** read by Manage Cases and passed to the toolkit through `AppConfig` (`src/app/services/ccd-config/ccd-case.config.ts`):

| Key | Effect on the case view |
|---|---|
| `icp-enabled`, `icp-jurisdictions` | In-court presentation in Case File View and the document viewer |
| `mc-cdam-exclusion-list` | Case types whose documents bypass CDAM |
| `enable-service-specific-multi-followups` | Multiple query follow-ups |
| `qm-qualifying-questions`, `qm-service-messages` | Query management page content |
| `enable-redact-search` | Redaction search in the document viewer |
| `mc-service-messages-dates` | Service message banner in the header |
| `welsh-language` | Welsh toggle |

**Other configuration:**

| Setting | Effect |
|---|---|
| `events_to_hide` (`src/assets/config/config.json`) | Events removed from Next step |
| WA service config, hard-coded per environment, plus `waSupportedJurisdictions` | Whether Tasks and Roles and access show |
| `hearingJurisdictionConfig` (server config) | Whether Hearings shows |
| `decentralisedCaseTypeConfig` | Where `ext:` events go |
| `payment_return_url` | Where card payments return |
| `activity_url`, `print_service_url`, `documentSecureModeCaseTypeExclusions` | Activity banner, print, CDAM exclusions |

## External libraries

These HMCTS-owned libraries are embedded in the case view. All three are Angular libraries: Manage Cases imports `PaymentLibModule` and `MediaViewerModule` as Angular modules. A replacement built on GOV.UK Frontend and Nunjucks cannot import them as they are. It would need them packaged as custom elements, a separately hosted page to link to, or a replacement agreed with the owning team.

| Library | Version in Manage Cases | Used for |
|---|---|---|
| `@hmcts/ccpay-web-component` | 6.5.28 | Payment history, service requests, refunds |
| `@hmcts/media-viewer` | 4.2.49 | Case File View viewer and `/media-viewer` |
| `@hmcts/rpx-xui-common-lib` | 3.2.29 | Shared Manage Cases components (service messages, spinner) |

Internal toolkit dependencies that a non-Angular replacement would not need:
- Angular Material tabs;
- `ngx-markdown`, `marked`;
- DOMPurify;
- `ngx-editor`;
- `@ngxmc/datetime-picker`.

## Coverage in ui-component-lib

`hmctsUiCaseDetails` (pull request #1477) renders the case view from a host-supplied model, using `govuk-frontend` macros only.

| Area | Status | Notes |
|---|---|---|
| Heading and title lines | Done | Case number as `h1`. A `TitleDisplay` markdown title is not yet supported |
| Next step and Go | Done | `govukSelect` and `govukButton`, GET to `.../trigger?event=<id>`. Draft delete confirmation and "Ignore Warning and Go" are not covered |
| Tabs and URL fragments | Done | `govukTabs`; panel ids are kebab-case labels, unlike ExUI's label fragments (`#Case%20Details`). Default tab, tab show conditions and host tabs are not covered |
| Simple field values | Done for text, lines and nested groups | The model takes display strings. Formatting rules (dates, money, yes/no, fixed list labels, case references) are not yet in the library |
| Complex and collection fields | Done (one level of nesting) | Summary cards inside row values. `#TABLE(...)` collection tables are not covered |
| Case File View | Partial | Folders as `govukDetails` with a document name search. No document viewer, sort or move |
| Service Request / refunds | Partial | Message and Refunds `govukTable`. Payment history and paying a service request need the payments web component |
| Empty-value filtering, show conditions, label substitution | Not started | Today the host must apply them before building the model |
| History | Not started | |
| Linked cases | Not started | |
| Queries | Not started | |
| Case flags (read) and the flags banner | Not started | |
| Tasks, Roles and access, Hearings | Not started | Depend on Work Allocation, Access Management and HMC |
| Activity banner, callback errors, alerts | Not started | |
| Print, event history, access request, restricted access pages | Not started | |
| Reading the CCD case view JSON directly | Not started | An adapter from the v2 case view to `CaseDetailsContext` would let any service render its CCD tabs without hand-mapping |

### Suggested order

The order follows how many services each item affects and how much of the rest depends on it.

1. **A case view adapter:** CCD v2 case view JSON → `CaseDetailsContext`. It should include:
   - empty-value filtering;
   - show conditions;
   - label substitution;
   - the field formatting rules above.

   This unlocks every CCD-defined tab for every service.
2. **History tab and event history page.** Present on almost every case type, and needs no extra backend.
3. **Case flags read view and banner.** Common, with no extra backend calls.
4. **`#TABLE` collection tables and `TitleDisplay` headings.**
5. **Case File View document viewer, and Linked cases.** These need the case file and linked case APIs, and a decision on embedding `@hmcts/media-viewer`.
6. **Payment history and service requests.** Agree with the payments team how `@hmcts/ccpay-web-component` (an Angular library) can be used outside Angular, or what replaces it.
7. **Tasks, Roles and access, Hearings.** These need Work Allocation, Access Management and HMC through a BFF. Decide with those teams whether they stay as shared components.
8. **Access request and restricted access pages, activity banner, print.**

## Behaviours not to copy

These were found during the inventory and are worth fixing rather than recreating:

- `ReadNumberFieldComponent` formats any 16-digit number as a case reference (`palette/number/read-number-field.component.ts`).
- The Linked cases component removes the page's first `.govuk-heading-l`, `.heading-h2` and `.case-viewer-label` elements from the DOM (`palette/linked-cases/read-linked-cases-field.component.ts`).
- Only the first tab has an accessible label, and it is an instruction ("Please use left and right arrow keys…"). Focus does not move to the panel when the tab changes.
- The Next step select has an inline width; the toolkit's layout uses floats.
- `CaseFullAccessViewComponent.ngOnInit` calls `initDialog()` without using the result, so the delete-draft dialog opens without its intended configuration.
- The review specific access request page uses mock data (`getAccessManagementRequestReviewMockModel()`, marked TODO).
- The legacy redirect `case/:jurisdiction/:case-type/:cid` targets `:caseType`, a parameter it does not define (`rpx-xui-webapp` `src/app/app.routes.ts`).
- One default tab is hard-coded per case type in the shared library: `PRLAPPS → Summary`. Case types should use `defaultFocus` instead.
- The specific access success text is not translated, and nor are notification banner headings.

## Open questions

- **Host tabs.** Should Tasks, Roles and access, and Hearings become shared library components fed by a service's BFF, or stay in Manage Cases with the service linking out?
- **Embedded components.** `@hmcts/ccpay-web-component` and `@hmcts/media-viewer` are Angular libraries. Should they be published as custom elements for GOV.UK Frontend pages, hosted as separate pages, or replaced by GOV.UK-native equivalents from the payments and EM teams?
- **URL fragments.** Should tab fragments follow ExUI's labels, so existing links and task descriptions keep working, or the library's kebab-case ids?
- **Hand-off.** With the `ext:` event redirect already in place, what does a user need to return to Manage Cases for once a service hosts its own case view?

## Keeping this inventory current

Re-run the inventory when either repository changes the case view. To check for changes since the commits above:

```bash
git -C ccd-case-ui-toolkit log --oneline 491b22954..origin/master -- \
  projects/ccd-case-ui-toolkit/src/lib/shared/components/case-viewer \
  projects/ccd-case-ui-toolkit/src/lib/shared/components/palette
git -C rpx-xui-webapp log --oneline 880fbd2e1..origin/master -- src/cases api/proxy.config.ts
```

Start from `PaletteService.getFieldComponentClass` (field renderers), `CaseFullAccessViewComponent` (shell and tabs) and `rpx-xui-webapp` `src/cases/cases.module.ts` (host tabs). Update the commit table at the top when you do.
