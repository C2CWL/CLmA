const OFFSCREEN_TEXTAREA_STYLE: Partial<CSSStyleDeclaration> = {
  position: "fixed",
  top: "0",
  left: "0",
  opacity: "0",
  pointerEvents: "none",
};

/** Legacy copy path for browsers without the async clipboard API (e.g. plain http on LAN). */
function copyWithHiddenTextarea(text: string): boolean {
  if (typeof document === "undefined" || !document.body) return false;

  const field = document.createElement("textarea");
  field.value = text;
  field.readOnly = true;
  Object.assign(field.style, OFFSCREEN_TEXTAREA_STYLE);
  document.body.append(field);

  const selection = document.getSelection();
  const previousRange =
    selection && selection.rangeCount > 0 ? selection.getRangeAt(0) : null;

  field.focus();
  field.select();
  field.setSelectionRange(0, text.length);

  let ok = false;
  try {
    ok = document.execCommand("copy");
  } catch {
    ok = false;
  }

  field.remove();

  if (selection) {
    selection.removeAllRanges();
    if (previousRange) selection.addRange(previousRange);
  }
  return ok;
}

/** Copies text, preferring navigator.clipboard and falling back to execCommand. */
export async function copyTextToClipboard(text: string): Promise<void> {
  if (typeof window === "undefined") {
    throw new Error("Clipboard is not available");
  }

  let clipboardError: unknown = null;
  const hasClipboard = Boolean(navigator?.clipboard?.writeText);
  if (hasClipboard) {
    try {
      await navigator.clipboard.writeText(text);
      return;
    } catch (error) {
      clipboardError = error;
    }
  }

  if (copyWithHiddenTextarea(text)) return;

  throw clipboardError ?? new Error("Clipboard copy failed");
}
