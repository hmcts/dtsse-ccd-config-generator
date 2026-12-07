import { Plugin } from "prosemirror-state";

function trimTrailingNonBreakingSpaces(container: HTMLElement): void {
  for (const paragraph of container.querySelectorAll("p")) {
    const walker = paragraph.ownerDocument.createTreeWalker(
      paragraph,
      paragraph.ownerDocument.defaultView?.NodeFilter.SHOW_TEXT ?? 4,
    );
    const textNodes: Text[] = [];
    let node = walker.nextNode();

    while (node) {
      textNodes.push(node as Text);
      node = walker.nextNode();
    }

    for (let index = textNodes.length - 1; index >= 0; index--) {
      const textNode = textNodes[index]!;
      textNode.data = textNode.data.replace(/\u00a0+$/u, "");
      if (textNode.data) break;
    }
  }
}

/**
 * Word for the web copies each list item in a wrapper of its own, naming its
 * list and level, so numbering restarts at every item. Joins items of the same
 * list into one, nesting deeper levels under the item before them. A wrapper
 * may hold several items; each is placed in turn so none is lost.
 */
function normalizeWordLists(container: HTMLElement): void {
  let listId: string | undefined;
  let rootList: HTMLOListElement | HTMLUListElement | undefined;
  const parentByLevel = new Map<number, HTMLLIElement>();
  const reset = (): void => {
    listId = undefined;
    rootList = undefined;
    parentByLevel.clear();
  };

  for (const wrapper of [...container.children]) {
    const list = wrapper.matches("ol, ul")
      ? wrapper as HTMLOListElement | HTMLUListElement
      : wrapper.querySelector<HTMLOListElement | HTMLUListElement>(
        ":scope > ol, :scope > ul",
      );
    const items = list
      ? [...list.querySelectorAll<HTMLLIElement>(":scope > li")]
      : [];

    if (!list || items.length === 0) {
      reset();
      continue;
    }

    // Wording beside the list in its wrapper reads between its items and
    // those of the wrappers around it, so the list is not joined across it.
    const wording = (side: "previousSibling" | "nextSibling"): boolean => {
      if (wrapper === list) return false;
      for (let node = list[side]; node; node = node[side]) {
        if (node.nodeType !== 8 && node.textContent?.trim()) return true;
      }
      return false;
    };
    if (wording("previousSibling")) reset();

    for (const item of items) {
      const itemListId = item.dataset.listid;
      const level = Number(item.dataset.ariaLevel);

      if (!itemListId || !Number.isInteger(level) || level < 1) {
        reset();
        continue;
      }

      if (itemListId !== listId) reset();
      const parentLevel = Math.max(
        ...[...parentByLevel.keys()].filter((existing) => existing < level),
      );
      const parent = parentByLevel.get(parentLevel);
      if (!parent) {
        // The first clause, or a subclause copied without the one it is under.
        if (rootList) {
          if (item.parentElement !== rootList) rootList.append(item);
        } else {
          listId = itemListId;
          rootList = list;
        }
      } else {
        let nestedList = parent.querySelector<
          HTMLOListElement | HTMLUListElement
        >(":scope > ol, :scope > ul");
        if (!nestedList) {
          nestedList = list.cloneNode(false) as
            | HTMLOListElement
            | HTMLUListElement;
          nestedList.removeAttribute("start");
          parent.append(nestedList);
        }
        nestedList.append(item);
      }

      for (const existingLevel of parentByLevel.keys()) {
        if (existingLevel >= level) parentByLevel.delete(existingLevel);
      }
      parentByLevel.set(level, item);
    }

    if (wording("nextSibling")) reset();
    if (!list.querySelector(":scope > li")) {
      if (wrapper === list || !wrapper.textContent?.trim()) wrapper.remove();
      else list.remove();
    }
  }
}

const BLOCKS = "p, li, ol, ul, div, h1, h2, h3, h4, h5, h6";

