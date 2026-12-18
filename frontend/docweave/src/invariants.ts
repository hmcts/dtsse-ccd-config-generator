import { type Node as ProseMirrorNode } from "prosemirror-model";

interface ManagedNodeSnapshot {
  node: ProseMirrorNode;
  parentId: string | null;
  /** The user-authored nodes between the managed parent and this node. */
  wrappers: string;
  index: number;
}

interface ManagedDocumentSnapshot {
  nodes: ReadonlyMap<string, ManagedNodeSnapshot>;
}

function managedId(node: ProseMirrorNode): string | undefined {
  const id = node.attrs.id;
  return typeof id === "string" ? id : undefined;
}

// ProseMirror nodes are immutable, so a document's managed structure, and
// whether it fits the schema, never change. The editor asks again on every
// keystroke and render about documents it has already seen: the one the
// previous transaction produced, or a generated document validated when it was
// built. Weak, so a document is collected once the editor lets go of it.
const snapshots = new WeakMap<ProseMirrorNode, ManagedDocumentSnapshot>();
const checkedDocuments = new WeakSet<ProseMirrorNode>();

/** ProseMirror's schema check, made once for each document. */
function checkDocument(document: ProseMirrorNode): void {
  if (checkedDocuments.has(document)) return;
  document.check();
  checkedDocuments.add(document);
}

/** A document with a duplicate managed ID is not cached, so it throws every time. */
function snapshotManagedDocument(
  document: ProseMirrorNode,
): ManagedDocumentSnapshot {
  let snapshot = snapshots.get(document);
  if (!snapshot) {
    snapshot = buildManagedDocumentSnapshot(document);
    snapshots.set(document, snapshot);
  }
  return snapshot;
}

function buildManagedDocumentSnapshot(
  document: ProseMirrorNode,
): ManagedDocumentSnapshot {
  const nodes = new Map<string, ManagedNodeSnapshot>();

  function visit(parent: ProseMirrorNode, parentId: string | null): void {
    const children: Array<
      { id: string; node: ProseMirrorNode; wrappers: string }
    > = [];

    function collect(node: ProseMirrorNode, wrappers: string): void {
      node.forEach((child) => {
        const id = managedId(child);
        if (id === undefined) {
          collect(child, `${wrappers}/${child.type.name}`);
        } else {
          children.push({ id, node: child, wrappers });
        }
      });
    }
    collect(parent, "");

    children.forEach((child, index) => {
      if (nodes.has(child.id)) {
        throw new Error(`Duplicate managed node ID: ${child.id}`);
      }

      nodes.set(child.id, {
        node: child.node,
        parentId,
        wrappers: child.wrappers,
        index,
      });
      visit(child.node, child.id);
    });
  }

  visit(document, null);
  return { nodes };
}

export function assertValidGeneratedDocument(
  document: ProseMirrorNode,
): void {
  checkDocument(document);
  snapshotManagedDocument(document);
}

export function assertValidGeneratedDocumentTransition(
  previousDocument: ProseMirrorNode,
  targetDocument: ProseMirrorNode,
): void {
  checkDocument(previousDocument);
  checkDocument(targetDocument);
  const previous = snapshotManagedDocument(previousDocument);
  const target = snapshotManagedDocument(targetDocument);

  for (const [id, previousNode] of previous.nodes) {
    const targetNode = target.nodes.get(id);
    if (!targetNode) continue;

    if (previousNode.node.type !== targetNode.node.type) {
      throw new Error(`Managed node changed type: ${id}`);
    }
    if (previousNode.parentId !== targetNode.parentId) {
      throw new Error(`Managed node changed parent: ${id}`);
    }
  }
}

export function hasSameManagedStructure(
  beforeDocument: ProseMirrorNode,
  afterDocument: ProseMirrorNode,
): boolean {
  try {
    const before = snapshotManagedDocument(beforeDocument);
    // A transaction that leaves the document as it was, such as moving the
    // selection, keeps its structure. The snapshot above has still rejected
    // a document with duplicate IDs.
    if (beforeDocument === afterDocument) return true;
    const after = snapshotManagedDocument(afterDocument);

    if (before.nodes.size !== after.nodes.size) return false;

    return [...before.nodes].every(([id, beforeNode]) => {
      const afterNode = after.nodes.get(id);
      return afterNode?.node.type === beforeNode.node.type &&
        afterNode.parentId === beforeNode.parentId &&
        afterNode.wrappers === beforeNode.wrappers &&
        afterNode.index === beforeNode.index;
    });
  } catch {
    return false;
  }
}

export function assertCurrentDocumentMatchesGenerated(
  currentDocument: ProseMirrorNode,
  generatedDocument: ProseMirrorNode,
): void {
  checkDocument(currentDocument);
  checkDocument(generatedDocument);
  if (!hasSameManagedStructure(generatedDocument, currentDocument)) {
    throw new Error(
      "Current document does not preserve the generated managed structure",
    );
  }
}
