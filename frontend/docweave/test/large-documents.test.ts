import assert from "node:assert/strict";
import { describe, it } from "node:test";

import { type Node as ProseMirrorNode } from "prosemirror-model";
import { EditorState } from "prosemirror-state";

import {
  buildDoc as buildDocWeaveDocument,
  type DocWeaveDocument,
  getDocumentNode,
  type OrderedListBuilder,
} from "../src/builder.js";
import { createDocEditorController } from "../src/controller.js";
import {
  createDiffStylingPlugin,
  setGeneratedDocument,
} from "../src/diff-styling.js";
import { describeChanges, renderHtml } from "../src/index.js";
import { assertCurrentDocumentMatchesGenerated } from "../src/invariants.js";
import { reconcileDocument } from "../src/reconciliation.js";
import { editorSchema } from "../src/schema.js";

/**
 * Reconciliation finds each generated node it changes by following it through
 * the steps it has already taken, rather than searching the whole document
 * each time. These renders take many steps that move, replace and insert
 * nodes, so a node followed to the wrong place shows up as wrong wording,
 * order or values.
 */

interface Clause {
  id: string;
  words: string;
  facts: ReadonlyArray<{ id: string; value: string }>;
  subclauses?: { id: string; clauses: readonly Clause[] };
}

type Block =
  | {
    kind: "paragraph";
    id: string;
    words: string;
    facts: ReadonlyArray<{ id: string; value: string }>;
  }
  | { kind: "list"; id: string; clauses: readonly Clause[] };

function addClause(list: OrderedListBuilder, clause: Clause): void {
  list.item(
    clause.id,
    (content) => {
      content.text(`${clause.words} `);
      for (const fact of clause.facts) content.fact(fact.id, fact.value).text(" ");
    },
    clause.subclauses
      ? (item) => {
        item.orderedList(clause.subclauses!.id, (subclauses) => {
          for (const subclause of clause.subclauses!.clauses) {
            addClause(subclauses, subclause);
          }
        });
      }
      : undefined,
  );
}

function build(blocks: readonly Block[]): DocWeaveDocument {
  return buildDocWeaveDocument((doc) => {
    for (const block of blocks) {
      if (block.kind === "paragraph") {
        doc.paragraph(block.id, (content) => {
          content.text(`${block.words} `);
          for (const fact of block.facts) {
            content.fact(fact.id, fact.value).text(" ");
          }
        });
      } else {
        doc.orderedList(block.id, (list) => {
          for (const clause of block.clauses) addClause(list, clause);
        });
      }
    }
  });
}

/** A small, seeded generator, so a failing case can be run again. */
function random(seed: number): () => number {
  let state = seed;
  return () => {
    state = (state + 0x6d2b79f5) | 0;
    let value = Math.imul(state ^ (state >>> 15), 1 | state);
    value = (value + Math.imul(value ^ (value >>> 7), 61 | value)) ^ value;
    return ((value ^ (value >>> 14)) >>> 0) / 4294967296;
  };
}

class DocumentGenerator {
  private next = 0;

  constructor(private readonly chance: () => number) {}

  private below(limit: number): number {
    return Math.floor(this.chance() * limit);
  }

  private id(prefix: string): string {
    this.next += 1;
    return `${prefix}${this.next}`;
  }

  private shuffled<T>(values: readonly T[]): T[] {
    const result = [...values];
    for (let index = result.length - 1; index > 0; index -= 1) {
      const other = this.below(index + 1);
      [result[index], result[other]] = [result[other]!, result[index]!];
    }
    return result;
  }

  private facts(): Array<{ id: string; value: string }> {
    return Array.from(
      { length: this.below(3) },
      () => ({ id: this.id("fact-"), value: `value ${this.below(5)}` }),
    );
  }

