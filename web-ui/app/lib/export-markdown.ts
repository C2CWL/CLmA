import type { ConversationDto, MessageDto } from "~/types";

function quoteAsThinking(reasoning: string): string[] {
  return ["> **Thinking:**", ...reasoning.trim().split("\n").map((line) => "> " + line), ""];
}

/** Markdown lines for the parts of one message (text, optional reasoning, images, documents). */
function partLines(message: MessageDto, includeReasoning: boolean): string[] {
  const out: string[] = [];
  for (const part of message.parts) {
    switch (part.type) {
      case "text":
        if (part.text.trim()) out.push(part.text.trim(), "");
        break;
      case "reasoning":
        if (includeReasoning && part.reasoning.trim()) out.push(...quoteAsThinking(part.reasoning));
        break;
      case "image":
        if (part.url) out.push("![image](" + part.url + ")", "");
        break;
      case "document":
        if (part.fileName) out.push("[" + part.fileName + "](" + part.url + ")", "");
        break;
      default:
        break;
    }
  }
  return out;
}

export function convertMessageToMarkdown(message: MessageDto, includeReasoning: boolean): string {
  return partLines(message, includeReasoning).join("\n").trim();
}

function roleHeading(role: string): string {
  if (role === "USER") return "## User";
  if (role === "ASSISTANT") return "## Assistant";
  return "## " + role;
}

export function convertConversationToMarkdown(detail: ConversationDto, includeReasoning: boolean): string {
  const out: string[] = [];
  if (detail.title) out.push("# " + detail.title, "");

  for (const node of detail.messages) {
    // Only the currently selected branch of each node is exported.
    const message = node.messages[node.selectIndex] ?? node.messages[0];
    if (!message) continue;
    out.push(roleHeading(message.role), "", ...partLines(message, includeReasoning));
  }
  return out.join("\n").trim();
}

export function downloadMarkdown(content: string, filename: string) {
  const blob = new Blob([content], { type: "text/markdown;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}
