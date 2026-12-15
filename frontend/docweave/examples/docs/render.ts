/**
 * The view model for the documentation page. The page itself is rendered on
 * the server by views/docs.njk, so every GOV.UK component on it comes from its
 * govuk-frontend Nunjucks macro.
 */
import {
  BUILD_PARAMETERS,
  SCRIPT_PARAMETERS,
  inputControlId,
  sections,
  templatesInApplicationExample,
  type DocsSection,
  type SectionInput,
} from "./sections.js";

export const ARCHITECTURE_URL =
  "https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/frontend/docweave/architecture.md";

export type DocsInputView = SectionInput & { id: string };

export interface DocsOutputView {
  label: string;
  /** Names the data attribute main.ts writes this output into. */
  kind: "output" | "snapshot";
}

export interface DocsSectionView {
  id: string;
  kind: DocsSection["kind"];
  title: string;
  prose: readonly string[];
  tryThis: readonly string[];
  code: string;
  codeRows: number;
  codeLabel: string;
  preamble: string;
  inputs: DocsInputView[];
  outputs: DocsOutputView[];
  applicationExample?: string;
}

export interface DocsPageView {
  sections: DocsSectionView[];
  architectureUrl: string;
}

/** The same height main.ts gives the code block, so it does not jump on load. */
export function codeRows(code: string): number {
  return Math.max(4, code.split("\n").length + 1);
}

function preamble(section: DocsSection): string {
  return section.kind === "script"
    ? `// (${SCRIPT_PARAMETERS.join(", ")}) => controller`
    : `// (${BUILD_PARAMETERS.join(", ")}) => DocWeaveDocument`;
}

function outputs(section: DocsSection): DocsOutputView[] {
  if (section.kind === "script") {
    return [{ label: "Snapshot after Run", kind: "output" }];
  }
  const html: DocsOutputView = {
    label: "renderHtml(controller.getSnapshot())",
    kind: "output",
  };
  return section.showSnapshot
    ? [html, { label: "controller.getSnapshot().current", kind: "snapshot" }]
    : [html];
}

export function sectionView(section: DocsSection): DocsSectionView {
  return {
    id: section.id,
    kind: section.kind,
    title: section.title,
    prose: section.prose,
    tryThis: section.tryThis,
    code: section.code,
    codeRows: codeRows(section.code),
    codeLabel: section.kind === "script"
      ? "Code, run when you press Run"
      : "Code, run as you type",
    preamble: preamble(section),
    inputs: section.inputs.map((input) => ({
      ...input,
      id: inputControlId(section.id, input.name),
    })),
    outputs: outputs(section),
    ...(section.id === "templates"
      ? { applicationExample: templatesInApplicationExample }
      : {}),
  };
}

export function docsPageView(): DocsPageView {
  return {
    sections: sections.map(sectionView),
    architectureUrl: ARCHITECTURE_URL,
  };
}
