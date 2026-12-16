import type { Conversation, MessageNode } from "./conversation";
import type { MessageDto, MessageNodeDto } from "./dto";
import type { UIMessage } from "./message";
import type {
  DocumentPart,
  ImagePart,
  ReasoningPart,
  TextPart,
  ToolPart,
  UIMessagePart,
} from "./parts";

function selected<T>({ messages, selectIndex }: { messages: readonly T[]; selectIndex: number }): T {
  return messages[selectIndex] ?? messages[0];
}

export function getCurrentMessage(node: MessageNode): UIMessage {
  return selected(node);
}

export function getCurrentMessageDto(node: MessageNodeDto): MessageDto {
  return selected(node);
}

export function getCurrentMessages({ messageNodes }: Conversation): UIMessage[] {
  return messageNodes.map(selected<UIMessage>);
}

function matches<K extends UIMessagePart["type"]>(
  part: UIMessagePart,
  kind: K,
): part is Extract<UIMessagePart, { type: K }> {
  return part.type === kind;
}

export function isTextPart(part: UIMessagePart): part is TextPart {
  return matches(part, "text");
}

export function isImagePart(part: UIMessagePart): part is ImagePart {
  return matches(part, "image");
}

export function isReasoningPart(part: UIMessagePart): part is ReasoningPart {
  return matches(part, "reasoning");
}

export function isToolPart(part: UIMessagePart): part is ToolPart {
  return matches(part, "tool");
}

export function isDocumentPart(part: UIMessagePart): part is DocumentPart {
  return matches(part, "document");
}
