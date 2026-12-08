import { type DOMWindow } from "jsdom";

/**
 * jsdom implements neither the dialog API nor layout geometry ProseMirror
 * queries on keydown (getClientRects / getBoundingClientRect on Range and
 * Text). These stand-ins live here so tests and shipped code can call the real
 * APIs unconditionally.
 */
export function polyfillBrowserApis(window: DOMWindow): void {
  window.HTMLDialogElement.prototype.showModal ??= function showModal(): void {
    this.setAttribute("open", "");
  };
  window.HTMLDialogElement.prototype.close ??= function close(): void {
    if (!this.hasAttribute("open")) return;
    this.removeAttribute("open");
    this.dispatchEvent(new window.Event("close"));
  };

  const emptyRect = () => new window.DOMRect();
  Object.defineProperty(window.Range.prototype, "getClientRects", {
    configurable: true,
    value: () => [emptyRect()],
  });
  for (const prototype of [window.Range.prototype, window.Text.prototype]) {
    Object.defineProperty(prototype, "getBoundingClientRect", {
      configurable: true,
      value: emptyRect,
    });
  }
  Object.defineProperty(window.Text.prototype, "getClientRects", {
    configurable: true,
    value: () => [emptyRect()],
  });
}
