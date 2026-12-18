import assert from "node:assert/strict";
import { existsSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { afterEach, beforeEach, describe, it } from "node:test";

import { JSDOM } from "jsdom";

import { createDocEditor, renderHtml } from "../src/index.js";
import { installJsdomGlobals } from "./jsdom-globals.js";

// Each fixtures/pasted-orders/<set>/<case>.input.html is pasted into an empty
// editor and gives the issued order, <case>.order.html, to open in a browser.
// UPDATE_GOLDEN=1 writes it. word/ holds clipboards exactly as Word for the web
// wrote them; word-lists/ holds short hand-written ones in the same markup, one
// for each case the list joining has to get right.
const directory = new URL("./fixtures/pasted-orders/", import.meta.url);

function assertGolden(path: URL, actual: string): void {
  if (process.env.UPDATE_GOLDEN) writeFileSync(path, actual);
  assert.ok(existsSync(path), `Missing golden ${path.pathname}: run UPDATE_GOLDEN=1 npm test`);
  assert.equal(actual, readFileSync(path, "utf8"), path.pathname);
}

/** The order's HTML as a page, with a line for each block. */
function page(html: string): string {
  const lines = html
    .replace(/<(?:p|h[1-6]|[ou]l|li)(?: [^>]*)?>/g, "\n$&")
    .replace(/<\/(?:[ou]l|li)>/g, "\n$&")
    .trim()
    .split(/\n+/);
  let depth = 0;
  const indented = lines.map((line) => {
    if (/^<\/(?:[ou]l|li)>/.test(line)) depth--;
    const indent = "  ".repeat(depth);
    if (/^<(?:[ou]l|li)[ >]/.test(line)) depth++;
    return indent + line;
  });
  return `<!doctype html>\n<meta charset="utf-8">\n${indented.join("\n")}\n`;
}

describe("orders pasted from Word for the web", () => {
  let dom: JSDOM;
  let restoreGlobals: () => void;

  beforeEach(() => {
    dom = new JSDOM('<!doctype html><div id="editor"></div>', { pretendToBeVisual: true });
    restoreGlobals = installJsdomGlobals(dom);
  });

  afterEach(() => restoreGlobals());

  for (const input of readdirSync(directory, { recursive: true, encoding: "utf8" })) {
    if (!input.endsWith(".input.html")) continue;
    const name = input.replace(".input.html", "");

    it(name, () => {
      const clipboard = readFileSync(new URL(input, directory), "utf8");
      const controller = createDocEditor({ mount: "#editor" });
      const paste = new dom.window.Event("paste", { bubbles: true, cancelable: true });
      Object.defineProperty(paste, "clipboardData", {
        value: { getData: (type: string) => type === "text/html" ? clipboard : "" },
      });
      dom.window.document.querySelector(".ProseMirror")!.dispatchEvent(paste);
      const html = renderHtml(controller.getSnapshot());
      controller.destroy();

      assertGolden(new URL(`${name}.order.html`, directory), page(html));
    });
  }
});
