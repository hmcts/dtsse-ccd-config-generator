import { type Node as ProseMirrorNode } from "prosemirror-model";

import { assertValidGeneratedDocument } from "./invariants.js";
import { editorSchema } from "./schema.js";

export interface FactOptions {
  /** The DOM ID of the control that supplies the fact's value. */
  sourceId?: string;
  /**
   * What the field is called when announced: "Possession deadline". Without
   * one the editor uses the source control's label or legend on the page.
   */
  label?: string;
}

/** @internal */
export interface FactMetadata {
  sourceId?: string;
  label?: string;
}

export interface InlineBuilder {
  text(value: string): this;
  fact(id: string, value: string, options?: FactOptions): this;
}

type ClauseContent = string | ((content: InlineBuilder) => void);

export interface OrderedListBuilder {
  item(
    id: string,
    content: ClauseContent,
    define?: (item: ListItemBuilder) => void,
  ): void;
}

export interface ListItemBuilder {
  orderedList(
    id: string,
    define: (list: OrderedListBuilder) => void,
  ): void;
  /** A paragraph after the item's nested list, under the item's own number. */
  closingParagraph(id: string, content: ClauseContent): void;
}

export interface DocBuilder {
  paragraph(id: string, content: ClauseContent): void;
  /**
   * Text the reader typed into a text box, one paragraph for each line. Each
   * paragraph is a fact, so it leads back to the text box rather than being
   * edited in two places. Empty text adds nothing.
   */
  text(id: string, value: string, options?: FactOptions): void;
  orderedList(
    id: string,
    define: (list: OrderedListBuilder) => void,
  ): void;
}

export interface DocWeaveClause {
  readonly id: string;
  readonly textContent: string;
  readonly children: readonly DocWeaveClause[];
}

interface DocWeaveDocumentInternals {
  node: ProseMirrorNode;
  facts: ReadonlyMap<string, FactMetadata>;
}

interface BuiltOrderedList {
  node: ProseMirrorNode;
  clauses: readonly DocWeaveClause[];
}

const documentInternals = new WeakMap<
  DocWeaveDocument,
  DocWeaveDocumentInternals
>();
let createDocWeaveDocument: (
  node: ProseMirrorNode,
  facts: ReadonlyMap<string, FactMetadata>,
  children: readonly DocWeaveClause[],
  clausesById: ReadonlyMap<string, DocWeaveClause>,
) => DocWeaveDocument;

/** A generated document and its runtime-only DocWeave metadata. */
export class DocWeaveDocument {
  readonly textContent: string;
  readonly children: readonly DocWeaveClause[];
  readonly #clausesById: ReadonlyMap<string, DocWeaveClause>;

  private constructor(
    node: ProseMirrorNode,
    facts: ReadonlyMap<string, FactMetadata>,
    children: readonly DocWeaveClause[],
    clausesById: ReadonlyMap<string, DocWeaveClause>,
  ) {
    this.textContent = node.textBetween(0, node.content.size, "\n");
    this.children = Object.freeze([...children]);
    this.#clausesById = new Map(clausesById);
    documentInternals.set(this, {
      node,
      facts: new Map(facts),
    });
    Object.freeze(this);
  }

  static {
    createDocWeaveDocument = (node, facts, children, clausesById) =>
      new DocWeaveDocument(node, facts, children, clausesById);
  }

  getClause(id: string): DocWeaveClause | undefined {
    return this.#clausesById.get(id);
  }
}

/** @internal */
export function getDocumentFacts(
  document: DocWeaveDocument,
): ReadonlyMap<string, FactMetadata> {
  const internals = documentInternals.get(document);
  if (!internals) throw new TypeError("Invalid DocWeaveDocument");
  return internals.facts;
}

/** @internal */
export function getDocumentFactSources(
  document: DocWeaveDocument,
): ReadonlyMap<string, string> {
  const sources = new Map<string, string>();
  for (const [id, fact] of getDocumentFacts(document)) {
    if (fact.sourceId !== undefined) sources.set(id, fact.sourceId);
  }
  return sources;
}

/** @internal */
export function getDocumentNode(
  document: DocWeaveDocument,
): ProseMirrorNode {
  const internals = documentInternals.get(document);
  if (!internals) throw new TypeError("Invalid DocWeaveDocument");
  return internals.node;
}

function assertValidSourceId(sourceId: string): void {
  if (sourceId.length === 0 || /[\t\n\f\r ]/.test(sourceId)) {
    throw new Error(`Invalid fact source ID: ${JSON.stringify(sourceId)}`);
  }
}

