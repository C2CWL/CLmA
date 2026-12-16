import * as React from "react";

import { fileTypeFromBuffer } from "file-type";
import {
  ArrowUp,
  File,
  FileDown,
  Image,
  LoaderCircle,
  Mic,
  Plus,
  Square,
  Video,
  X,
  Zap,
} from "lucide-react";
import { useTranslation } from "react-i18next";
import { toast } from "sonner";

import { useCurrentAssistant } from "~/hooks/use-current-assistant";
import { ModelList } from "~/components/input/model-list";
import { ReasoningPickerButton } from "~/components/input/reasoning-picker";
import { SearchPickerButton } from "~/components/input/search-picker";
import { McpPickerButton } from "~/components/input/mcp-picker";
import { ExtensionPickerButton } from "~/components/input/extension-picker";
import { useSettingsStore } from "~/stores";
import { Button } from "~/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "~/components/ui/dropdown-menu";
import { Textarea } from "~/components/ui/textarea";
import { useFileUrl } from "~/lib/files";
import { cn } from "~/lib/utils";
import api from "~/services/api";
import type { ConversationDto, UIMessagePart, UploadFilesResponseDto } from "~/types";

export interface ChatInputProps {
  value: string;
  attachments: UIMessagePart[];
  suggestions?: string[];
  conversation?: ConversationDto | null;
  draftKey?: string | null;
  ready?: boolean;
  disabled?: boolean;
  isGenerating?: boolean;
  isEditing?: boolean;
  onValueChange: (value: string) => void;
  onAddParts: (parts: UIMessagePart[]) => void;
  shouldDeleteFileOnRemove?: (part: UIMessagePart) => boolean;
  onRemovePart: (index: number, part: UIMessagePart) => Promise<void> | void;
  onSend: () => Promise<void> | void;
  onStop?: () => Promise<void> | void;
  onCancelEdit?: () => void;
  onSuggestionClick?: (suggestion: string) => void;
  onExportConversation?: (includeReasoning: boolean) => void;
  className?: string;
}

function AttachmentThumbnail({ url }: { url: string }) {
  const { url: src } = useFileUrl(url);
  return <img alt="upload" className="size-5 rounded object-cover" src={src} />;
}

const documents = new Set([
  "application/pdf",
  "application/msword",
  "application/vnd.ms-excel",
  "application/vnd.ms-powerpoint",
  "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
  "application/vnd.openxmlformats-officedocument.presentationml.presentation",
]);

function mediaKind(mime: string) {
  return (["image", "video", "audio"] as const).find((kind) => mime.startsWith(kind + "/"));
}

async function prepareAttachment(file: globalThis.File) {
  const signature = await fileTypeFromBuffer(await file.slice(0, 4100).arrayBuffer());
  if (signature && !documents.has(signature.mime) && !mediaKind(signature.mime)) return null;

  const type = signature?.mime ?? "text/plain";
  if (type === file.type) return file;
  return new globalThis.File([file], file.name, { type });
}

function uploadedPart({
  id,
  url,
  mime,
  fileName,
}: UploadFilesResponseDto["files"][number]): UIMessagePart {
  const type = mediaKind(mime);
  const metadata = { fileId: id };
  return type ? { type, url, metadata } : { type: "document", url, fileName, mime, metadata };
}

function useFileDrop(enabled: boolean, receive: (files: FileList) => Promise<void>) {
  const [highlight, setHighlight] = React.useState(false);
  const nesting = React.useRef(0);

  function reset() {
    nesting.current = 0;
    setHighlight(false);
  }

  React.useEffect(() => {
    if (!enabled) reset();
  }, [enabled]);

  function intercept(event: React.DragEvent<HTMLDivElement>) {
    const data = event.dataTransfer;
    if (event.type !== "dragleave") {
      if (!enabled && event.type !== "drop") return;
      if (
        !data ||
        (!data.files.length && !Array.from(data.items).some((entry) => entry.kind === "file"))
      )
        return;
    }
    event.preventDefault();
    event.stopPropagation();
    switch (event.type) {
      case "drop":
        reset();
        if (enabled) void receive(data.files);
        break;
      case "dragleave":
        if (--nesting.current <= 0) reset();
        break;
      case "dragenter":
        nesting.current++;
        setHighlight(true);
        break;
      case "dragover":
        data.dropEffect = "copy";
        setHighlight(true);
    }
  }

  return {
    highlight,
    handlers: {
      onDrop: intercept,
      onDragOver: intercept,
      onDragEnter: intercept,
      onDragLeave: intercept,
    },
  };
}

