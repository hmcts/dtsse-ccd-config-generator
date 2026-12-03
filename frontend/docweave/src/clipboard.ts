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

    for (const item of items) {
      const itemListId = item.dataset.listid;
      const level = Number(item.dataset.ariaLevel);

      if (!itemListId || !Number.isInteger(level) || level < 1) {
        reset();
        continue;
      }

      if (level === 1) {
        if (itemListId === listId && rootList) {
          if (item.parentElement !== rootList) rootList.append(item);
        } else {
          listId = itemListId;
          rootList = list;
        }
      } else {
        const parent = itemListId === listId
          ? parentByLevel.get(level - 1)
          : undefined;
        if (!parent) {
          reset();
          continue;
        }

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

    if (!list.querySelector(":scope > li")) {
      if (wrapper === list || !wrapper.textContent?.trim()) wrapper.remove();
      else list.remove();
    }
  }
}

/**
 * Leaves out wording the source marks as deleted: tracked deletions and
 * struck-through text. An order has no struck-through wording, so keeping it
 * would make superseded wording read as part of the order.
 */
function removeDeletedText(container: HTMLElement): void {
  for (const element of container.querySelectorAll<HTMLElement>(
    "del, s, strike, .msoDel, [style*='line-through' i]",
  )) {
    if (
      element.matches("del, s, strike, .msoDel")
      || /text-decoration[^;]*line-through/iu.test(element.getAttribute("style")!)
    ) {
      element.remove();
    }
  }
}

/** Cleans rich text from a clipboard or stored wording before it is parsed. */
export function normalizeRichText(container: HTMLElement): void {
  removeDeletedText(container);
  if (container.querySelector("li[data-listid][data-aria-level]")) {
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
    },
  });
}
