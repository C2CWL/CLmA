"use client";

import type { ComponentProps } from "react";

import { Button } from "~/components/ui/button";
import { cn } from "~/lib/utils";
import { ArrowDownIcon, DownloadIcon } from "lucide-react";
import { useCallback } from "react";
import { StickToBottom, useStickToBottomContext } from "use-stick-to-bottom";

export type ConversationProps = ComponentProps<typeof StickToBottom>;

const defaults = { initial: "instant", resize: "smooth", role: "log" } as const;
const iconButton = { type: "button", variant: "outline", size: "icon" } as const;

export const Conversation = ({ className, ...rest }: ConversationProps) => {
  const layout = cn("relative flex-1 overflow-y-hidden", className);
  return <StickToBottom className={layout} {...defaults} {...rest} />;
};

export type ConversationContentProps = ComponentProps<typeof StickToBottom.Content>;

export const ConversationContent = (props: ConversationContentProps) => {
  const spacing = cn("flex flex-col gap-8 p-4", props.className);
  return <StickToBottom.Content {...props} className={spacing} />;
};

export type ConversationEmptyStateProps = ComponentProps<"div"> & {
  title?: string;
  description?: string;
  icon?: React.ReactNode;
};

export const ConversationEmptyState = ({
  className,
  title = "No messages yet",
  description = "Start a conversation to see messages here",
  icon,
  children,
  ...props
}: ConversationEmptyStateProps) => {
  const layout = cn(
    "flex size-full flex-col items-center justify-center gap-3 p-8 text-center",
    className,
  );
  const placeholder = (
    <>
      {icon && <div className="text-muted-foreground">{icon}</div>}
      <div className="space-y-1">
        <h3 className="font-medium text-sm">{title}</h3>
        {description && <p className="text-muted-foreground text-sm">{description}</p>}
      </div>
    </>
  );
  return <div className={layout} {...props}>{children ?? placeholder}</div>;
};

export type ConversationScrollButtonProps = ComponentProps<typeof Button>;

export const ConversationScrollButton = ({
  className,
  ...props
}: ConversationScrollButtonProps) => {
  const { isAtBottom, scrollToBottom } = useStickToBottomContext();

  const goToEnd = useCallback(() => { scrollToBottom(); }, [scrollToBottom]);
  if (isAtBottom) return false;

  return (
    <Button
      {...iconButton}
      onClick={goToEnd}
      className={cn(
        "absolute bottom-4 left-[50%] translate-x-[-50%] rounded-full dark:bg-background dark:hover:bg-muted",
        className,
      )}
      {...props}
    >
      <ArrowDownIcon className="size-4" />
    </Button>
  );
};

export interface ConversationMessage {
  role: "user" | "assistant" | "system" | "data" | "tool";
  content: string;
}

export type ConversationDownloadProps = Omit<ComponentProps<typeof Button>, "onClick"> & {
  messages: ConversationMessage[];
  filename?: string;
  formatMessage?: (message: ConversationMessage, index: number) => string;
};

function markdownEntry({ role, content }: ConversationMessage) {
  const author = role.replace(/^./, letter => letter.toUpperCase());
  return `**${author}:** ${content}`;
}

export const messagesToMarkdown = (
  messages: ConversationMessage[],
  formatMessage: (message: ConversationMessage, index: number) => string = markdownEntry,
): string => {
  const entries = messages.map((entry, index) => formatMessage(entry, index));
  return entries.join("\n\n");
};

function saveMarkdown(name: string, text: string) {
  const file = new Blob([text], { type: "text/markdown" });
  const anchor = document.createElement("a");
  const resource = URL.createObjectURL(file);
  try {
    anchor.href = resource;
    anchor.download = name;
    document.body.append(anchor);
    anchor.click();
  } finally {
    anchor.remove();
    URL.revokeObjectURL(resource);
  }
}

export const ConversationDownload = ({
  messages,
  filename = "conversation.md",
  formatMessage = markdownEntry,
  className,
  children,
  ...props
}: ConversationDownloadProps) => {
  const save = useCallback(
    () => saveMarkdown(filename, messagesToMarkdown(messages, formatMessage)),
    [filename, messages, formatMessage],
  );

  return (
    <Button
      className={cn(
        "absolute top-4 right-4 rounded-full dark:bg-background dark:hover:bg-muted",
        className,
      )}
      {...iconButton}
      onClick={save}
      {...props}
    >
      {children ?? <DownloadIcon className="size-4" />}
    </Button>
  );
};