const isList = (node: Node): node is HTMLOListElement | HTMLUListElement =>
  node.nodeName === "OL" || node.nodeName === "UL";

/**
 * A list item whose own wording is gone but which still holds subclauses
 * gives them to the item before it, as Word does when a deletion is accepted.
 * With no item before it, they take its place.
 */
function rehomeSubclauses(item: Element): void {
  const nodes = [...item.childNodes];
  if (nodes.some((node) => !isList(node) && node.textContent?.trim())) return;

  const before = item.previousElementSibling;
  for (const list of nodes.filter(isList)) {
    const last = before?.lastElementChild;
    if (!before) item.before(...list.children);
    else if (last?.nodeName === list.nodeName) last.append(...list.children);
    else before.append(list);
  }
  item.remove();
}

/**
 * Leaves out wording the source marks as deleted: tracked deletions and
 * struck-through text. An order has no struck-through wording, so keeping it
 * would make superseded wording read as part of the order. A paragraph or
 * list item left with no wording goes too, rather than stay as a blank clause.
 * Returns whether anything was left out.
 */
function removeDeletedText(container: HTMLElement): boolean {
  let removed = false;
  for (const element of container.querySelectorAll<HTMLElement>(
    "del, s, strike, .msoDel, [style*='line-through' i]",
  )) {
    const { textDecoration, textDecorationLine } = element.style;
    if (
      !element.matches("del, s, strike, .msoDel")
      && !/(?<![\w-])line-through(?![\w-])/iu
        .test(`${textDecoration} ${textDecorationLine}`)
    ) {
      continue;
    }

    let emptied: Element = element;
    while (
      emptied.parentElement
      && emptied.parentElement !== container
      && emptied.parentElement.textContent!.trim() === emptied.textContent!.trim()
    ) {
      emptied = emptied.parentElement;
    }
    const parent = emptied.parentElement;
    element.remove();
    // Keep whitespace outside the deletion when dropping its empty wrappers,
    // but not a whole block's: Word ends each paragraph with a space.
    if (emptied.matches(BLOCKS) || emptied.querySelector(BLOCKS)) emptied.remove();
    else if (emptied !== element) emptied.replaceWith(emptied.textContent!);
    removed = true;
    if (parent?.nodeName === "LI") rehomeSubclauses(parent);
  }
  return removed;
}

/**
 * Google Docs puts a clause's subclauses beside its item rather than in it.
 * Moves them in, as ProseMirror would later, so they are known to be its own.
 */
function nestSubclauses(container: HTMLElement): void {
  for (const list of container.querySelectorAll(":is(ol, ul) > :is(ol, ul)")) {
    const item = list.previousElementSibling;
    if (item?.nodeName === "LI") item.append(list);
  }
}

/** Cleans rich text from a clipboard or stored wording before it is parsed. */
export function normalizeRichText(container: HTMLElement): void {
  nestSubclauses(container);
  // Blank paragraphs around wording that was all deleted are not a paste of
  // blank paragraphs.
  if (removeDeletedText(container) && !container.textContent?.trim()) {
    container.replaceChildren();
  }
  if (container.querySelector("li[data-listid][data-aria-level]")) {
    // Word wraps each run of paragraphs in a long document in a div of its own.
    for (const run of container.querySelectorAll(":scope > div:has(> .ListContainerWrapper)")) {
      run.replaceWith(...run.childNodes);
    }
    trimTrailingNonBreakingSpaces(container);
    normalizeWordLists(container);
  }
}

export function createClipboardPlugin(): Plugin {
  return new Plugin({
    props: {
      transformPastedHTML(html, view) {
        const container = view.dom.ownerDocument.createElement("div");
        container.innerHTML = html;
        normalizeRichText(container);
        return container.innerHTML;
      },
      // A paste holding nothing, as when all its wording was deleted, would
      // otherwise replace the selection with nothing.
      handlePaste: (_view, _event, slice) => slice.size === 0,
    },
  });
}
