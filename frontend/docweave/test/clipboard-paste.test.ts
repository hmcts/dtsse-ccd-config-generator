import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { afterEach, beforeEach, describe, it } from "node:test";

import { JSDOM } from "jsdom";

const fixtures = [
  {
    source: "Word",
    path: "./fixtures/word-paste/paragraph-and-lists",
    expectedPath: "./fixtures/clipboard-paste/paragraph-and-lists.json",
  },
  {
    source: "Google Docs with a list starting at 5",
    path: "./fixtures/google-docs-paste/paragraph-and-lists",
    expectedPath: "./fixtures/clipboard-paste/paragraph-and-lists-starting-at-5.json",
  },
] as const;

const expectedHTMLPath = "./fixtures/clipboard-paste/paragraph-and-lists.html";

const globalNames = [
  "window",
  "document",
  "navigator",
  "Node",
  "Text",
  "Element",
  "HTMLElement",
  "MutationObserver",
  "DOMParser",
  "KeyboardEvent",
  "MouseEvent",
  "Event",
  "requestAnimationFrame",
  "cancelAnimationFrame",
] as const;

let dom: JSDOM;
let originalGlobals: Map<string, PropertyDescriptor | undefined>;

beforeEach(() => {
  dom = new JSDOM('<!doctype html><div id="editor"></div>', {
    pretendToBeVisual: true,
  });
  originalGlobals = new Map(
    globalNames.map((name) => [
      name,
      Object.getOwnPropertyDescriptor(globalThis, name),
    ]),
  );

  const window = dom.window;
  const testGlobals: Record<(typeof globalNames)[number], unknown> = {
    window,
    document: window.document,
    navigator: window.navigator,
    Node: window.Node,
    Text: window.Text,
    Element: window.Element,
    HTMLElement: window.HTMLElement,
    MutationObserver: window.MutationObserver,
    DOMParser: window.DOMParser,
    KeyboardEvent: window.KeyboardEvent,
    MouseEvent: window.MouseEvent,
    Event: window.Event,
    requestAnimationFrame: window.requestAnimationFrame.bind(window),
    cancelAnimationFrame: window.cancelAnimationFrame.bind(window),
  };

  for (const name of globalNames) {
    Object.defineProperty(globalThis, name, {
      configurable: true,
      writable: true,
      value: testGlobals[name],
    });
  }
});

afterEach(() => {
  dom.window.close();
  for (const name of globalNames) {
    const descriptor = originalGlobals.get(name);
    if (descriptor) {
      Object.defineProperty(globalThis, name, descriptor);
    } else {
      Reflect.deleteProperty(globalThis, name);
    }
  }
});

describe("rich-text clipboard paste", () => {
  for (const fixture of fixtures) {
    for (const template of [false, true]) {
      it(
        `preserves captured ${fixture.source} HTML in a ${template ? "saved template" : "document"}`,
        async (t) => {
          const [{ createDocEditor }, html, text, expected, expectedHTML] =
            await Promise.all([
              import("../src/index.js"),
              readFile(new URL(`${fixture.path}.html`, import.meta.url), "utf8"),
              readFile(new URL(`${fixture.path}.txt`, import.meta.url), "utf8"),
              readFile(new URL(fixture.expectedPath, import.meta.url), "utf8")
                .then((content) => JSON.parse(content) as unknown),
              readFile(new URL(expectedHTMLPath, import.meta.url), "utf8"),
            ]);
          let readContent: () => unknown;
          if (template) {
            const { createTemplateDraft } = await import("../src/templates/dialog/editor.js");
            const draft = createTemplateDraft(
              dom.window.document.querySelector<HTMLElement>("#editor")!,
              dom.window.document.createElement("input"),
            );
            readContent = () => draft.read().content.content;
            t.after(() => draft.destroy());
          } else {
            const controller = createDocEditor({ mount: "#editor" });
            readContent = () => controller.getSnapshot().current;
            t.after(() => controller.destroy());
          }
          const paste = new dom.window.Event("paste", {
            bubbles: true,
            cancelable: true,
          });
          Object.defineProperty(paste, "clipboardData", {
            value: {
              getData(type: string): string {
                if (type === "text/html") return html;
                if (type === "text/plain" || type === "Text") return text;
                return "";
              },
            },
          });

          const editor = dom.window.document.querySelector(".ProseMirror");
          assert.ok(editor);
          editor.dispatchEvent(paste);

          assert.equal(paste.defaultPrevented, true);
          const actual = JSON.parse(
            JSON.stringify(readContent()),
          ) as unknown;
          assert.deepEqual(actual, expected);

          if (!template) {
            const semanticHTML = editor.cloneNode(true) as HTMLElement;
            for (
              const widget of semanticHTML.querySelectorAll(".ProseMirror-widget")
            ) {
              widget.remove();
            }
            for (const element of semanticHTML.querySelectorAll("[class]")) {
              element.removeAttribute("class");
            }
            assert.equal(semanticHTML.innerHTML, expectedHTML.trim());
          }
        },
      );
    }
  }
});

