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

  // Snapshot children: normalizeWordLists mutates the DOM while iterating.
  for (const wrapper of Array.from(container.children)) {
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

      if (itemListId !== listId) reset();
      const parentLevel = Math.max(
        ...[...parentByLevel.keys()].filter((existing) => existing < level),
      );
      const parent = parentByLevel.get(parentLevel);
      if (!parent) {
        // The first clause, or a subclause copied without the one it is under.
        if (rootList?.nodeName === list.nodeName) {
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

    if (!list.querySelector(":scope > li")) {
      if (wrapper === list || !wrapper.textContent?.trim()) wrapper.remove();
      else list.remove();
    }
  }
}

export function createClipboardPlugin(): Plugin {
  return new Plugin({
    props: {
      transformPastedHTML(html, view) {
        // Pasted HTML is untrusted: it can come from any web page. An element of
        // the live document loads images even while detached, so markup such as
        // <img src=x onerror=...> would run script in the host page. A document
        // of its own, as insertHtml uses, runs no scripts or image handlers.
        const container = view.dom.ownerDocument.implementation
          .createHTMLDocument("").body;
        container.innerHTML = html;

        if (container.querySelector("li[data-listid][data-aria-level]")) {
          // Word wraps each run of paragraphs in a long document in a div of its own.
          for (const run of container.querySelectorAll(":scope > div:has(> .ListContainerWrapper)")) {
            run.replaceWith(...run.childNodes);
          }
          trimTrailingNonBreakingSpaces(container);
          normalizeWordLists(container);
        }

        return container.innerHTML;
      },
    },
  });
}
