const INERT_POLICY = "default-src 'none'; img-src data:; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'";

export function inertPreview(markup: string): string {
  return `<!doctype html><meta http-equiv="Content-Security-Policy" content="${INERT_POLICY}">${markup}`;
}

export function previewSandbox(language: string | null): string {
  // Mermaid needs its renderer, not the parent's origin. HTML and SVG need neither.
  return language === "mermaid" ? "allow-scripts" : "";
}

export function encodeDiagramSource(source: string): string {
  return encodeURIComponent(source);
}