  private clause(nested: boolean): Clause {
    const clause: Clause = {
      id: this.id("clause-"),
      words: `Wording ${this.below(3)}`,
      facts: this.facts(),
    };
    if (!nested && this.chance() < 0.3) {
      return {
        ...clause,
        subclauses: {
          id: this.id("subclauses-"),
          clauses: Array.from({ length: 1 + this.below(3) }, () => this.clause(true)),
        },
      };
    }
    return clause;
  }

  document(): Block[] {
    return Array.from({ length: 1 + this.below(4) }, () =>
      this.chance() < 0.4
        ? {
          kind: "paragraph" as const,
          id: this.id("paragraph-"),
          words: "Heading",
          facts: this.facts(),
        }
        : {
          kind: "list" as const,
          id: this.id("list-"),
          clauses: Array.from({ length: 1 + this.below(5) }, () => this.clause(false)),
        });
  }

  private changedFacts(
    facts: ReadonlyArray<{ id: string; value: string }>,
  ): Array<{ id: string; value: string }> {
    let result = facts.map((fact) =>
      this.chance() < 0.4 ? { ...fact, value: `value ${this.below(9)}` } : fact
    );
    if (this.chance() < 0.15) result = this.shuffled(result);
    if (this.chance() < 0.1) result.push({ id: this.id("fact-"), value: "new" });
    if (this.chance() < 0.1) result = result.slice(1);
    return result;
  }

  private changedClauses(clauses: readonly Clause[], nested: boolean): Clause[] {
    let result = clauses.map((clause) => this.changedClause(clause, nested));
    if (this.chance() < 0.3) result = this.shuffled(result);
    if (this.chance() < 0.25 && result.length > 1) {
      result.splice(this.below(result.length), 1);
    }
    if (this.chance() < 0.25) {
      result.splice(this.below(result.length + 1), 0, this.clause(nested));
    }
    return result;
  }

  private changedClause(clause: Clause, nested: boolean): Clause {
    const changed: Clause = {
      ...clause,
      words: this.chance() < 0.15 ? `Wording ${this.below(3)}` : clause.words,
      facts: this.changedFacts(clause.facts),
    };
    if (nested) return changed;
    if (clause.subclauses) {
      if (this.chance() < 0.15) return { ...changed, subclauses: undefined };
      return {
        ...changed,
        subclauses: {
          ...clause.subclauses,
          clauses: this.changedClauses(clause.subclauses.clauses, true),
        },
      };
    }
    if (this.chance() < 0.15) {
      return {
        ...changed,
        subclauses: { id: this.id("subclauses-"), clauses: [this.clause(true)] },
      };
    }
    return changed;
  }

  /** The next render: values, wording, order and membership all change. */
  changed(blocks: readonly Block[]): Block[] {
    let result: Block[] = blocks.map((block) =>
      block.kind === "paragraph"
        ? {
          ...block,
          words: this.chance() < 0.1 ? "Heading again" : block.words,
          facts: this.changedFacts(block.facts),
        }
        : { ...block, clauses: this.changedClauses(block.clauses, false) }
    );
    if (this.chance() < 0.2) result = this.shuffled(result);
    if (this.chance() < 0.15 && result.length > 1) {
      result.splice(this.below(result.length), 1);
    }
    if (this.chance() < 0.15) result.push(this.document()[0]!);
    return result;
  }

  /** A position inside one of the document's paragraphs, for the reader to type at. */
  textPosition(doc: ProseMirrorNode): number | undefined {
    const positions: number[] = [];
    doc.descendants((node, position) => {
      if (node.isTextblock) positions.push(position + 1);
      return !node.isTextblock;
    });
    return positions.length === 0 ? undefined : positions[this.below(positions.length)];
  }

  /** The end of one of the document's top-level blocks, for a reader's paragraph. */
  blockEnd(doc: ProseMirrorNode): number {
    const ends: number[] = [];
    doc.forEach((node, offset) => ends.push(offset + node.nodeSize));
    return ends[this.below(ends.length)]!;
  }

  pick(): number {
    return this.chance();
  }
}

