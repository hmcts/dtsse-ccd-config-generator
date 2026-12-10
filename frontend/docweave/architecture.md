# Editor architecture

## Approach

Business rules declaratively build a `DocWeaveDocument` from the current
inputs. It exposes an immutable logical clause view for consumers while
Docweave privately retains the ProseMirror target node and runtime-only
interaction metadata:

```ts
function buildCurrentDocument(inputs: Inputs): DocWeaveDocument {
  return buildDoc((doc) => {
    doc.paragraph("heading", "IT IS ORDERED THAT:");

    if (inputs.includeFoo) {
      doc.paragraph("foo", buildRichText(inputs));
    }

    doc.orderedList("clauses", (list) => {
      list.item("parent", "Parent clause", (item) => {
        item.orderedList("subclauses", (subclauses) => {
          subclauses.item("first-subclause", "First subclause");
        });
      });
    });
  });
}

controller.render(buildCurrentDocument(inputs));
```

It is a pure function that builds a ProseMirror target node and its ephemeral
interaction metadata based on the inputs.

### Read-only inspection

Consumers inspect generated wording without traversing ProseMirror nodes:

```ts
document.textContent;
document.children.map((clause) => clause.textContent);
document.getClause("parent")?.textContent;
document.getClause("parent")?.children;
```

Paragraphs and list items are logical clauses. Their public IDs are exactly the
IDs supplied to `paragraph()` and `item()`, and must be globally unique within
the document. Ordered-list containers are omitted from the public hierarchy:
top-level list items appear in `document.children`, and nested list items appear
in their parent clause's `children`.

A clause's `textContent` contains its own wording and excludes nested clauses.
`document.textContent` contains the wording of the complete generated target,
using ProseMirror's plain-text serialization with newline block separators.
The document, clause objects and child arrays are immutable, and repeated
`getClause()` calls return the same clause view.

### Facts and source controls

Immutable generated values are declared as facts. A fact may identify the DOM
element that supplies its value:

```ts
content
  .text("The defence must be filed by ")
  .fact("defence-date", inputs.defenceDate, {
    sourceId: "adj-defence-date",
  });
```

The builder records source IDs beside the ProseMirror node in the opaque
`DocWeaveDocument`; they are not node attributes. The editor uses this sidecar
metadata to make a fact navigate to its source control. A composite source
scrolls into view and its first enabled form control receives focus.

Editor state is persisted separately as a `DocWeaveSnapshot`, obtained with
`controller.getSnapshot()` and restored with `initialSnapshot`. A host that
posts it with a form passes the form field as `field`: the editor starts from
the snapshot in it and writes every change to it, and reports a field it
cannot read to `onError`, leaving it unwritten until the host empties it. Snapshot JSON
contains only the current and generated ProseMirror documents, never source
control IDs.

A snapshot is opaque to services: they store it and hand it back, and ask
Docweave about it rather than reading its JSON. A snapshot from outside, such
as a posted form field, goes through `parseSnapshot`, which takes the JSON or
the parsed value and throws an `InvalidSnapshotError` whose `code` says whether
it is `malformed`, an `unsupported-version` or an `invalid-document`: one whose
reader's document drops a generated clause or fact. Loading,
`renderHtml`, `renderText` and `describeChanges` all make the same check.

