import assert from "node:assert/strict";
import { describe, it } from "node:test";

import {
  buildDoc,
  createDocEditor,
  describeChanges,
  type DocWeaveSnapshot,
  renderHtml,
} from "../src/index.js";
import {
  clauses,
  edited,
  generatedOrder,
  type NodeJSON,
  userClause,
} from "./fixtures/order.js";

describe("describeChanges", () => {
  it("finds no changes in a document as generated", () => {
    assert.deepEqual(describeChanges(generatedOrder()), { inserted: 0, modified: 0 });
  });

  it("counts the clauses the reader wrote", () => {
    const snapshot = edited(generatedOrder(), (current) => {
      clauses(current).push(userClause("The defendant may apply to vary this order."));
      current.content!.push({ type: "paragraph", attrs: { id: null }, content: [{ type: "text", text: "Dated today." }] });
    });

    assert.deepEqual(describeChanges(snapshot), { inserted: 2, modified: 0 });
  });

  it("counts the generated clauses the reader reworded, not the paragraphs inside them", () => {
    const snapshot = edited(generatedOrder(), (current) => {
      clauses(current)[1]!.content![0]!.content = [{ type: "text", text: "There is no order for costs." }];
    });

    assert.deepEqual(describeChanges(snapshot), { inserted: 0, modified: 1 });
  });

  it("does not count a clause whose nested clause alone changed", () => {
    const controller = createDocEditor();
    controller.render(buildDoc((doc) => {
      doc.orderedList("clauses", (list) => {
        list.item("parent", "Parent clause.", (item) => {
          item.orderedList("children", (children) => children.item("child", "Child clause."));
        });
      });
    }));
    const snapshot = edited(controller.getSnapshot(), (current) => {
      const child = current.content![0]!.content![0]!.content![1]!.content![0]!;
      child.content![0]!.content = [{ type: "text", text: "Reworded child." }];
    });

    assert.deepEqual(describeChanges(snapshot), { inserted: 0, modified: 1 });
  });

  it("counts a heading the reader added, since Docweave generates none", () => {
    const snapshot = edited(generatedOrder(), (current) => {
      current.content!.unshift({ type: "heading", attrs: { level: 2 }, content: [{ type: "text", text: "Order" }] });
    });

    assert.deepEqual(describeChanges(snapshot), { inserted: 1, modified: 0 });
  });
});

describe("describeChanges in a document with clauses at every level", () => {
  /**
   * Clauses three levels deep, with bold wording and a fact inside them, so a
   * clause is found wherever it is and never in a paragraph's own wording.
   */
  function nestedOrder(): DocWeaveSnapshot {
    const controller = createDocEditor();
    controller.render(buildDoc((doc) => {
      doc.paragraph("heading", (content) => content.text("IT IS ORDERED THAT:"));
      doc.orderedList("clauses", (list) => {
        list.item("top", (content) => content.text("Top clause by ").fact("date", "1 May").text("."), (item) => {
          item.orderedList("middle-list", (middle) => {
            middle.item("middle", "Middle clause.", (middleItem) => {
              middleItem.orderedList("bottom-list", (bottom) => bottom.item("bottom", "Bottom clause."));
            });
          });
        });
        list.item("second", "Second clause.");
      });
    }));
    return controller.getSnapshot();
  }
  const top = (current: NodeJSON) => current.content![1]!.content![0]!;
  const middle = (current: NodeJSON) => top(current).content![1]!.content![0]!;
  const bottom = (current: NodeJSON) => middle(current).content![1]!.content![0]!;

  it("finds no changes in the document as generated, at any level", () => {
    const snapshot = nestedOrder();
    assert.deepEqual(describeChanges(snapshot), { inserted: 0, modified: 0 });
    assert.doesNotMatch(renderHtml(snapshot, { changes: true }), /docweave-clause--/u);
  });

  it("counts a clause reworded at each level once, and the reader's clauses at each level", () => {
    const snapshot = edited(nestedOrder(), (current) => {
      bottom(current).content![0]!.content = [{ type: "text", text: "Reworded bottom." }];
      middle(current).content![0]!.content = [
        { type: "text", text: "Middle clause, ", marks: [{ type: "strong" }] },
        { type: "text", text: "reworded." },
      ];
      middle(current).content![1]!.content!.push(userClause("The reader's bottom clause."));
      top(current).content![1]!.content!.push(userClause("The reader's middle clause."));
      clauses(current).push(userClause("The reader's top clause."));
    });

    assert.deepEqual(describeChanges(snapshot), { inserted: 3, modified: 2 });
    const html = renderHtml(snapshot, { changes: true });
    assert.equal(html.match(/docweave-clause--inserted/gu)?.length, 3);
    assert.equal(html.match(/docweave-clause--modified/gu)?.length, 2);
  });

  it("describes the same snapshot the same way when asked again", () => {
    const snapshot = edited(nestedOrder(), (current) => {
      bottom(current).content![0]!.content = [{ type: "text", text: "Reworded bottom." }];
    });

    assert.deepEqual(describeChanges(snapshot), { inserted: 0, modified: 1 });
    assert.deepEqual(describeChanges(snapshot), { inserted: 0, modified: 1 });
    assert.deepEqual(describeChanges(nestedOrder()), { inserted: 0, modified: 0 });
  });
});
