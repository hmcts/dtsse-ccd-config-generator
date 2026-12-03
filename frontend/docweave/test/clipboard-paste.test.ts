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

async function pasteHtml(html: string): Promise<string> {
  const { createDocEditor, renderHtml } = await import("../src/index.js");
  const controller = createDocEditor({ mount: "#editor" });
  try {
    const paste = new dom.window.Event("paste", { bubbles: true, cancelable: true });
    Object.defineProperty(paste, "clipboardData", {
      value: {
        getData: (type: string): string => (type === "text/html" ? html : ""),
      },
    });
    dom.window.document.querySelector(".ProseMirror")!.dispatchEvent(paste);
    assert.equal(paste.defaultPrevented, true);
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

  for (const { source, html, expected } of cases) {
    it(`leaves out ${source}`, async () => {
      const actual = await pasteHtml(html);
      if (typeof expected === "string") assert.equal(actual, expected);
      else assert.match(actual, expected);
    });
  }
});
