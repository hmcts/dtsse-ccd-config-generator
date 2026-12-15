import { type Node as ProseMirrorNode } from "prosemirror-model";
import { Plugin } from "prosemirror-state";
import { Decoration, DecorationSet } from "prosemirror-view";

/**
 * The number each of a document's top-level blocks starts at, for the ordered
 * lists among them: the lists count on from one another, so clauses are
 * numbered through the document whatever lies between them. Other blocks,
 * bulleted lists among them, get no number.
 */
export function listStarts(doc: ProseMirrorNode): Array<number | undefined> {
  const starts: Array<number | undefined> = [];
  let nextNumber = 1;
  doc.forEach((node) => {
    if (node.type.name !== "ordered_list") {
      starts.push(undefined);
      return;
    }
    starts.push(nextNumber);
    nextNumber += node.childCount;
  });
  return starts;
}

function createListStartDecorations(doc: ProseMirrorNode): DecorationSet {
  const decorations: Decoration[] = [];
  const starts = listStarts(doc);

  doc.forEach((node, position, index) => {
    const start = starts[index];
    if (start === undefined) return;

    decorations.push(
      Decoration.node(
        position,
        position + node.nodeSize,
        { start: String(start) },
      ),
    );
  });

  return DecorationSet.create(doc, decorations);
}

export function createListNumberingPlugin(): Plugin {
  // The view asks for decorations on every update, the selection moving
  // included, and the numbers depend on nothing but the document.
  const decorationsByDocument = new WeakMap<ProseMirrorNode, DecorationSet>();
  return new Plugin({
    props: {
      decorations(state) {
        let decorations = decorationsByDocument.get(state.doc);
        if (!decorations) {
          decorations = createListStartDecorations(state.doc);
          decorationsByDocument.set(state.doc, decorations);
        }
        return decorations;
      },
    },
  });
}
