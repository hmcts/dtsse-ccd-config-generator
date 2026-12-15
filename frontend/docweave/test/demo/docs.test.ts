import assert from "node:assert/strict";
import { afterEach, beforeEach, describe, it } from "node:test";

import { JSDOM } from "jsdom";
import request from "supertest";

import { configureViews, createApp } from "../../examples/court-order/server/app.js";
import { createInMemoryTemplateProvider } from "../../examples/court-order/template-provider.js";
import { compileBuild, compileScript } from "../../examples/docs/runner.js";
import {
  defaultInputValues,
  inputControlId,
  sections,
  type BuildSection,
  type InputValues,
  type ScriptSection,
} from "../../examples/docs/sections.js";
import { createDocEditor, type DocEditorController } from "../../src/index.js";
import { polyfillBrowserApis } from "../jsdom-polyfills.js";

const views = configureViews(process.cwd());

/** The documentation page's content, as the server renders it. */
function renderDocs(): string {
  return views.render("partials/docs-content.njk");
}

const buildSections = sections.filter(
  (section): section is BuildSection => section.kind === "build",
);
const scriptSections = sections.filter(
  (section): section is ScriptSection => section.kind === "script",
);

/** Every combination of the section's checkboxes, with text inputs at their defaults. */
function inputCombinations(section: BuildSection): InputValues[] {
  const defaults = defaultInputValues(section.inputs);
  const checkboxes = section.inputs.filter((input) => input.kind === "checkbox");
  const combinations: InputValues[] = [];
  for (let mask = 0; mask < 2 ** checkboxes.length; mask += 1) {
    const values = { ...defaults };
    checkboxes.forEach((checkbox, index) => {
      values[checkbox.name] = Boolean(mask & (1 << index));
    });
    combinations.push(values);
  }
  return combinations;
}

