/** Code block languages that can be shown as a rendered preview, mapped to the preview kind. */
const PREVIEW_KIND_BY_LANGUAGE: ReadonlyMap<string, string> = new Map([
  ["html", "html"],
  ["htm", "html"],
  ["xml", "html"],
  ["svg", "svg"],
  ["md", "markdown"],
  ["markdown", "markdown"],
  ["mermaid", "mermaid"],
  ["mmd", "mermaid"],
]);

export function getCodePreviewLanguage(language: string): string | null {
  const key = language.trim().toLowerCase();
  return PREVIEW_KIND_BY_LANGUAGE.get(key) ?? null;
}