`renderHtml(snapshot)` renders the reader's document as the final HTML on the
server or in a browser, without requiring a DOM, using the output schema's
serialization rules to write escaped HTML. `renderText(snapshot)` gives it as
plain text, one line per paragraph or heading. `describeChanges(snapshot)`
counts the clauses the reader wrote and the generated clauses they changed, in
wording or formatting, so a service can tell someone reviewing it what
changed. It compares the document as it is with the generated one, so it is
not a history. `renderHtml(snapshot, { changes: true })` marks those clauses
as the editor marks them for the reader: each carries the
`docweave-clause--inserted` or `--modified` class and the words the editor
says before it for a screen reader, so the editor's stylesheet shows someone
else, statically, what the reader saw. A clause is
the same unit the editor marks and reverts, described under
[Editing generated clauses](#editing-generated-clauses).

### Generated node identity

Internally, generated paragraphs, list items, ordered lists and generated text
share one globally unique managed `id` attribute so the same reconciliation
algorithm can handle them. These private values use node-specific namespaces,
for example `paragraph:order-text`, `ordered-list:order-clauses`,
`item:give-possession` and
`generated-text:item:give-possession:deadline`. They are distinct from the
prefix-free public clause IDs. User-authored nodes have no managed ID and are
preserved while the generated clause or top-level list containing them remains.

Generated documents obey these invariants:

- Managed IDs are globally unique.
- An existing managed ID retains its node type and managed parent.
- Reconciliation moves a generated clause to its new place with the reader's
  content that follows it, and a list item's or paragraph's facts take their
  order from its new wording.
- A paragraph whose generated wording changes, including its facts being added,
  removed or reordered, is rebuilt from the new wording, replacing any edits
  the reader made to it.
- A render that cannot be reconciled, such as one moving a clause to another
  parent, replaces the reader's document with the generated one and reports
  why (see [Changing how documents are built](#changing-how-documents-are-built)).

ProseMirror's schema validates every generated and restored document.
`buildDoc` additionally rejects duplicate managed IDs. Before reconciliation,
the editor validates both generated documents and rejects any transition that
violates the remaining identity and structure invariants. Restored documents
are also checked against their generated baseline before the editor is created.

### Accessibility

The editor is used by judges, some of whom read with a screen reader or work
from the keyboard alone, so nothing the editor shows only in colour or only to
the mouse is the whole story:

- The ProseMirror surface is exposed as a named multiline text box; the name
  comes from the `label` editor option.
- A fact with a source control is a link with the role description "generated
  field", and its `aria-details` names the source control so a screen reader
  can read the control's label without leaving the document. Its
  `aria-description` is the field's name: the fact's `label` option, or else
  the label or fieldset legend of its source control on the page (a radio or
  checkbox is named after its legend, not its own option label).
- Alt+Shift+Down and Alt+Shift+Up select the next or previous fact, wrapping
  round, and announce its name, value and position ("Field 2 of 5").
- Each `render()` after the first reports which facts changed value, and the
  editor announces it: "Order updated: Possession deadline is now 2 October
  2026.
- Going to a source control offers a way back: a "Return to document" button
  inserted after the whole control (its fieldset, group or GOV.UK form group,
  so a radio keeps its label beside it), and Mod+Alt+D anywhere on the page. Either
  reselects the fact by its managed ID, which reconciliation preserves, so the
  reader lands on the same field with its new value announced.
- Inserted and modified clauses carry a visually hidden marker ("Inserted
  clause.", "Modified clause.") before their wording, beside the gutter button
  that reverts them. The button works from the keyboard, and the shortcut
  Mod+Alt+Z reverts the clause at the cursor without tabbing to it.
- A polite live region under the surface announces an edit the invariants
  refused, and a clause that was reverted.
- Tab and Shift+Tab indent and outdent a numbered clause the reader added, and
  a refused outdent there is announced. Anywhere else a move is refused or
  there is nothing to indent beneath, including every generated clause, the
  editor leaves them to the browser, so Tab always moves on to the next control
  and the document is never a keyboard trap.
- The toolbar follows the toolbar pattern: one Tab stop, arrow keys between
  buttons, Alt+F10 to reach it from the document. Alt+0 opens a dialog listing
  every shortcut.

The interactive documentation runs axe-core over every section with its editor
mounted, so a regression in the markup fails the build.

### Editing generated clauses

Users may edit the content of generated clauses but may not delete, reparent or
reorder them. This keeps the generated document structure authoritative while
allowing wording to be tailored. ID-less user-authored clauses may still be
indented and outdented.

These rules are enforced by a transaction filter rather than individual editor
commands, so they also apply to structural changes attempted through keyboard,
toolbar, paste or drag interactions. An ordinary transaction must retain the
exact managed ID set, node types, parents and sibling positions. A transaction
that would add managed content or remove managed generated text is rejected for
the same reason.

Reconciliation transactions are explicitly exempt from this protection because
the newly generated target may legitimately add or remove managed children at
the document root or within managed containers.

## Reconciliation

When the inputs change, `buildDoc` derives an updated `DocWeaveDocument`.

The reconciliation process then runs to update the view, comparing the existing
view state, the previous target and the new target:

- Replace a generated clause's ordinary content when its newly built reference
  wording differs from the previous target.
- Otherwise, preserve direct edits to the clause's ordinary content while
  updating its managed descendants.
- Insert and remove managed children at the document root and within managed
  containers. A new child goes after the generated node before it and after any
  of the reader's own content that follows that node, so what the reader added
  after a generated clause stays next to it. Wording the reader wrote as a
  lead-in to the next generated clause is therefore separated from it by a
  clause added between the two. When a render adds a nested list to a clause
  the reader has given subclauses of their own, its generated subclauses go in
  together ahead of the reader's.
- Preserve user-authored content where it belongs to clauses still present in
  the document.

Removing a generated clause also removes any user-authored content inside it.
Removing a top-level generated list removes the whole list, including independent
clauses the reader added between its generated items. This also happens when its
last generated item is removed: the builder omits the now-empty generated list.
This is intentional; the reader's additions belong to that part of the document.
Reconciliation is not an undoable edit, so neither Undo nor generating that list
again restores the removed wording. Applications should keep a generated item in
the list if the reader's additions must survive changes to its optional items.

When only a nested generated list is removed and its parent clause remains,
user-authored subclauses remain under that parent in an unmanaged list.

## Changing how documents are built

A stored snapshot holds the reader's document and the generated document it was
last reconciled against. When an application changes how it builds a document,
the next render reconciles every stored snapshot with the new output, so treat
the change as a data migration of every saved document. Docweave runs no
migrations of its own.

### Supported: the reader's document follows the change

| Change to the generated document | What happens to the reader's edits |
| --- | --- |
| A fact's value | Kept. The fact shows the new value and keeps the reader's formatting. |
| A clause's or paragraph's wording, including its facts being added, removed or reordered | The clause's wording is rebuilt from the new wording, and the reader's edits to it are lost. A list item keeps the reader's subclauses. |
| A clause added | It goes after the generated clause before it and the reader's content that follows that clause. |
| A clause removed | It goes with any of the reader's content inside it. A removed top-level list takes the reader's clauses in it too. |
| Clauses reordered within the document or a list | Each moves with the reader's content that follows it. |
| A nested list added to or removed from a clause | The reader's subclauses of that clause are kept. Bullets the reader gave it become a clause of their own after it when a numbered list arrives. |
| A clause's ID changed | Treated as one clause removed and another added, so the reader's edits to it are lost. Change an ID to start a clause afresh on purpose. |

### Not supported: the reader's document starts again

A clause that keeps its ID but moves to another parent, such as from one list to
another or into or out of a nested list, cannot be reconciled. Renaming a list
moves every clause in it to a new parent, so it does the same. Nor can a render
that fails for any other reason. The render then replaces the reader's document
with the generated one, losing all of the reader's edits. `createDocEditor`
calls `onReset` with the error, mounted or headless, and a mounted editor
announces that the edits could not be kept. The new document is reported to
`onChange`, and the render is not undoable, so a host that saves on change
overwrites the saved edits: log what `onReset` is given, as a reconciliation bug
also shows up there. Give a moved
clause a new ID to lose only the edits to that clause.

### Not supported: errors

- An invalid generated document, such as one with duplicate IDs, makes
  `buildDoc` or `render` throw. That is a bug in the application, for its tests to find.
- A snapshot Docweave cannot read makes `parseSnapshot`, `renderHtml` and
  `describeChanges` throw an `InvalidSnapshotError`, and `createDocEditor` with
  a `field` reports it to `onError`. That includes a snapshot of another
  version, and one with nodes or attributes the current schema refuses. A
  Docweave release that changes the snapshot version or the schema in a way
  older snapshots fail needs stored snapshots migrated before it is used.

### Checking a change

Behaviour tests that build documents afresh do not exercise any of this. Keep
snapshots saved by the previous release as test fixtures, and check that the
new build renders each one without calling `onReset`.

## Template search

The HTTP template provider extracts wording from the saved content and sends it
in the backend's `searchableText` field on create and update. Formatting within a
word does not split it, block boundaries separate words, and unresolved dates are
left out. The backend combines that wording with the title and tags.

Templates saved by older clients without searchable wording need to be saved
again before searches can find them by their wording.
