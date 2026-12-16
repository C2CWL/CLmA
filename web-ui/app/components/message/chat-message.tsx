import * as React from "react";
import type { TFunction } from "i18next";
import { useTranslation } from "react-i18next";

import {
  ArrowDown,
  ArrowUp,
  ChevronLeft,
  ChevronRight,
  Clock3,
  Copy,
  Ellipsis,
  FileDown,
  GitFork,
  Pencil,
  RefreshCw,
  Trash2,
  Zap,
} from "lucide-react";

import { useSettingsStore } from "~/stores";
import type {
  AssistantProfile,
  MessageDto,
  MessageNodeDto,
  ProviderModel,
  UIMessagePart,
} from "~/types";

import { copyTextToClipboard } from "~/lib/clipboard";
import { convertMessageToMarkdown, downloadMarkdown } from "~/lib/export-markdown";
import { cn } from "~/lib/utils";
import { Button } from "~/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "~/components/ui/dropdown-menu";
import { ChatMessageAnnotationsRow } from "./chat-message-annotations";
import { ChatMessageAvatarRow } from "./chat-message-avatar-row";
import { MessageParts } from "./message-part";

interface ChatMessageProps {
  node: MessageNodeDto;
  message: MessageDto;
  loading?: boolean;
  isLastMessage?: boolean;
  assistant?: AssistantProfile | null;
  model?: ProviderModel | null;
  onEdit?: (message: MessageDto) => void | Promise<void>;
  onRegenerate?: (messageId: string) => void | Promise<void>;
  onSelectBranch?: (nodeId: string, selectIndex: number) => void | Promise<void>;
  onDelete?: (messageId: string) => void | Promise<void>;
  onFork?: (messageId: string) => void | Promise<void>;
  onToolApproval?: (toolCallId: string, approved: boolean, reason: string, answer?: string) => void | Promise<void>;
}

function visiblePart(part: UIMessagePart) {
  if (part.type === "tool") return true;
  if (part.type === "reasoning") return Boolean(part.reasoning.trim());
  if (part.type === "text") return Boolean(part.text.trim());
  if (!Object.hasOwn(copyLabels, part.type)) return false;
  return Boolean(part.url.trim() || (part.type === "document" && part.fileName.trim()));
}

const copyLabels = {
  tool: "chat_message.copy_tool",
  document: "chat_message.copy_document",
  image: "chat_message.copy_image",
  audio: "chat_message.copy_audio",
  video: "chat_message.copy_video",
} as const;

function copyParts(parts: UIMessagePart[], t: TFunction) {
  const lines: string[] = [];
  for (const part of parts) {
    if (part.type === "reasoning" || part.type === "text") {
      const value = part.type === "text" ? part.text : part.reasoning;
      if (value.trim()) lines.push(value);
    } else if (Object.hasOwn(copyLabels, part.type)) {
      const value = part.type === "tool" ? part.toolName
        : part.type === "document" ? part.fileName : part.url;
      lines.push(`[${t(copyLabels[part.type])}] ${value}`);
    }
  }
  const content = lines.join("\n\n").trim();
  if (content) void copyTextToClipboard(content).catch(() => undefined);
}

function searchResults(raw: string): unknown[] {
  const source = raw.trim();
  const block = /^```(?:json)?\s*([\s\S]*?)\s*```$/i.exec(source);
  try {
    const data = JSON.parse(block?.[1] ?? source);
    return Array.isArray(data?.items) ? data.items : [];
  } catch {
    return [];
  }
}

function useCitationLinks(parts: UIMessagePart[]) {
  return React.useMemo(() => {
    const links = new Map<string, string>();
    for (const part of parts) {
      if (part.type !== "tool" || part.toolName !== "search_web") continue;
      const raw = part.output.flatMap((piece) => piece.type === "text" ? [piece.text] : []).join("\n");
      for (const result of searchResults(raw)) {
        if (!result || typeof result !== "object" || !("id" in result) || !("url" in result)) continue;
        const key = String(result.id ?? "").trim();
        const href = String(result.url ?? "").trim();
        if (key && href && !links.has(key)) links.set(key, href);
      }
    }
    return (key: string) => {
      const href = links.get(key.trim());
      if (href && typeof window !== "undefined") window.open(href, "_blank", "noopener,noreferrer");
    };
  }, [parts]);
}