/** Pastes each clipboard's HTML in turn, over all the wording when it says so. */
async function pasteHtml(
  ...clipboards: (string | { html: string; overEverything: true })[]
): Promise<string> {
  const { createDocEditor, renderHtml } = await import("../src/index.js");
  const controller = createDocEditor({ mount: "#editor" });
  const editor = dom.window.document.querySelector(".ProseMirror")!;
  try {
    for (const clipboard of clipboards) {
      const html = typeof clipboard === "string" ? clipboard : clipboard.html;
      if (typeof clipboard !== "string") {
        editor.dispatchEvent(new dom.window.KeyboardEvent("keydown", {
          key: "a",
          ctrlKey: true,
          bubbles: true,
          cancelable: true,
        }));
      }
      const paste = new dom.window.Event("paste", { bubbles: true, cancelable: true });
      Object.defineProperty(paste, "clipboardData", {
        value: {
          getData: (type: string): string => (type === "text/html" ? html : ""),
        },
      });
      editor.dispatchEvent(paste);
      assert.equal(paste.defaultPrevented, true);
    }
    return renderHtml(controller.getSnapshot());
  } finally {
    controller.destroy();
  }
}

const wordItem = (text: string, level = 1, listId = "7"): string =>
  `<li data-listid="${listId}" data-aria-level="${level}"><p>${text}</p></li>`;

