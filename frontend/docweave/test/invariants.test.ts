import assert from "node:assert/strict";
import { describe, it } from "node:test";

import {
  buildDoc as buildDocWeaveDocument,
  getDocumentNode,
} from "../src/builder.js";
import {
  assertCurrentDocumentMatchesGenerated,
  assertValidGeneratedDocument,
  assertValidGeneratedDocumentTransition,
  hasSameManagedStructure,
} from "../src/invariants.js";
import { editorSchema } from "../src/schema.js";

const buildDoc = (
  define: Parameters<typeof buildDocWeaveDocument>[0],
) => getDocumentNode(buildDocWeaveDocument(define));

describe("generated document invariants", () => {
  it("uses the ProseMirror schema to reject invalid document structure", () => {
    const invalidList = editorSchema.nodes.ordered_list!.create(
      { id: "ordered-list:invalid" },
      editorSchema.node("paragraph", null, editorSchema.text("Not an item")),
    );
    const invalidDocument = editorSchema.nodes.doc!.create(null, invalidList);

    assert.throws(
      () => assertValidGeneratedDocument(invalidDocument),
      /Invalid content for node ordered_list/,
    );
  });

  it("rejects duplicate managed IDs anywhere in a generated document", () => {
    const duplicateItems = [
      editorSchema.node(
        "list_item",
        { id: "item:duplicate" },
        editorSchema.node("paragraph", null, editorSchema.text("First")),
      ),
      editorSchema.node(
        "list_item",
        { id: "item:duplicate" },
        editorSchema.node("paragraph", null, editorSchema.text("Second")),
      ),
    ];
    const duplicateIdDocument = editorSchema.node(
      "doc",
      null,
      editorSchema.node(
        "ordered_list",
        { id: "ordered-list:clauses" },
        duplicateItems,
      ),
    );

    assert.throws(
      () => assertValidGeneratedDocument(duplicateIdDocument),
      { message: "Duplicate managed node ID: item:duplicate" },
    );
  });

  it("rejects duplicate empty-string managed IDs", () => {
    const duplicateIdDocument = editorSchema.node("doc", null, [
      editorSchema.node("paragraph", { id: "" }, editorSchema.text("First")),
      editorSchema.node("paragraph", { id: "" }, editorSchema.text("Second")),
    ]);

    assert.throws(
      () => assertValidGeneratedDocument(duplicateIdDocument),
      { message: "Duplicate managed node ID: " },
    );
  });

  it("rejects changing the node type for an existing managed ID", () => {
    const previous = editorSchema.node(
      "doc",
      null,
      editorSchema.node(
        "paragraph",
        { id: "managed" },
        editorSchema.text("Paragraph"),
      ),
    );
    const target = editorSchema.node(
      "doc",
      null,
      editorSchema.node(
        "ordered_list",
        null,
        editorSchema.node(
          "list_item",
          { id: "managed" },
          editorSchema.node("paragraph", null, editorSchema.text("Item")),
        ),
      ),
    );

    assert.throws(
      () => assertValidGeneratedDocumentTransition(previous, target),
      { message: "Managed node changed type: managed" },
    );
  });

  it("rejects moving an existing managed node to another managed parent", () => {
    const previous = buildDoc((doc) => {
      doc.orderedList("first", (list) => {
        list.item("moved", "Moved");
        list.item("first-retained", "First retained");
      });
      doc.orderedList("second", (list) => {
        list.item("second-retained", "Second retained");
      });
    });
    const target = buildDoc((doc) => {
      doc.orderedList("first", (list) => {
        list.item("first-retained", "First retained");
      });
      doc.orderedList("second", (list) => {
        list.item("second-retained", "Second retained");
        list.item("moved", "Moved");
      });
    });

    assert.throws(
      () => assertValidGeneratedDocumentTransition(previous, target),
      { message: "Managed node changed parent: item:moved" },
    );
  });

  it("allows a paragraph's facts to be reordered, added or removed", () => {
    const paragraphWithFacts = (ids: readonly string[]) =>
      buildDoc((doc) => {
        doc.paragraph("terms", (content) => {
          for (const id of ids) content.fact(id, id);
        });
      });
    const transitions = [
      [["first", "second"], ["second", "first"]],
      [["first"], ["first", "second"]],
      [["first", "second"], ["second"]],
      [[], ["first"]],
    ] as const;

    for (const [from, to] of transitions) {
      assert.doesNotThrow(() =>
        assertValidGeneratedDocumentTransition(
          paragraphWithFacts(from),
          paragraphWithFacts(to),
        )
      );
    }
  });

  it("allows managed children to change at the root and in managed containers", () => {
    const previous = buildDoc((doc) => {
      doc.orderedList("clauses", (list) => {
        list.item("parent", "Payment is due soon");
      });
    });
    const target = buildDoc((doc) => {
      doc.paragraph("heading", "IT IS ORDERED THAT:");
      doc.orderedList("clauses", (list) => {
        list.item("parent", (content) => {
          content.text("Payment is due by ").fact("date", "1 October");
        });
        list.item("costs", "Pay the claimant's costs");
      });
    });

    assert.doesNotThrow(() =>
      assertValidGeneratedDocumentTransition(previous, target)
    );
    assert.doesNotThrow(() =>
      assertValidGeneratedDocumentTransition(target, previous)
    );
  });

  it("allows an existing managed node's value to change", () => {
    const orderWithDate = (date: string) =>
      buildDoc((doc) => {
        doc.paragraph("deadline", (content) => {
          content.fact("date", date);
        });
      });

    assert.doesNotThrow(() =>
      assertValidGeneratedDocumentTransition(
        orderWithDate("1 October"),
        orderWithDate("2 October"),
      )
    );
  });

  it("rejects a restored current document with different managed structure", () => {
    const generated = buildDoc((doc) => {
      doc.paragraph("heading", "Generated");
    });
    const current = editorSchema.node(
      "doc",
      null,
      editorSchema.node(
        "paragraph",
        null,
        editorSchema.text("User-authored replacement"),
      ),
    );

    assert.throws(
      () => assertCurrentDocumentMatchesGenerated(current, generated),
      {
        message:
          "Current document does not preserve the generated managed structure",
      },
    );
  });

  it("rejects a restored current document with a generated clause beneath a user-authored clause", () => {
    const generated = buildDoc((doc) => {
      doc.orderedList("clauses", (list) => {
        list.item("generated", "Generated wording");
      });
    });
    const current = editorSchema.node(
      "doc",
      null,
      editorSchema.node("ordered_list", { id: "ordered-list:clauses" }, [
        editorSchema.node("list_item", null, [
          editorSchema.node(
            "paragraph",
            null,
            editorSchema.text("User-authored clause"),
          ),
          editorSchema.node(
            "ordered_list",
            null,
            generated.firstChild!.firstChild!,
          ),
        ]),
      ]),
    );

    assert.throws(
      () => assertCurrentDocumentMatchesGenerated(current, generated),
      {
        message:
          "Current document does not preserve the generated managed structure",
      },
    );
  });

  it("allows restored current documents to contain ordinary user edits", () => {
    const generated = buildDoc((doc) => {
      doc.orderedList("clauses", (list) => {
        list.item("generated", "Generated wording");
      });
    });
    const editedGeneratedItem = editorSchema.node(
      "list_item",
      { id: "item:generated" },
      editorSchema.node(
        "paragraph",
        null,
        editorSchema.text("Judge-edited wording"),
      ),
    );
    const userAuthoredItem = editorSchema.node(
      "list_item",
      null,
      editorSchema.node(
        "paragraph",
        null,
        editorSchema.text("User-authored clause"),
      ),
    );
    const current = editorSchema.node(
      "doc",
      null,
      editorSchema.node(
        "ordered_list",
        { id: "ordered-list:clauses" },
        [editedGeneratedItem, userAuthoredItem],
      ),
    );

    assert.doesNotThrow(() =>
      assertCurrentDocumentMatchesGenerated(current, generated)
    );
  });
});