function alignment(right: boolean) {
  return right ? "justify-end" : "justify-start";
}

const UsageDetails = React.memo(function UsageDetails({ message }: Pick<ChatMessageProps, "message">) {
  const { t } = useTranslation("message");
  const display = useSettingsStore(({ settings }) => settings?.displaySetting);
  const { usage, createdAt, finishedAt, role } = message;
  if (!display?.showTokenUsage || !usage) return null;

  const { format } = new Intl.NumberFormat();
  const promptTokens = format(usage.promptTokens);
  const input = usage.cachedTokens > 0
    ? t("chat_message.prompt_tokens_with_cache", { promptTokens, cachedTokens: format(usage.cachedTokens) })
    : t("chat_message.prompt_tokens", { promptTokens });
  const output = t("chat_message.completion_tokens", { completionTokens: format(usage.completionTokens) });
  const seconds = ((finishedAt ? Date.parse(finishedAt) : Date.now()) - Date.parse(createdAt)) / 1000;

  function metric(Icon: typeof Zap, text: string) {
    return (
      <div className="inline-flex items-center gap-1">
        <Icon className="size-3" />
        <span>{text}</span>
      </div>
    );
  }

  return (
    <div className={cn(
      "flex w-full flex-wrap items-center gap-x-3 gap-y-1 text-[11px] text-muted-foreground/50",
      alignment(role === "USER"),
    )}>
      {metric(ArrowUp, input)}
      {metric(ArrowDown, output)}
      {seconds > 0 && usage.completionTokens > 0 && (
        <>
          {metric(Zap, t("chat_message.tokens_per_second", { value: (usage.completionTokens / seconds).toFixed(1) }))}
          {metric(Clock3, t("chat_message.duration_seconds", { value: seconds.toFixed(1) }))}
        </>
      )}
    </div>
  );
});

type Controls = Pick<ChatMessageProps,
  "node" | "message" | "loading" | "onEdit" | "onSelectBranch" | "onRegenerate" | "onDelete" | "onFork"
>;