function FileMenu({
  enabled,
  upload,
  onExportConversation,
}: Pick<ChatInputProps, "onExportConversation"> & {
  enabled: boolean;
  upload: (files: FileList | null) => Promise<void>;
}) {
  const { t } = useTranslation("input");
  const [open, changeOpen] = React.useState(false);
  const images = React.useRef<HTMLInputElement>(null);
  const documentsInput = React.useRef<HTMLInputElement>(null);

  React.useEffect(() => {
    if (!enabled) changeOpen(false);
  }, [enabled]);

  async function choose({ currentTarget }: React.ChangeEvent<HTMLInputElement>) {
    await upload(currentTarget.files);
    currentTarget.value = "";
  }

  return (
    <DropdownMenu open={open} onOpenChange={changeOpen}>
      <input className="hidden" multiple type="file" ref={documentsInput} onChange={choose} />
      <input
        className="hidden"
        multiple
        type="file"
        ref={images}
        onChange={choose}
        accept="image/*"
      />
      <DropdownMenuTrigger asChild>
        <Button
          disabled={!enabled}
          size="icon"
          variant="ghost"
          className="size-8 rounded-full text-muted-foreground hover:text-foreground"
        >
          <Plus className={cn("size-4 transition-transform", open && "rotate-45")} />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent side="top" align="start" className="min-w-36">
        <DropdownMenuItem onClick={() => images.current?.click()}>
          <Image className="size-4" />
          {t("chat.upload_image")}
        </DropdownMenuItem>
        <DropdownMenuItem onClick={() => documentsInput.current?.click()}>
          <File className="size-4" />
          {t("chat.upload_document")}
        </DropdownMenuItem>
        {onExportConversation &&
          [false, true].map((reasoning) => (
            <DropdownMenuItem
              key={String(reasoning)}
              onClick={() => onExportConversation(reasoning)}
            >
              <FileDown className="size-4" />
              {reasoning
                ? t("chat.export_conversation_with_reasoning")
                : t("chat.export_conversation")}
            </DropdownMenuItem>
          ))}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

function MessageShortcuts({
  enabled,
  insert,
}: {
  enabled: boolean;
  insert: (text: string) => void;
}) {
  const { currentAssistant, settings } = useCurrentAssistant();
  const { t } = useTranslation("input");
  const ids = currentAssistant?.quickMessageIds;
  const messages = settings?.quickMessages;
  const choices = React.useMemo(() => {
    if (!Array.isArray(ids)) return [];
    const selected = new Set(ids);
    return (messages ?? []).flatMap(({ id, title, content }) => {
      if (!selected.has(id) || !content.trim()) return [];
      return [
        { label: title.trim() || t("chat.quick_message_default_title"), text: content.trim() },
      ];
    });
  }, [ids, messages, t]);

  if (!choices.length) return null;
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button
          disabled={!enabled}
          size="icon"
          variant="ghost"
          type="button"
          className="size-8 rounded-full text-muted-foreground hover:text-foreground"
        >
          <Zap className="size-4" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent
        side="top"
        align="start"
        className="w-[min(92vw,20rem)] max-h-64 overflow-y-auto"
      >
        {choices.map(({ label, text }, index) => (
          <DropdownMenuItem
            className="items-start"
            key={label + "-" + index}
            onClick={() => insert(text)}
          >
            <div className="min-w-0">
              <div className="truncate text-sm font-medium">{label}</div>
              <div className="text-muted-foreground mt-0.5 line-clamp-2 text-xs">{text}</div>
            </div>
          </DropdownMenuItem>
        ))}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

export const ChatInput = React.memo(function Composer(props: ChatInputProps) {
  const {
    value,
    attachments,
    suggestions = [],
    ready = true,
    disabled,
    isGenerating,
    onSend,
    onStop,
    onValueChange,
    onSuggestionClick,
    shouldDeleteFileOnRemove,
    onRemovePart,
  } = props;
  const { t } = useTranslation("input");
  const display = useSettingsStore((store) => store.settings?.displaySetting);
  const enterSends = display?.sendOnEnter ?? true;
  const hint = enterSends ? t("chat.send_hint_enter") : t("chat.send_hint_newline");
  const editor = React.useRef<HTMLTextAreaElement>(null);
  const [failure, report] = React.useState<string | null>(null);
  const [sending, markSending] = React.useState(false);
  const [transferring, markTransfer] = React.useState(false);
  const busy = sending || transferring;
  const editable = ready && !disabled;
  const shortcuts = editable && !busy;
  const tools = shortcuts && !isGenerating;
  const stopping = editable && !!isGenerating && !!onStop;
  const blocked = !shortcuts || (isGenerating ? !onStop : !attachments.length && !value.trim());
  const drop = useFileDrop(tools, upload);

  async function run(operation: () => Promise<void> | void, transfer: boolean) {
    const update = transfer ? markTransfer : markSending;
    update(true);
    report(null);
    try {
      await operation();
    } catch (cause) {
      report(
        cause instanceof Error
          ? cause.message
          : transfer
            ? t("chat.upload_failed")
            : t("chat.send_failed"),
      );
    } finally {
      update(false);
    }
  }

  function submit() {
    if (!blocked) void run(stopping ? onStop! : onSend, false);
  }

  async function upload(selection: FileList | globalThis.File[] | null) {
    if (!ready || !selection?.length) return;
    const batch = await Promise.all(Array.from(selection, prepareAttachment));
    const accepted = batch.filter((file) => file !== null);
    const count = batch.length - accepted.length;
    if (count) toast.warning(t("chat.unsupported_file_skipped", { count }));
    if (!accepted.length) return;

    const body = new FormData();
    for (const file of accepted) body.append("files", file, file.name);
    await run(async () => {
      const { files } = await api.postMultipart<UploadFilesResponseDto>("files/upload", body);
      props.onAddParts(files.map(uploadedPart));
    }, true);
  }

  async function remove(index: number, part: UIMessagePart) {
    if (!editable || sending || isGenerating) return;
    const id = part.metadata?.fileId;
    if (typeof id === "number" && (shouldDeleteFileOnRemove?.(part) ?? true)) {
      try {
        await api.delete<{ status: string }>("files/" + id);
      } catch (cause) {
        report(cause instanceof Error ? cause.message : t("chat.delete_attachment_failed"));
        return;
      }
    }
    await onRemovePart(index, part);
  }

  function paste(event: React.ClipboardEvent<HTMLTextAreaElement>) {
    if (!tools) return;
    const data = event.clipboardData;
    if (display?.pasteLongTextAsFile) {
      const text = data.getData("text/plain");
      if (text.length > (display.pasteLongTextThreshold ?? 1000)) {
        event.preventDefault();
        const attachment = new globalThis.File([text], "pasted_text.txt", {
          type: "text/plain",
        });
        toast.info(t("chat.long_text_as_file"));
        void upload([attachment]);
        return;
      }
    }
    const pasted: globalThis.File[] = [];
    for (const entry of Array.from(data.items)) {
      const file = entry.kind === "file" && entry.getAsFile();
      if (file) pasted.push(file);
    }
    if (pasted.length) {
      event.preventDefault();
      void upload(pasted);
    }
  }

  function select(text: string, suggestion = false) {
    if (!shortcuts || !text) return;
    if (suggestion) onSuggestionClick?.(text);
    else onValueChange(value + (value && !value.endsWith("\n") ? "\n" : "") + text);
    if (failure) report(null);
    editor.current?.focus();
  }

  function attachment(part: UIMessagePart, index: number) {
    const Icon = part.type === "video" ? Video : part.type === "audio" ? Mic : File;
    const label =
      part.type === "document"
        ? part.fileName
        : part.type === "image"
          ? t("chat.attachment_image")
          : part.type === "video"
            ? t("chat.attachment_video")
            : part.type === "audio"
              ? t("chat.attachment_audio")
              : t("chat.attachment_file");
    return (
      <div
        key={part.type + "-" + index}
        className="group inline-flex max-w-[220px] items-center gap-1 rounded-full border bg-background/80 px-2 py-1 text-xs"
      >
        {part.type === "image" ? (
          <AttachmentThumbnail url={part.url} />
        ) : (
          <Icon className="size-3.5" />
        )}
        <span className="truncate">{label}</span>
        <button
          type="button"
          onClick={() => remove(index, part)}
          className="rounded p-0.5 text-muted-foreground hover:bg-muted hover:text-foreground"
        >
          <X className="size-3" />
        </button>
      </div>
    );
  }

  const ActionIcon = busy ? LoaderCircle : isGenerating ? Square : ArrowUp;
  return (
    <div
      className={cn(
        "bg-background/95 backdrop-blur supports-backdrop-filter:bg-background/60",
        props.className,
      )}
    >
      <div className="mx-auto w-full max-w-3xl px-4 py-4">
        <div
          {...drop.handlers}
          className={cn(
            "relative flex flex-col gap-2 rounded-3xl border border-border/60 bg-muted/50 p-2.5 transition-colors focus-within:border-border",
            drop.highlight && "border-primary/40 bg-primary/5 ring-2 ring-primary/30",
          )}
        >
          {drop.highlight && (
            <div className="pointer-events-none absolute inset-0 z-20 flex items-center justify-center rounded-3xl border-2 border-dashed border-primary/50 bg-background/80 px-4 text-center text-sm font-medium text-primary">
              {t("chat.drop_to_upload")}
            </div>
          )}
          {props.isEditing && (
            <div className="flex items-center justify-between rounded-xl border border-primary/30 bg-primary/5 px-3 py-2 text-xs">
              <span className="text-primary">{t("chat.editing_tip")}</span>
              <Button
                disabled={busy}
                onClick={props.onCancelEdit}
                className="h-6 px-2 text-xs"
                size="sm"
                variant="ghost"
                type="button"
              >
                {t("chat.cancel_edit")}
              </Button>
            </div>
          )}
          {suggestions.length > 0 && (
            <div className="flex gap-2 overflow-x-auto rounded-lg px-1 py-1">
              {suggestions.map((text, index) => (
                <button
                  type="button"
                  key={text + "-" + index}
                  onClick={() => select(text, true)}
                  className={cn(
                    "shrink-0 rounded-lg border bg-background px-3 py-1 text-xs text-foreground transition-colors hover:bg-muted disabled:cursor-not-allowed disabled:opacity-50",
                  )}
                  disabled={!shortcuts}
                >
                  {text}
                </button>
              ))}
            </div>
          )}
          {attachments.length > 0 && (
            <div className="flex flex-wrap gap-2 px-2 pt-1">{attachments.map(attachment)}</div>
          )}
          <Textarea
            rows={2}
            className="min-h-[64px] max-h-[200px] resize-none border-0 bg-transparent dark:bg-transparent p-2 text-sm shadow-none focus-visible:ring-0"
            ref={editor}
            disabled={!editable}
            placeholder={ready ? t("chat.placeholder_ready") : t("chat.placeholder_not_ready")}
            value={value}
            onPaste={paste}
            onChange={(event) => {
              onValueChange(event.target.value);
              if (failure) report(null);
            }}
            onKeyDown={(event) => {
              if (
                event.key === "Enter" &&
                !event.nativeEvent.isComposing &&
                !isGenerating &&
                event.shiftKey !== enterSends
              ) {
                event.preventDefault();
                submit();
              }
            }}
          />
          <div className="flex items-center justify-between gap-2">
            <div className="flex min-w-0 flex-wrap items-center gap-0.5">
              <FileMenu
                enabled={tools}
                upload={upload}
                onExportConversation={props.onExportConversation}
              />
              <SearchPickerButton disabled={!tools} />
              <McpPickerButton disabled={!tools} />
              <ExtensionPickerButton
                disabled={!tools}
                conversation={props.conversation ?? null}
                draftKey={props.draftKey ?? null}
              />
              <MessageShortcuts enabled={shortcuts} insert={select} />
            </div>
            <div className="flex min-w-0 shrink-0 items-center gap-0.5 sm:gap-1">
              <ModelList className="max-w-[120px] sm:max-w-56" disabled={!tools} />
              <ReasoningPickerButton disabled={!tools} />
              <Button
                size="icon"
                disabled={blocked}
                onClick={submit}
                title={hint}
                aria-label={stopping ? "停止生成" : "发送消息"}
                className={cn(
                  "size-9 shrink-0 rounded-full",
                  isGenerating && !sending
                    ? "bg-destructive text-destructive-foreground hover:bg-destructive/90"
                    : "bg-primary text-primary-foreground hover:bg-primary/90",
                )}
              >
                <ActionIcon className={busy ? "size-4 animate-spin" : "size-4"} />
              </Button>
            </div>
          </div>
        </div>
        <p className="sr-only">{hint}</p>
        {failure ? (
          <p className="mt-1 text-center text-xs text-destructive">{failure}</p>
        ) : null}
      </div>
    </div>
  );
});
ChatInput.displayName = "ChatInput";
