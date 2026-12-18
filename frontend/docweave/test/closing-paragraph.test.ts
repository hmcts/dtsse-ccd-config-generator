import assert from "node:assert/strict";
import { describe, it } from "node:test";

import { EditorState, TextSelection } from "prosemirror-state";

import { getDocumentNode } from "../src/builder.js";
import { deleteUserAuthoredNode, restoreGeneratedNode } from "../src/diff-styling.js";
import { buildDoc, createDocEditor, describeChanges, renderHtml, renderText } from "../src/index.js";
import { hasSameManagedStructure } from "../src/invariants.js";
import { indentListItem } from "../src/keymap.js";
import { reconcileDocument } from "../src/reconciliation.js";
import { editorSchema } from "../src/schema.js";

interface Order {
  condition?: string;
  payments?: boolean;
  closing?: string;
  amount?: string;
}

const order = ({ condition = "Pay:", payments = true, closing = "Then costs of ", amount = "£1" }: Order = {}) =>
  buildDoc((doc) => {
    doc.orderedList("clauses", (list) => {
      list.item("condition", condition, (item) => {
        if (!payments) return;
        item.orderedList("payments", (subclauses) => subclauses.item("monthly", "£50 a month"));
        item.closingParagraph("allocation", (content) => content.text(closing).fact("amount", amount));
      });
      list.item("end", "The end.");
    });
  });

type Document = ReturnType<typeof getDocumentNode>;

function positionOf(doc: Document, text: string): number {
  let found = -1;
  doc.descendants((node, position) => {
    if (node.isText && node.text!.includes(text)) found = position + node.text!.indexOf(text);
  });
  assert.notEqual(found, -1, `"${text}" is not in the document`);
  return found;
}

const stateOf = (doc: Document) => EditorState.create({ schema: editorSchema, doc });
const type = (doc: Document, before: string, text: string): Document =>
  stateOf(doc).tr.insertText(text, positionOf(doc, before)).doc;
const render = (live: Document, previous: Order, target: Order): Document => {
  const { doc } = reconcileDocument(
    stateOf(live).tr,
    getDocumentNode(order(previous)),
    getDocumentNode(order(target)),
  );
  doc.check();
  return doc;
};
const lines = (doc: Document): string[] => doc.textBetween(0, doc.content.size, "\n").split("\n");

describe("closing paragraph", () => {
  it("follows the item's nested list, under its number", () => {
    const controller = createDocEditor();
    controller.render(order());
    const snapshot = controller.getSnapshot();

    assert.equal(
      renderHtml(snapshot),
      '<ol><li><p>Pay:</p><ol type="i"><li><p>£50 a month</p></li></ol><p>Then costs of £1</p></li><li><p>The end.</p></li></ol>',
    );
    assert.equal(renderText(snapshot), "Pay:\n£50 a month\nThen costs of £1\nThe end.");
    assert.deepEqual(order().getClause("condition")?.children.map(({ id }) => id), ["monthly", "allocation"]);
    assert.equal(order().getClause("condition")?.textContent, "Pay:");
  });

  it("needs a nested list to follow", () => {
    assert.throws(
      () => buildDoc((doc) => doc.orderedList("clauses", (list) =>
        list.item("condition", "Pay:", (item) => item.closingParagraph("closing", "Then")))),
      /after its nested ordered list/,
    );
  });

  it("comes and goes with the nested list", () => {
    const without = getDocumentNode(order({ payments: false }));
    const added = render(without, { payments: false }, {});
    assert.ok(added.eq(getDocumentNode(order())));
    assert.ok(render(type(added, "Pay:", "Please "), {}, { payments: false }).eq(type(without, "Pay:", "Please ")));
  });

  it("keeps the reader's edits to it while its facts and the clause around it change", () => {
    const edited = type(getDocumentNode(order()), "costs of", "any ");
    assert.deepEqual(
      lines(render(edited, {}, { amount: "£2", condition: "Now pay:" })),
      ["Now pay:", "£50 a month", "Then any costs of £2", "The end."],
    );
    assert.deepEqual(
      lines(render(edited, {}, { closing: "Finally " })),
      ["Pay:", "£50 a month", "Finally £1", "The end."],
    );
  });

  it("keeps edits to the clause when only the closing paragraph changes", () => {
    const edited = type(getDocumentNode(order()), "Pay:", "Please ");
    assert.deepEqual(
      lines(render(edited, {}, { closing: "Finally " })),
      ["Please Pay:", "£50 a month", "Finally £1", "The end."],
    );
  });

  it("is marked and reverted as a clause of its own", () => {
    const generated = getDocumentNode(order());
    const controller = createDocEditor();
    controller.render(order());
    const edited = type(type(generated, "costs of", "any "), "Pay:", "Please ");
    const snapshot = { ...controller.getSnapshot(), current: edited.toJSON() };
    assert.deepEqual(describeChanges(snapshot), { inserted: 0, modified: 2 });
    assert.match(
      renderHtml(snapshot, { changes: true }),
      /<p class="docweave-clause docweave-clause--modified"><span[^>]*>Modified clause. <\/span>Then any costs of £1<\/p>/,
    );

    const closing = generated.firstChild!.firstChild!.lastChild!;
    const closingPosition = positionOf(edited, "Then") - 1;
    const closingReverted = restoreGeneratedNode(stateOf(edited), closingPosition, closing)!.doc;
    assert.deepEqual(lines(closingReverted), ["Please Pay:", "£50 a month", "Then costs of £1", "The end."]);
    const clauseReverted = restoreGeneratedNode(stateOf(edited), 1, generated.firstChild!.firstChild!)!.doc;
    assert.deepEqual(lines(clauseReverted), ["Pay:", "£50 a month", "Then any costs of £1", "The end."]);
    assert.equal(deleteUserAuthoredNode(stateOf(edited), closingPosition), undefined);
  });

  it("does not indent the next clause beneath the one it closes", () => {
    const generated = getDocumentNode(order());
    const added = stateOf(generated).tr.insert(
      generated.firstChild!.firstChild!.nodeSize + 1,
      editorSchema.node("list_item", null, editorSchema.node("paragraph", null, editorSchema.text("Mine"))),
    ).doc;
    assert.ok(hasSameManagedStructure(generated, added));
    const state = EditorState.create({
      doc: added,
      selection: TextSelection.create(added, positionOf(added, "Mine")),
    });
    assert.equal(indentListItem(state, () => assert.fail("indented")), false);
  });
});