const Toolbar = React.memo(function Toolbar({
  message, node, loading, onEdit, onSelectBranch, onRegenerate, onDelete, onFork,
}: Controls) {
  const { t } = useTranslation("message");
  const [task, setTask] = React.useState<"regenerate" | "branch" | "fork" | "delete" | null>(null);
  const blocked = Boolean(loading || task);
  const { role, id, parts } = message;
  const right = role === "USER";
  const editable = (right || role === "ASSISTANT") && parts.some(({ type }) =>
    ["text", "image", "video", "audio", "document"].includes(type),
  );
  const position = node.selectIndex;
  const total = node.messages.length;

  async function run(kind: NonNullable<typeof task>, perform: () => void | Promise<void>) {
    if (kind === "delete" && !window.confirm(t("chat_message.delete_confirm"))) return;
    if (kind === "regenerate" && right && !window.confirm(t("chat_message.regenerate_from_user_confirm"))) return;
    setTask(kind);
    try {
      await perform();
    } finally {
      setTask(null);
    }
  }

  const button = { type: "button", size: "icon-xs", variant: "ghost", disabled: blocked } as const;
  function step(delta: -1 | 1) {
    const target = position + delta;
    const title = delta < 0 ? t("chat_message.previous_branch") : t("chat_message.next_branch");
    const Icon = delta < 0 ? ChevronLeft : ChevronRight;
    return (
      <Button
        {...button}
        title={title}
        aria-label={title}
        disabled={blocked || (delta < 0 ? position <= 0 : position >= total - 1)}
        onClick={() => {
          if (onSelectBranch && target >= 0 && target < total && target !== position) {
            void run("branch", () => onSelectBranch(node.id, target));
          }
        }}
      >
        <Icon className="size-3.5" />
      </Button>
    );
  }

  const menu = (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button {...button} title={t("chat_message.more_actions")} aria-label={t("chat_message.more_actions")}>
          <Ellipsis className="size-3.5" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align={right ? "end" : "start"}>
        {[false, true].map((reasoning) => (
          <DropdownMenuItem
            key={String(reasoning)}
            onSelect={() => downloadMarkdown(convertMessageToMarkdown(message, reasoning), `message-${id}.md`)}
          >
            <FileDown className="size-3.5" />
            {reasoning ? t("chat_message.export_markdown_with_reasoning") : t("chat_message.export_markdown")}
          </DropdownMenuItem>
        ))}
        {onFork && (
          <DropdownMenuItem disabled={blocked} onSelect={() => void run("fork", () => onFork(id))}>
            <GitFork className="size-3.5" />
            {t("chat_message.create_fork")}
          </DropdownMenuItem>
        )}
        {onDelete && (
          <DropdownMenuItem disabled={blocked} variant="destructive" onSelect={() => void run("delete", () => onDelete(id))}>
            <Trash2 className="size-3.5" />
            {t("chat_message.delete")}
          </DropdownMenuItem>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );

  return (
    <div className={cn("flex w-full items-center gap-1", alignment(right))}>
      <Button
        {...button}
        title={t("chat_message.copy")}
        aria-label={t("chat_message.copy_message")}
        onClick={() => copyParts(parts, t)}
      >
        <Copy className="size-3.5" />
      </Button>
      {onEdit && editable && (
        <Button
          {...button}
          title={t("chat_message.edit")}
          aria-label={t("chat_message.edit_message")}
          onClick={() => void onEdit(message)}
        >
          <Pencil className="size-3.5" />
        </Button>
      )}
      {onRegenerate && (
        <Button
          {...button}
          title={t("chat_message.regenerate")}
          aria-label={t("chat_message.regenerate")}
          onClick={() => void run("regenerate", () => onRegenerate(id))}
        >
          <RefreshCw className={cn("size-3.5", task === "regenerate" && "animate-spin")} />
        </Button>
      )}
      {onSelectBranch && total > 1 && (
        <>
          {step(-1)}
          <span className="text-[11px] text-muted-foreground">{position + 1}/{total}</span>
          {step(1)}
        </>
      )}
      {menu}
    </div>
  );
});

export const ChatMessage = React.memo(function ChatMessage({
  message, loading = false, isLastMessage = false, assistant, model, onToolApproval, ...controls
}: ChatMessageProps) {
  const { role, parts, annotations } = message;
  const right = role === "USER";
  const populated = parts.some(visiblePart);
  const openSource = useCitationLinks(parts);
  const bubble = right ? "max-w-[85%] rounded-lg bg-muted px-4 py-3" : "w-full";
  const actions = (isLastMessage ? !loading : populated) && (
    <div data-message-actions className={right ? "-mr-1.25" : "-ml-1.25"}>
      <Toolbar {...controls} message={message} loading={loading} />
    </div>
  );

  return (
    <div
      data-message-role={role.toLowerCase()}
      data-message-loading={loading || undefined}
      className={cn("flex flex-col gap-4", right ? "items-end" : "items-start")}
    >
      <div className="flex w-full flex-col gap-2">
        <ChatMessageAvatarRow
          assistant={assistant}
          model={model}
          loading={loading}
          hasMessageContent={populated}
          message={message}
        />
        <div className={cn("flex w-full", alignment(right))}>
          <div data-message-bubble className={cn("flex flex-col gap-2 text-sm", bubble)}>
            <MessageParts
              onClickCitation={openSource}
              onToolApproval={onToolApproval}
              loading={loading}
              parts={parts}
            />
          </div>
        </div>
      </div>
      {actions}
      <ChatMessageAnnotationsRow alignRight={right} annotations={annotations} />
      <UsageDetails message={message} />
    </div>
  );
});
