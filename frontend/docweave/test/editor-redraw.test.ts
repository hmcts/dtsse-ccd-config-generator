import assert from "node:assert/strict";
import { afterEach, beforeEach, describe, it } from "node:test";

import { JSDOM } from "jsdom";

import { installJsdomGlobals } from "./jsdom-globals.js";

const settle = () => new Promise((resolve) => setTimeout(resolve, 0));

/**
 * The editor redraws only what an edit changes: a clause's revert marker and a
 * list's number stay as they were drawn while the reader works elsewhere, and
 * still act on the clause they belong to.
 */

let dom: JSDOM;
let restoreGlobals: () => void;
/** Destroyed after each test, so a failed assertion cannot leave an editor behind. */
let editors: Array<{ destroy(): void }>;

beforeEach(() => {
  dom = new JSDOM(`<!doctype html><div id="editor"></div>`, {
    pretendToBeVisual: true,
  });
  restoreGlobals = installJsdomGlobals(dom);
  editors = [];
});

afterEach(async () => {
  for (const editor of editors) editor.destroy();
  await settle();
  restoreGlobals();
});


function surface(): HTMLElement {
  return dom.window.document.querySelector<HTMLElement>("#editor .ProseMirror")!;
}

/** The clause's own wording, without the words its marker says. */
function clauseText(clause: Element): string {
  const copy = clause.cloneNode(true) as Element;
  for (const marker of copy.querySelectorAll(".docweave-editor__clause-marker")) {
    marker.remove();
  }
  for (const nested of copy.querySelectorAll("ol")) nested.remove();
  return copy.textContent!;
}

function clauseContaining(text: string): HTMLElement {
  const clause = [...surface().querySelectorAll<HTMLElement>("li, p")]
    .find((element) => clauseText(element).includes(text));
  if (!clause) throw new Error(`Clause not found: ${text}`);
  return clause;
}

/** Types at the end of a clause's wording, as the browser reports typing. */
async function typeInto(clauseWording: string, typed: string): Promise<void> {
  const walker = dom.window.document.createTreeWalker(
    clauseContaining(clauseWording),
    dom.window.NodeFilter.SHOW_TEXT,
  );
  let text = walker.nextNode() as Text | null;
  while (text && (
    text.parentElement?.closest(".docweave-editor__clause-marker") ||
    !text.data.includes(clauseWording)
  )) {
    text = walker.nextNode() as Text | null;
  }
  if (!text) throw new Error(`Wording not found: ${clauseWording}`);
  text.appendData(typed);
  await settle();
}

/**
 * Compares elements by identity. A failing assert.equal would print both,
 * and printing a jsdom element walks its whole window.
 */
function assertSameElement(
  actual: Element | null | undefined,
  expected: Element | null | undefined,
  message: string,
): void {
  assert.ok(actual === expected, message);
}

function markerOf(clause: Element): HTMLElement | null {
  return clause.querySelector<HTMLElement>(
    ":scope > .docweave-editor__clause-marker, :scope > p > .docweave-editor__clause-marker",
  );
}