export function buildDoc(
  define: (doc: DocBuilder) => void,
): DocWeaveDocument {
  const nodes: ProseMirrorNode[] = [];
  const facts = new Map<string, FactMetadata>();
  const documentClauses: DocWeaveClause[] = [];
  const clausesById = new Map<string, DocWeaveClause>();
  const clauseIds = new Set<string>();

  function assertUniqueClauseId(id: string): void {
    if (clauseIds.has(id)) {
      throw new Error(`Duplicate clause ID: ${id}`);
    }
    clauseIds.add(id);
  }

  function createClause(
    id: string,
    textContent: string,
    children: readonly DocWeaveClause[] = [],
  ): DocWeaveClause {
    const clause = Object.freeze({
      id,
      textContent,
      children: Object.freeze([...children]),
    });
    clausesById.set(id, clause);
    return clause;
  }

  function buildContent(
    ownerId: string,
    content: ClauseContent,
  ): ProseMirrorNode[] {
    if (typeof content === "string") return [editorSchema.text(content)];

    const inlineNodes: ProseMirrorNode[] = [];
    const inlineBuilder: InlineBuilder = {
      text(value: string): InlineBuilder {
        if (value) inlineNodes.push(editorSchema.text(value));
        return inlineBuilder;
      },
      fact(
        id: string,
        value: string,
        options: FactOptions = {},
      ): InlineBuilder {
        const factId = `generated-text:${ownerId}:${id}`;
        inlineNodes.push(
          editorSchema.node("generated_text", {
            id: factId,
            text: value,
          }),
        );
        if (options.sourceId !== undefined) {
          assertValidSourceId(options.sourceId);
        }
        if (options.sourceId !== undefined || options.label !== undefined) {
          facts.set(factId, { sourceId: options.sourceId, label: options.label });
        }
        return inlineBuilder;
      },
    };

    content(inlineBuilder);
    return inlineNodes;
  }

  function buildOrderedList(
    id: string,
    defineList: (list: OrderedListBuilder) => void,
  ): BuiltOrderedList | undefined {
    const items: ProseMirrorNode[] = [];
    const clauses: DocWeaveClause[] = [];
    const listBuilder: OrderedListBuilder = {
      item(
        itemId: string,
        content: ClauseContent,
        defineItem?: (item: ListItemBuilder) => void,
      ): void {
        assertUniqueClauseId(itemId);
        const managedItemId = `item:${itemId}`;
        const ownContent = buildContent(managedItemId, content);
        const children = [
          editorSchema.node(
            "paragraph",
            null,
            ownContent,
          ),
        ];
        let childClauses: DocWeaveClause[] = [];
        const itemBuilder: ListItemBuilder = {
          orderedList(
            nestedListId: string,
            defineNestedList: (list: OrderedListBuilder) => void,
          ): void {
            if (children.length > 1) {
              throw new Error(
                `List item "${itemId}" may contain only one nested ordered list`,
              );
            }
            const nestedList = buildOrderedList(
              nestedListId,
              defineNestedList,
            );
            if (nestedList) {
              children.push(nestedList.node);
              childClauses = [...nestedList.clauses];
            }
          },
          closingParagraph(closingId: string, closingContent: ClauseContent): void {
            if (children.length !== 2) {
              throw new Error(
                `List item "${itemId}" may contain only one closing paragraph, after its nested ordered list`,
              );
            }
            assertUniqueClauseId(closingId);
            const managedClosingId = `paragraph:${closingId}`;
            const inlineNodes = buildContent(managedClosingId, closingContent);
            children.push(
              editorSchema.node("closing_paragraph", { id: managedClosingId }, inlineNodes),
            );
            childClauses.push(
              createClause(closingId, inlineNodes.map((node) => node.textContent).join("")),
            );
          },
        };

        defineItem?.(itemBuilder);
        items.push(
          editorSchema.node(
            "list_item",
            { id: managedItemId },
            children,
          ),
        );
        clauses.push(
          createClause(
            itemId,
            ownContent.map((node) => node.textContent).join(""),
            childClauses,
          ),
        );
      },
    };

    defineList(listBuilder);
    if (items.length === 0) return undefined;

    return {
      node: editorSchema.node(
        "ordered_list",
        { id: `ordered-list:${id}` },
        items,
      ),
      clauses: Object.freeze(clauses),
    };
  }

  const docBuilder: DocBuilder = {
    paragraph(id: string, content: ClauseContent): void {
      assertUniqueClauseId(id);
      const paragraphId = `paragraph:${id}`;
      const paragraphContent = buildContent(paragraphId, content);
      nodes.push(
        editorSchema.node(
          "paragraph",
          { id: paragraphId },
          paragraphContent,
        ),
      );
      documentClauses.push(
        createClause(
          id,
          paragraphContent.map((node) => node.textContent).join(""),
        ),
      );
    },
    text(id: string, value: string, options?: FactOptions): void {
      value
        .split(/\n+/)
        .map((line) => line.trim())
        .filter(Boolean)
        .forEach((line, index) =>
          docBuilder.paragraph(`${id}-${index}`, (content) => {
            content.fact("text", line, options);
          })
        );
    },
    orderedList(
      id: string,
      defineList: (list: OrderedListBuilder) => void,
    ): void {
      const list = buildOrderedList(id, defineList);
      if (list) {
        nodes.push(list.node);
        documentClauses.push(...list.clauses);
      }
    },
  };

  define(docBuilder);
  const document = editorSchema.node("doc", null, nodes);
  assertValidGeneratedDocument(document);
  return createDocWeaveDocument(
    document,
    facts,
    documentClauses,
    clausesById,
  );
}
