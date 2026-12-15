import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import path from "node:path";
import { after, afterEach, before, beforeEach, describe, it } from "node:test";
import { fileURLToPath } from "node:url";

import { JSDOM } from "jsdom";
import { compile } from "sass-embedded";

import { createTemplateDialog } from "../src/templates/dialog/index.js";
import {
  type Template,
  type TemplateProvider,
} from "../src/templates/provider.js";
import { installJsdomGlobals } from "./jsdom-globals.js";

/*
 * These tests pin what editor.scss must achieve in a host page, not how it
 * achieves it. They were written to pass against the `!important` rules and
 * to keep passing once those rules relied on specificity alone, so any rewrite
 * of the separator reset or the template picker's [hidden] rule is checked
 * against the same hostile host.
 *
 * jsdom resolves the cascade (specificity, source order and `!important`) for
 * getComputedStyle, which is all these assertions depend on. They do not
 * replace looking at the editor in a browser.
 */

const packageRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const require = createRequire(import.meta.url);

/**
 * Host rules that load after Docweave's stylesheet, the worst position, and
 * try to restyle what the editor depends on. Each selector is at most two
 * classes and an element, the bar the editor's rules must clear.
 */
const HOSTILE_HOST_CSS = `
  img { display: block; margin: 0 auto 30px; border: 3px solid #0b0c0c; }
  .govuk-template__body img { display: block; margin: 15px; border: 2px solid; }
  .govuk-main-wrapper .govuk-body img { display: block; margin: 10px; border: 1px solid; }

  .app-host div, .app-host section, .app-host button, .app-host p,
  .app-host span, .app-host ul, .app-host li, .app-host h3 { display: block; }
  .app-host .docweave-templates__actions,
  .app-host .docweave-templates__content,
  .app-host .docweave-templates__form,
  .app-host .docweave-templates__dates,
  .app-host .docweave-templates__search-row { display: flex; }
`;

let docweaveCss: string;
let govukCss: string;

before(() => {
  docweaveCss = compile(path.join(packageRoot, "src", "editor.scss"), {
    loadPaths: [path.join(packageRoot, "node_modules")],
  }).css;
  govukCss = readFileSync(
    require.resolve("govuk-frontend/dist/govuk/govuk-frontend.min.css"),
    "utf8",
  );
});

let dom: JSDOM;
let restoreGlobals: () => void;

beforeEach(() => {
  dom = new JSDOM(
    `<!doctype html>
      <html class="govuk-template">
        <head></head>
        <body class="govuk-template__body app-host">
          <main class="govuk-main-wrapper"><div class="govuk-body" id="host"></div></main>
        </body>
      </html>`,
    { pretendToBeVisual: true },
  );
  restoreGlobals = installJsdomGlobals(dom);
  const { document } = dom.window;
  for (const css of [docweaveCss, govukCss, HOSTILE_HOST_CSS]) {
    const style = document.createElement("style");
    style.textContent = css;
    document.head.append(style);
  }
});

afterEach(() => {
  restoreGlobals();
  dom.window.close();
});

function computed(element: Element): CSSStyleDeclaration {
  return dom.window.getComputedStyle(element);
}

describe("ProseMirror separator reset", () => {
  /**
   * In Chrome and Safari, prosemirror-view ends a textblock whose last child is
   * not editable (a Docweave fact) with <img class="ProseMirror-separator"> and
   * <br class="ProseMirror-trailingBreak">. jsdom is neither browser, so the
   * editor never adds the image here; the test mounts the real editor, checks
   * the containers the reset's selector relies on, and adds the image where
   * prosemirror-view puts it.
   */
  async function separatorInEditor(): Promise<HTMLImageElement> {
    const docweave = await import("../src/index.js");
    const { document } = dom.window;
    const mount = document.createElement("div");
    document.querySelector("#host")!.append(mount);
    const controller = docweave.createDocEditor({ mount });
    controller.render(docweave.buildDoc((doc) => {
      doc.paragraph("deadline", (content) => {
        content.text("Possession by ").fact("deadline", "1 October 2026");
      });
    }));

    assert.ok(mount.classList.contains("docweave-editor"));
    const paragraph = mount.querySelector(".ProseMirror p");
    assert.ok(paragraph, "The editor renders paragraphs inside .ProseMirror");

    const copy = document.createElement("div");
    copy.className = "docweave-editor";
    copy.innerHTML = `<div class="ProseMirror" contenteditable="true">${paragraph.outerHTML}</div>`;
    const separator = document.createElement("img");
    separator.className = "ProseMirror-separator";
    separator.alt = "";
    const trailingBreak = document.createElement("br");
    trailingBreak.className = "ProseMirror-trailingBreak";
    copy.querySelector("p")!.append(separator, trailingBreak);
    document.querySelector("#host")!.append(copy);
    controller.destroy();
    return separator;
  }

  it("keeps the separator inline, with no margin or border, against host img rules", async () => {
    const style = computed(await separatorInEditor());
    assert.equal(style.display, "inline");
    for (const side of ["Top", "Right", "Bottom", "Left"] as const) {
      assert.equal(style[`margin${side}`], "0px", `margin-${side.toLowerCase()}`);
      assert.equal(style[`border${side}Style`], "none", `border-${side.toLowerCase()}-style`);
    }
  });

  it("leaves other images in the host page to the host", async () => {
    await separatorInEditor();
    const { document } = dom.window;
    const image = document.createElement("img");
    document.querySelector("#host")!.append(image);
    assert.equal(computed(image).display, "block");
  });
});