function factValues(doc: ProseMirrorNode): Map<string, string> {
  const values = new Map<string, string>();
  doc.descendants((node) => {
    if (node.type.name === "generated_text") {
      values.set(node.attrs.id as string, node.attrs.text as string);
    }
    return true;
  });
  return values;
}

function generatedIds(doc: ProseMirrorNode): string[] {
  const ids: string[] = [];
  doc.descendants((node) => {
    if (typeof node.attrs.id === "string") ids.push(node.attrs.id);
    return true;
  });
  return ids;
}

function createEditor() {
  return createDocEditorController({
    plugins: [createDiffStylingPlugin()],
    prepareGeneratedTransaction: (transaction, generated) =>
      setGeneratedDocument(transaction, generated),
  });
}

describe("rendering a long document", () => {
  const clauseCount = 150;
  const order = (
    values: (index: number) => string,
    ids: readonly number[],
  ): DocWeaveDocument =>
    buildDocWeaveDocument((doc) => {
      doc.paragraph("heading", (content) => {
        content.text("Order of ").fact("judge", values(-1));
      });
      doc.orderedList("clauses", (list) => {
        for (const index of ids) {
          list.item(`clause-${index}`, (content) => {
            content.text(`Clause ${index} by `).fact(`date-${index}`, values(index)).text(".");
          });
        }
      });
    });
  const all = Array.from({ length: clauseCount }, (_, index) => index);

  it("gives every fact its new value, keeping the reader's wording around it", () => {
    const runtime = createEditor();
    runtime.controller.render(order((index) => `day ${index}`, all));
    // The reader rewords three clauses spread through the document.
    for (const index of [0, 75, 149]) {
      const position = positionOfText(runtime.state.doc, `Clause ${index} by `);
      runtime.dispatch(runtime.state.tr.insertText("Edited. ", position));
    }

    const target = order((index) => `week ${index}`, all);
    runtime.controller.render(target);

    const values = factValues(runtime.state.doc);
    assert.equal(values.size, clauseCount + 1);
    assert.deepEqual(values, factValues(getDocumentNode(target)));
    assert.equal(runtime.state.doc.firstChild!.textContent, "Order of week -1");
    const clauses = runtime.state.doc.child(1);
    assert.equal(clauses.child(0).textContent, "Edited. Clause 0 by week 0.");
    assert.equal(clauses.child(75).textContent, "Edited. Clause 75 by week 75.");
    assert.equal(clauses.child(149).textContent, "Edited. Clause 149 by week 149.");
    assert.equal(clauses.child(74).textContent, "Clause 74 by week 74.");
    assert.deepEqual(describeChanges(runtime.controller.getSnapshot()), {
      inserted: 0,
      modified: 3,
    });
  });

  it("reverses, adds, removes and revalues clauses in one render, keeping the reader's clause with its own", () => {
    const runtime = createEditor();
    runtime.controller.render(order((index) => `day ${index}`, all));
    const afterClause20 = endOfClause(runtime.state.doc, "item:clause-20");
    runtime.dispatch(runtime.state.tr.insert(
      afterClause20,
      editorSchema.node(
        "list_item",
        null,
        editorSchema.node("paragraph", null, editorSchema.text("The reader's clause.")),
      ),
    ));
    const edited = positionOfText(runtime.state.doc, "Clause 60 by ");
    runtime.dispatch(runtime.state.tr.insertText("Edited. ", edited));

    // Reversed, without clause 5, with a new clause first, and new values.
    const next = [1000, ...[...all].reverse().filter((index) => index !== 5)];
    runtime.controller.render(order((index) => `month ${index}`, next));

    const clauses = runtime.state.doc.child(1);
    const texts = clauses.children.map((clause) => clause.textContent);
    const readerIndex = texts.indexOf("The reader's clause.");
    assert.equal(texts[readerIndex - 1], "Clause 20 by month 20.");
    assert.deepEqual(
      texts.filter((text) => text !== "The reader's clause."),
      next.map((index) =>
        index === 60 ? "Edited. Clause 60 by month 60." : `Clause ${index} by month ${index}.`
      ),
    );
    assertCurrentDocumentMatchesGenerated(runtime.state.doc, runtime.generatedDocument);
  });

  it("reconciles the same render the same way, step by step, as rendering into a fresh editor", () => {
    const previous = getDocumentNode(order((index) => `day ${index}`, all));
    const target = getDocumentNode(order(
      (index) => `year ${index}`,
      [...all].reverse().filter((index) => index % 7 !== 0),
    ));
    const transaction = EditorState.create({ schema: editorSchema, doc: previous }).tr;

    reconcileDocument(transaction, previous, target);

    assert.ok(transaction.doc.eq(target), "the untouched document becomes the target");
  });
});