describe("pasting Word for the web lists", () => {
  it("keeps every item when a wrapper holds more than one", async () => {
    const html = await pasteHtml(
      '<ol><li data-listid="7" data-aria-level="1">One</li></ol>' +
        '<ol start="2"><li data-listid="7" data-aria-level="1">Two</li>' +
        '<li data-listid="7" data-aria-level="1">Three</li></ol>',
    );

    assert.equal(
      html,
      "<ol><li><p>One</p></li><li><p>Two</p></li><li><p>Three</p></li></ol>",
    );
  });

  it("keeps every subclause when a nested wrapper holds more than one", async () => {
    const html = await pasteHtml(
      `<div class="ListContainerWrapper"><ol>${wordItem("Pay rent")}</ol></div>` +
        `<div class="ListContainerWrapper"><ol>${wordItem("by Friday", 2)}${wordItem("to the landlord", 2)}</ol></div>` +
        `<div class="ListContainerWrapper"><ol start="2">${wordItem("Costs reserved")}${wordItem("No order as to costs")}</ol></div>`,
    );

    assert.equal(
      html,
      "<ol><li><p>Pay rent</p><ol type=\"i\"><li><p>by Friday</p></li><li><p>to the landlord</p></li></ol></li>" +
        "<li><p>Costs reserved</p></li><li><p>No order as to costs</p></li></ol>",
    );
  });

  it("keeps wording that sits beside a list in its wrapper where it reads", async () => {
    const html = await pasteHtml(
      `<div class="ListContainerWrapper"><ol>${wordItem("Pay rent")}</ol></div>` +
        `<div><p>And further:</p><ol start="2">${wordItem("Costs reserved")}</ol></div>` +
        `<div class="ListContainerWrapper"><ol>${wordItem("to be assessed", 2)}</ol></div>` +
        `<div class="ListContainerWrapper"><!-- clause --><ol start="3">${wordItem("Liberty to apply")}</ol><p>Dated today</p></div>` +
        `<div class="ListContainerWrapper"><ol start="4">${wordItem("No order as to costs")}</ol></div>`,
    );

    assert.equal(
      html,
      "<ol><li><p>Pay rent</p></li></ol><p>And further:</p>" +
        "<ol start=\"2\"><li><p>Costs reserved</p><ol type=\"i\"><li><p>to be assessed</p></li></ol></li>" +
        "<li><p>Liberty to apply</p></li></ol><p>Dated today</p>" +
        "<ol start=\"4\"><li><p>No order as to costs</p></li></ol>",
    );
  });

  for (const [source, deleted] of [
    ["wording is all deleted", wordItem("<del>Costs reserved</del>")],
    ["item is struck through", wordItem("Costs reserved").replace("<li", '<li style="text-decoration: line-through"')],
  ] as const) {
    it(`leaves out a clause whose ${source}, keeping its subclauses and the numbering`, async () => {
      const html = await pasteHtml(
        `<div class="ListContainerWrapper"><ol>${wordItem("Pay rent")}</ol></div>` +
          `<div class="ListContainerWrapper"><ol start="2">${deleted}</ol></div>` +
          `<div class="ListContainerWrapper"><ol>${wordItem("by Friday", 2)}</ol></div>` +
          `<div class="ListContainerWrapper"><ol start="3">${wordItem("Liberty to apply")}</ol></div>`,
      );

      // As in Word once the deletion is accepted: the subclause follows the
      // clause before it.
      assert.equal(
        html,
        "<ol><li><p>Pay rent</p><ol type=\"i\"><li><p>by Friday</p></li></ol></li>" +
          "<li><p>Liberty to apply</p></li></ol>",
      );
    });
  }
});