describe("template picker [hidden]", () => {
  const template: Template = {
    id: "11111111-1111-1111-1111-111111111111",
    title: "Existing wording",
    revision: 1,
    updatedAt: "2026-09-07T09:00:00Z",
    content: {
      schema: "docweave-template",
      version: 1,
      content: {
        type: "doc",
        content: [{
          type: "paragraph",
          content: [{ type: "text", text: "Existing content." }],
        }],
      },
    },
  };

  const provider: TemplateProvider = {
    async search() {
      return { items: [template] };
    },
    async create(input) {
      return { ...template, id: "created", title: input.title };
    },
    async update(_id, input) {
      return { ...template, title: input.title };
    },
    async delete() {},
  };

  let dialog: ReturnType<typeof createTemplateDialog>;

  async function openPicker(): Promise<HTMLDialogElement> {
    dialog = createTemplateDialog({
      ownerDocument: dom.window.document,
      provider,
      insert() {},
    });
    dialog.open();
    await new Promise((resolve) => setTimeout(resolve, 0));
    const element = dom.window.document.querySelector<HTMLDialogElement>("dialog.docweave-templates");
    assert.ok(element, "The picker is open");
    assert.ok(element.querySelector(".docweave-templates__result-row"), "Results are listed");
    return element;
  }

  after(() => dialog?.destroy());

  it("hides the form and the dates while browsing, whatever display their classes set", async () => {
    const picker = await openPicker();
    for (const selector of [".docweave-templates__form", ".docweave-templates__dates"]) {
      const element = picker.querySelector(selector)!;
      assert.equal(element.hasAttribute("hidden"), true, selector);
      assert.equal(computed(element).display, "none", selector);
    }
    for (const element of picker.querySelectorAll("[data-browse]")) {
      assert.notEqual(computed(element).display, "none", element.className);
    }
  });

  it("hides the browse panes while a template is edited", async () => {
    const picker = await openPicker();
    picker.querySelector<HTMLButtonElement>('button[data-action="create"]')!.click();
    const form = picker.querySelector(".docweave-templates__form")!;
    assert.equal(form.hasAttribute("hidden"), false);
    assert.notEqual(computed(form).display, "none");
    for (const element of picker.querySelectorAll("[data-browse]")) {
      assert.equal(element.hasAttribute("hidden"), true, element.className);
      assert.equal(computed(element).display, "none", element.className);
    }
  });

  it("lets the hidden attribute hide every element in the picker", async () => {
    const picker = await openPicker();
    for (const error of picker.querySelectorAll(".docweave-templates__error")) {
      // Non-empty errors have their own display rule; hidden must still win.
      error.textContent = "Enter a title";
    }
    const failures: string[] = [];
    for (const element of picker.querySelectorAll<HTMLElement>("*")) {
      if (element.closest("template")) continue;
      const wasHidden = element.hidden;
      element.hidden = true;
      const display = computed(element).display;
      if (display !== "none") {
        failures.push(`${element.tagName.toLowerCase()}.${[...element.classList].join(".")} is display: ${display}`);
      }
      element.hidden = wasHidden;
    }
    assert.deepEqual(failures, []);
  });
});