describe("redrawing the editor", () => {
  async function orderEditor(value = "1 October") {
    const { buildDoc, createDocEditor } = await import("../src/index.js");
    const controller = createDocEditor({ mount: "#editor" });
    editors.push(controller);
    const order = (date: string) => buildDoc((doc) => {
      doc.paragraph("heading", (content) => {
        content.text("Order made on ").fact("made-on", date);
      });
      doc.orderedList("clauses", (list) => {
        list.item("first", "First clause.");
        list.item("second", "Second clause.");
        list.item("third", "Third clause.");
      });
    });
    controller.render(order(value));
    return { controller, order };
  }

  it("keeps a clause's revert marker while the reader edits another clause", async () => {
    await orderEditor();
    await typeInto("Second clause.", " Amended.");
    const marker = markerOf(clauseContaining("Second clause. Amended."));
    assert.ok(marker, "the edited clause is marked");

    // Typing earlier in the document moves the marked clause along.
    await typeInto("First clause.", " Also amended.");
    await typeInto("Third clause.", " Changed too.");

    assertSameElement(
      markerOf(clauseContaining("Second clause. Amended.")),
      marker,
      "the marker is the one drawn before",
    );
    assert.ok(markerOf(clauseContaining("First clause. Also amended.")));
    assert.ok(
      markerOf(clauseContaining("First clause. Also amended.")) !== marker,
      "the other clause has a marker of its own",
    );
  });

  it("reverts the clause a kept marker belongs to after the clauses before it change", async () => {
    await orderEditor();
    await typeInto("Second clause.", " Amended.");
    await typeInto("First clause.", " Also amended.");

    markerOf(clauseContaining("Second clause. Amended."))!
      .querySelector<HTMLButtonElement>(".docweave-editor__revert")!
      .click();

    assert.deepEqual(
      [...surface().querySelectorAll("li")].map(clauseText),
      ["First clause. Also amended.", "Second clause.", "Third clause."],
    );
    assert.ok(markerOf(clauseContaining("Second clause.")) === null, "the reverted clause is unmarked");
    assert.ok(markerOf(clauseContaining("First clause. Also amended.")));
  });

  it("keeps focus on a revert button while a render changes the document", async () => {
    const { controller, order } = await orderEditor();
    await typeInto("Second clause.", " Amended.");
    const button = markerOf(clauseContaining("Second clause. Amended."))!
      .querySelector<HTMLButtonElement>(".docweave-editor__revert")!;
    button.focus();
    assertSameElement(dom.window.document.activeElement, button, "the revert button has focus");

    controller.render(order("2 October"));

    assert.match(surface().textContent!, /Order made on 2 October/u);
    assertSameElement(dom.window.document.activeElement, button, "the revert button has focus");
    button.click();
    assert.equal(clauseText(clauseContaining("Second clause.")), "Second clause.");
  });

  it("draws a marker of its own for a clause the reader adds, keeping the markers already drawn", async () => {
    const { buildDoc, createDocEditor } = await import("../src/index.js");
    const controller = createDocEditor({ mount: "#editor" });
    editors.push(controller);
    controller.render(buildDoc((doc) => {
      doc.orderedList("clauses", (list) => {
        list.item("first", "First clause.");
        list.item("second", "Second clause.");
      });
    }));
    await typeInto("Second clause.", " Amended.");
    const modified = markerOf(clauseContaining("Second clause. Amended."))!;
    assert.match(modified.textContent!, /Modified clause\./u);

    controller.insert(["The reader's clause."], { at: { after: "item:first" } });
    const inserted = markerOf(clauseContaining("The reader's clause."))!;
    assert.match(inserted.textContent!, /Inserted clause\./u);
    assert.ok(inserted !== modified, "the reader's clause has a marker of its own");
    assertSameElement(
      markerOf(clauseContaining("Second clause. Amended.")),
      modified,
      "the modified clause keeps the marker drawn before",
    );
  });

  it("numbers lists on through the document and renumbers when a clause is added", async () => {
    const { buildDoc, createDocEditor } = await import("../src/index.js");
    const controller = createDocEditor({ mount: "#editor" });
    editors.push(controller);
    controller.render(buildDoc((doc) => {
      doc.orderedList("first-part", (list) => {
        list.item("one", "One.");
        list.item("two", "Two.");
      });
      doc.paragraph("between", "Further:");
      doc.orderedList("second-part", (list) => list.item("three", "Three."));
    }));
    const starts = () =>
      [...surface().querySelectorAll(":scope > ol")].map((list) => list.getAttribute("start"));
    assert.deepEqual(starts(), ["1", "3"]);
    const secondList = surface().querySelectorAll(":scope > ol")[1];

    // Typing in the first list leaves the second as it was drawn.
    await typeInto("One.", " Amended.");
    assertSameElement(
      surface().querySelectorAll(":scope > ol")[1],
      secondList,
      "the second list is the one drawn before",
    );
    assert.deepEqual(starts(), ["1", "3"]);

    controller.insert(["One and a half."], { at: { after: "item:one" } });

    assert.deepEqual(starts(), ["1", "4"]);
    assert.deepEqual(
      [...surface().querySelectorAll("li")].map(clauseText),
      ["One. Amended.", "One and a half.", "Two.", "Three."],
    );
  });
});
