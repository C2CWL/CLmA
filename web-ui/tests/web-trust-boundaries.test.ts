import assert from "node:assert/strict";
import test from "node:test";
import { encodeDiagramSource, inertPreview, previewSandbox } from "../app/components/workbench/preview-policy";
import { toWebInputParts } from "../app/lib/message-input";

test("HTML and SVG do not get origin or script privileges; Mermaid gets only scripts", () => {
  assert.equal(previewSandbox("html"), "");
  assert.equal(previewSandbox("svg"), "");
  assert.equal(previewSandbox("mermaid"), "allow-scripts");
  const document = inertPreview("<p>preview</p>");
  assert.match(document, /^<!doctype html><meta http-equiv="Content-Security-Policy"/);
  assert.match(document, /default-src 'none'/);
  assert.ok(document.endsWith("<p>preview</p>"));
  const diagram = 'A["label"] --> B';
  assert.equal(decodeURIComponent(encodeDiagramSource(diagram)), diagram);
  assert.ok(!encodeDiagramSource(diagram).includes('"'));
});

test("message input carries IDs and text, never attachment URLs or display metadata", () => {
  const parts = toWebInputParts([
    { type: "text", text: "A question", metadata: { local: true } },
    { type: "document", url: "file:///upload/example.txt", fileName: "example.txt", mime: "text/plain", metadata: { fileId: 20 } },
  ]);
  assert.deepEqual(parts, [{ type: "text", text: "A question" }, { type: "upload", fileId: 20 }]);
  assert.throws(() => toWebInputParts([{ type: "image", url: "https://example.org/image.png" }]));
});