describe("pasting deleted wording", () => {
  const cases: { source: string; html: string; expected: string | RegExp }[] = [
    {
      source: "struck-through text",
      html: "<p>Pay <s>£500</s> <strong>£50</strong> by Friday.</p>",
      expected: "<p>Pay <strong>£50</strong> by Friday.</p>",
    },
    {
      source: "a tracked deletion and insertion",
      html: "<p>The deadline is <del>Monday</del><ins>Friday</ins>.</p>",
      expected: "<p>The deadline is Friday.</p>",
    },
    {
      source: "strike elements",
      html: "<p>Pay <strike>£500</strike> £50.</p>",
      expected: "<p>Pay £50.</p>",
    },
    {
      source: "Word desktop tracked changes in a numbered paragraph",
      html:
        "<p class=MsoListParagraph style='margin-left:36.0pt;mso-list:l0 level1 lfo1'>" +
        "<![if !supportLists]><span style='mso-list:Ignore'>1.<span>&nbsp;&nbsp;</span></span><![endif]>" +
        "Pay by <span class=msoDel><del cite=\"mailto:Judge\" datetime=\"2026-11-01T10:00\">Monday</del></span>" +
        "<span class=msoIns><ins cite=\"mailto:Judge\" datetime=\"2026-11-01T10:00\">Friday</ins></span>.</p>",
      // Word's own numbering arrives as text; only the deletion is at issue.
      expected: /^<p>1\.(&nbsp;)+Pay by Friday\.<\/p>$/u,
    },
    {
      source: "Google Docs line-through styling",
      html:
        '<p><span style="font-weight:400;text-decoration:line-through;">Possession forthwith.</span>' +
        '<span style="font-weight:400;">Possession in 14 days.</span></p>',
      expected: "<p>Possession in 14 days.</p>",
    },
  ];

  it("preserves whitespace outside deleted wording in inline wrappers", async () => {
    const html = await pasteHtml(
      "<p>The<span> <del>old</del> </span>defendant must pay.</p>" +
        "<p>The<span> <strong><s>old</s></strong></span>defendant must pay.</p>" +
        "<p>The<span><del>old</del> </span>defendant must pay.</p>",
    );

    assert.equal(html, "<p>The defendant must pay.</p>".repeat(3));
  });

  it("leaves no blank paragraph or clause where all the wording was deleted", async () => {
    const html = await pasteHtml(
      "<p>Upon hearing counsel</p><p><del>Upon reading the file</del></p>" +
        "<p><span> <del>Upon reading the evidence</del> </span></p>" +
        "<ol><li><p>Pay £50.</p></li><li><p><s>Costs reserved.</s> </p></li><li><p>Liberty to apply.</p></li></ol>",
    );

    assert.equal(
      html,
      "<p>Upon hearing counsel</p><ol><li><p>Pay £50.</p></li><li><p>Liberty to apply.</p></li></ol>",
    );
  });

  it("gives the subclauses of a deleted clause to the clause before it", async () => {
    const deleted = "<li><p><del>Costs reserved</del></p><ol><li><p>by Friday</p></li></ol></li>";

    assert.equal(
      await pasteHtml(`<ol><li><p>Pay rent</p></li>${deleted}<li><p>Liberty to apply</p></li></ol>`),
      "<ol><li><p>Pay rent</p><ol type=\"i\"><li><p>by Friday</p></li></ol></li><li><p>Liberty to apply</p></li></ol>",
    );
    assert.equal(
      await pasteHtml(
        `<ol><li><p>Pay rent</p><ol><li><p>in full</p></li></ol></li>${deleted}</ol>`,
      ),
      "<ol><li><p>Pay rent</p><ol type=\"i\"><li><p>in full</p></li><li><p>by Friday</p></li></ol></li></ol>",
    );
    assert.equal(
      await pasteHtml(`<ol>${deleted}<li><p>Liberty to apply</p></li></ol>`),
      "<ol><li><p>by Friday</p></li><li><p>Liberty to apply</p></li></ol>",
    );
  });

  it("keeps wording whose styling only mentions a line through", async () => {
    const html = await pasteHtml(
      '<p><span style="text-decoration-color: var(--line-through-color)">Pay £50</span> ' +
        "<span style=\"font-family: 'line-through'\">by Friday</span>" +
        '<span style="text-decoration: line-through; text-decoration: none"> without fail</span>' +
        '<span style="color: red; text-decoration: underline line-through"> or Monday</span>.</p>',
    );

    assert.equal(html, "<p>Pay £50 by Friday without fail.</p>");
  });

  it("leaves selected wording alone when everything pasted over it was deleted", async () => {
    const html = await pasteHtml(
      "<p>Possession in 14 days.</p>",
      { html: "<p><s>Possession forthwith.</s></p>", overEverything: true },
    );

    assert.equal(html, "<p>Possession in 14 days.</p>");
  });

  it("leaves selected wording alone when only blank paragraphs survive the deleted wording", async () => {
    const html = await pasteHtml(
      "<p>Possession in 14 days.</p>",
      { html: "<p><s>Possession forthwith.</s></p><p>&nbsp;</p><p><br></p>", overEverything: true },
    );

    assert.equal(html, "<p>Possession in 14 days.</p>");
  });

  it("replaces selected wording with what is pasted over it", async () => {
    const html = await pasteHtml(
      "<p>Possession in 14 days.</p>",
      { html: "<p><s>Possession forthwith.</s>Possession in 28 days.</p>", overEverything: true },
    );

    assert.equal(html, "<p>Possession in 28 days.</p>");
  });

  for (const { source, html, expected } of cases) {
    it(`leaves out ${source}`, async () => {
      const actual = await pasteHtml(html);
      if (typeof expected === "string") assert.equal(actual, expected);
      else assert.match(actual, expected);
    });
  }
});