// The answers are remembered for each document, which ProseMirror never
// changes, so asking again must give the same answer, a refusal included.
describe("generated document invariants asked again about the same document", () => {
  const duplicateIdDocument = () => editorSchema.node("doc", null, [
    editorSchema.node("paragraph", { id: "paragraph:twice" }, editorSchema.text("First")),
    editorSchema.node("paragraph", { id: "paragraph:twice" }, editorSchema.text("Second")),
  ]);

  it("rejects a document with duplicate IDs every time", () => {
    const document = duplicateIdDocument();
    for (let attempt = 0; attempt < 3; attempt += 1) {
      assert.throws(
        () => assertValidGeneratedDocument(document),
        { message: "Duplicate managed node ID: paragraph:twice" },
      );
    }
  });

  it("rejects a document the schema refuses every time", () => {
    const document = editorSchema.nodes.doc!.create(
      null,
      editorSchema.nodes.ordered_list!.create(
        { id: "ordered-list:invalid" },
        editorSchema.node("paragraph", null, editorSchema.text("Not an item")),
      ),
    );
    for (let attempt = 0; attempt < 3; attempt += 1) {
      assert.throws(
        () => assertValidGeneratedDocument(document),
        /Invalid content for node ordered_list/,
      );
    }
  });

  it("keeps a valid document valid when asked again", () => {
    const document = buildDoc((doc) => {
      doc.paragraph("heading", "IT IS ORDERED THAT:");
      doc.orderedList("clauses", (list) => list.item("first", "First clause"));
    });
    for (let attempt = 0; attempt < 3; attempt += 1) {
      assert.doesNotThrow(() => assertValidGeneratedDocument(document));
      assert.doesNotThrow(() => assertValidGeneratedDocumentTransition(document, document));
      assert.doesNotThrow(() => assertCurrentDocumentMatchesGenerated(document, document));
    }
  });

  it("finds a document's structure unchanged by a transaction that leaves it as it was", () => {
    const document = buildDoc((doc) => {
      doc.orderedList("clauses", (list) => list.item("first", "First clause"));
    });
    assert.equal(hasSameManagedStructure(document, document), true);
  });

  it("still refuses a document with duplicate IDs compared with itself", () => {
    const document = duplicateIdDocument();
    assert.equal(hasSameManagedStructure(document, document), false);
    assert.equal(hasSameManagedStructure(document, document), false);
  });

  it("tells apart documents equal in content but not the same object", () => {
    const build = () => buildDoc((doc) => {
      doc.orderedList("clauses", (list) => {
        list.item("first", "First clause");
        list.item("second", "Second clause");
      });
    });
    const reordered = buildDoc((doc) => {
      doc.orderedList("clauses", (list) => {
        list.item("second", "Second clause");
        list.item("first", "First clause");
      });
    });
    const document = build();
    assert.equal(hasSameManagedStructure(document, build()), true);
    assert.equal(hasSameManagedStructure(document, reordered), false);
    // Asked again, now that the answers above are remembered.
    assert.equal(hasSameManagedStructure(document, reordered), false);
    assert.throws(
      () => assertCurrentDocumentMatchesGenerated(reordered, document),
      /does not preserve the generated managed structure/,
    );
  });
});
