import type { UIMessagePart } from "~/types";

export type WebInputPart =
  | { type: "text"; text: string }
  | { type: "upload"; fileId: number }
  | { type: "retained_attachment"; index: number };

export function toWebInputParts(parts: UIMessagePart[]): WebInputPart[] {
  return parts.map((part) => {
    if (part.type === "text") return { type: "text", text: part.text };
    const fileId = part.metadata?.fileId;
    if (
      (part.type === "image" || part.type === "video" || part.type === "audio" || part.type === "document") &&
      typeof fileId === "number" && Number.isSafeInteger(fileId) && fileId > 0
    ) {
      return { type: "upload", fileId };
    }
    throw new Error("Unsupported message part. Upload the attachment again.");
  });
}
