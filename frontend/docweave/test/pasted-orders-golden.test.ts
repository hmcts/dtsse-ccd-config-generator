import assert from "node:assert/strict";
import { existsSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { afterEach, beforeEach, describe, it } from "node:test";

import { JSDOM } from "jsdom";

import { createDocEditor, renderHtml } from "../src/index.js";
import { installJsdomGlobals } from "./jsdom-globals.js";

// App fixtures hold the clipboard exactly as the app wrote it; regressions/
// holds reduced reproductions. Each <case>.input.html pasted into an empty
// editor gives the issued order:
// <case>.order.html, to open in a browser, and <case>.order.txt, the same order
// as it reads on the page, numbers included. UPDATE_GOLDEN=1 writes them.
//
// Google Docs copies suggested deletions as ordinary text, with nothing to tell
// them apart, so google-docs/amended-order keeps them. Struck-through text goes.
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

/** The order as it reads on the page, with the number or bullet of each item. */
function text(parent: Element, indent = ""): string {
  let number = Number(parent.getAttribute("start") ?? 1);
  return [...parent.children].map((child) => {
    if (child.nodeName !== "LI") {
      if (child.matches("ol, ul")) return text(child, indent);
      for (const lineBreak of child.querySelectorAll("br")) lineBreak.replaceWith("\n");
      return `${indent}${child.textContent!.replaceAll("\n", `\n${indent}`)}\n`;
    }
    const roman = ["i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x"];
    const marker = parent.nodeName === "UL" ? "•"
      : `${parent.getAttribute("type") === "i" ? roman[number - 1] : number}.`;
    number++;
    const inner = `${indent}     `;
    return indent + marker.padEnd(5) + text(child, inner).slice(inner.length);
  }).join("");
}

describe("orders pasted from Word for the web and Google Docs", () => {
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

      const body = dom.window.document.createElement("body");
      body.innerHTML = html;
      assertGolden(new URL(`${name}.order.html`, directory), page(html));
      assertGolden(new URL(`${name}.order.txt`, directory), text(body));
    });
  }
});