describe("random sequences of renders", () => {
  const cases = 120;

  it("leaves a document the reader has not touched exactly as generated", () => {
    for (let seed = 1; seed <= cases; seed += 1) {
      const generator = new DocumentGenerator(random(seed));
      const runtime = createEditor();
      let blocks = generator.document();
      for (let render = 0; render < 5; render += 1) {
        const target = build(blocks);
        runtime.controller.render(target);
        assert.ok(
          runtime.state.doc.eq(getDocumentNode(target)),
          `seed ${seed}, render ${render}: the document differs from the generated one`,
        );
        blocks = generator.changed(blocks);
      }
    }
  });

  it("keeps the generated structure and every fact's new value around the reader's edits", () => {
    for (let seed = 1; seed <= cases; seed += 1) {
      const generator = new DocumentGenerator(random(seed));
      const runtime = createEditor();
      let blocks = generator.document();
      let readerParagraphs = 0;
      for (let render = 0; render < 5; render += 1) {
        const target = build(blocks);
        runtime.controller.render(target);
        const context = `seed ${seed}, render ${render}`;
        const { doc } = runtime.state;
        const generated = getDocumentNode(target);

        assert.doesNotThrow(
          () => assertCurrentDocumentMatchesGenerated(doc, generated),
          context,
        );
        assert.deepEqual(generatedIds(doc), generatedIds(generated), context);
        assert.deepEqual(factValues(doc), factValues(generated), context);
        const snapshot = runtime.controller.getSnapshot();
        assert.doesNotThrow(() => renderHtml(snapshot, { changes: true }), context);
        // Top-level paragraphs the reader wrote stay; nothing generated is removed with them.
        assert.equal(
          // The reader may also have typed into one of their own paragraphs.
          doc.children.filter((node) =>
            node.attrs.id === null && node.textContent.endsWith("The reader's paragraph.")
          ).length,
          readerParagraphs,
          context,
        );

        for (let edit = 0; edit < 3; edit += 1) {
          if (generator.pick() < 0.5) {
            const position = generator.textPosition(runtime.state.doc);
            if (position !== undefined) {
              runtime.dispatch(runtime.state.tr.insertText("Edited ", position));
            }
          } else {
            runtime.dispatch(runtime.state.tr.insert(
              generator.blockEnd(runtime.state.doc),
              editorSchema.node(
                "paragraph",
                null,
                editorSchema.text("The reader's paragraph."),
              ),
            ));
            readerParagraphs += 1;
          }
        }
        blocks = generator.changed(blocks);
      }
    }
  });
});

function positionOfText(doc: ProseMirrorNode, text: string): number {
  let found: number | undefined;
  doc.descendants((node, position) => {
    if (found === undefined && node.isText && node.text === text) found = position;
    return found === undefined;
  });
  if (found === undefined) throw new Error(`Text not found: ${text}`);
  return found;
}

function endOfClause(doc: ProseMirrorNode, id: string): number {
  let end: number | undefined;
  doc.descendants((node, position) => {
    if (node.attrs.id === id) end = position + node.nodeSize;
    return end === undefined;
  });
  if (end === undefined) throw new Error(`Clause not found: ${id}`);
  return end;
}