describe("interactive documentation", () => {
  it("has unique section IDs and a preamble matching each section's parameters", () => {
    const ids = sections.map((section) => section.id);
    assert.equal(new Set(ids).size, ids.length);
    const html = renderDocs();
    for (const section of sections) {
      assert.match(html, new RegExp(`data-docs-section="${section.id}"`));
      for (const input of section.inputs) {
        assert.match(
          html,
          new RegExp(`id="${inputControlId(section.id, input.name)}"`),
        );
      }
    }
    assert.match(html, /\(buildDoc, inputs\) =&gt; DocWeaveDocument/);
    assert.match(html, /\(docweave, mount, saved, provider\) =&gt; controller/);
  });

  it("escapes the code it shows so the page cannot be broken by a snippet", () => {
    const html = renderDocs();
    assert.doesNotMatch(html, /<textarea[^>]*>[^<]*<\/script>/);
    assert.match(html, /&lt;\/?script|&gt;/);
  });

  for (const section of buildSections) {
    it(`"${section.title}" builds and reconciles under every input combination`, () => {
      const build = compileBuild(section.code);
      const controller = createDocEditor();
      for (const inputs of inputCombinations(section)) {
        const document = build(inputs);
        controller.render(document);
        assert.ok(document.textContent.length > 0);
        assert.equal(controller.getDocument(), document);
      }
      // Back to the defaults, so a document can always return to where it started.
      controller.render(build(defaultInputValues(section.inputs)));
    });
  }

  for (const id of ["facts", "accessibility"]) {
    it(`"${id}" names a fact's source control after a real input on the page`, () => {
      const section = buildSections.find((candidate) => candidate.id === id);
      assert.ok(section);
      const deadline = section.inputs.find((input) => input.name === "deadline");
      assert.ok(deadline);
      assert.match(
        section.code,
        new RegExp(`sourceId: "${inputControlId(section.id, deadline.name)}"`),
      );
    });
  }

  it("rejects code that does not return a document", () => {
    const build = compileBuild("return 42;");
    assert.throws(() => build({}), /must return the document/);
    assert.throws(() => compileBuild("this is not javascript"), SyntaxError);
  });

  it("renders its controls with the govuk-frontend macros", () => {
    const { document } = new JSDOM(renderDocs()).window;
    const buttons = document.querySelectorAll("[data-docs-run], [data-docs-reset-editor], [data-docs-reset-code]");
    assert.ok(buttons.length > 0);
    for (const button of buttons) {
      assert.equal(button.getAttribute("data-module"), "govuk-button");
      assert.equal(button.getAttribute("type"), "button");
    }
    for (const code of document.querySelectorAll("[data-docs-code]")) {
      assert.ok(code.classList.contains("govuk-textarea"));
      assert.equal(code.closest(".govuk-form-group")?.querySelector(".govuk-label")?.getAttribute("for"), code.id);
    }
    for (const section of sections) {
      for (const input of section.inputs) {
        const control = document.getElementById(inputControlId(section.id, input.name));
        assert.ok(control, `${section.id} is missing ${input.name}`);
        assert.ok(control.classList.contains(
          input.kind === "checkbox" ? "govuk-checkboxes__input" : "govuk-input",
        ));
        assert.ok(control.closest("[data-module=govuk-checkboxes], .govuk-form-group"));
      }
    }
  });

  it("serves the documentation as the site index and the playground beside it", async () => {
    const app = createApp();
    await request(app).get("/playground/").expect(200).expect(/Court order playground/);
    const index = await request(app).get("/").expect(200).expect("content-type", /html/);
    assert.doesNotMatch(index.text, /Court order playground/);
    assert.match(index.text, /<title>Docweave documentation/);
    assert.match(index.text, /class="govuk-skip-link"/);
    assert.match(index.text, /data-docs-section="/);
    assert.match(index.text, /\/assets\/application\.css/);
    assert.match(index.text, /\/assets\/docs\.js/);
  });
});

describe("interactive documentation scripts", () => {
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
    "requestAnimationFrame",
    "cancelAnimationFrame",
    "getComputedStyle",
  ] as const;
  let dom: JSDOM;
  let originalGlobals: Map<string, PropertyDescriptor | undefined>;

  beforeEach(() => {
    dom = new JSDOM(`<!doctype html><div id="mount"></div>`, {
      pretendToBeVisual: true,
    });
    originalGlobals = new Map(
      globalNames.map((name) => [
        name,
        Object.getOwnPropertyDescriptor(globalThis, name),
      ]),
    );
    const window = dom.window;
    polyfillBrowserApis(window);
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
      requestAnimationFrame: window.requestAnimationFrame.bind(window),
      cancelAnimationFrame: window.cancelAnimationFrame.bind(window),
      getComputedStyle: window.getComputedStyle.bind(window),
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
      if (descriptor) Object.defineProperty(globalThis, name, descriptor);
      else Reflect.deleteProperty(globalThis, name);
    }
  });

  it("has no axe violations with every section's editor mounted, nor in the shortcut help", async () => {
    const { document } = dom.window;
    document.body.innerHTML = `<a href="#main-content" class="govuk-skip-link">Skip to main content</a>
      <main id="main-content">${renderDocs()}</main>`;
    const controllers: DocEditorController[] = [];
    for (const section of sections) {
      const mount = document.querySelector<HTMLElement>(
        `[data-docs-section="${section.id}"] [data-docs-mount]`,
      )!;
      if (section.kind === "build") {
        const controller = createDocEditor({ mount, label: section.title });
        controller.render(
          compileBuild(section.code)(defaultInputValues(section.inputs)),
        );
        controllers.push(controller);
      } else {
        controllers.push(compileScript(section.code)({
          mount,
          saved: undefined,
          provider: createInMemoryTemplateProvider(),
        }));
      }
    }
    const axe = (await import("axe-core")).default;
    // jsdom does no layout, so contrast cannot be measured here.
    const options = { rules: { "color-contrast": { enabled: false } } };
    const describe = (violation: { id: string; nodes: Array<{ target: unknown[] }> }) =>
      `${violation.id}: ${violation.nodes.map((node) => node.target.join(" ")).join(", ")}`;

    const page = await axe.run(document.body, options);
    assert.deepEqual(page.violations.map(describe), []);

    document.querySelector<HTMLButtonElement>('[aria-label="Keyboard shortcuts"]')!.click();
    const help = document.querySelector<HTMLDialogElement>("dialog.docweave-help[open]")!;
    const dialog = await axe.run(help, options);
    assert.deepEqual(dialog.violations.map(describe), []);

    for (const controller of controllers) controller.destroy();
  });

  for (const section of scriptSections) {
    it(`"${section.title}" mounts an editor and survives being run again with its snapshot`, () => {
      const mount = dom.window.document.querySelector<HTMLElement>("#mount")!;
      const script = compileScript(section.code);
      const provider = createInMemoryTemplateProvider();

      const first = script({ mount, saved: undefined, provider });
      assert.ok(mount.querySelector(".ProseMirror"));
      assert.match(mount.textContent, /IT IS ORDERED THAT:/);

      const saved = first.getSnapshot();
      first.destroy();
      const second = script({ mount, saved, provider });
      assert.deepEqual(second.getSnapshot(), saved);
      second.destroy();
      assert.equal(mount.querySelector(".ProseMirror"), null);
    });
  }
});

describe("documentation HTML readout", () => {
  it("indents block elements and leaves inline markup alone", async () => {
    const { formatHtml } = await import("../../examples/docs/format-html.js");
    const { document } = new JSDOM("<!doctype html>").window;
    const html = '<p>IT IS ORDERED THAT:</p><ol start="2"><li><p>Pay <strong>now</strong>.</p><ol><li><p>Then.</p></li></ol></li></ol>';

    assert.equal(
      formatHtml(html, document),
      [
        "<p>IT IS ORDERED THAT:</p>",
        '<ol start="2">',
        "  <li>",
        "    <p>Pay <strong>now</strong>.</p>",
        "    <ol>",
        "      <li>",
        "        <p>Then.</p>",
        "      </li>",
        "    </ol>",
        "  </li>",
        "</ol>",
      ].join("\n"),
    );
  });
});
