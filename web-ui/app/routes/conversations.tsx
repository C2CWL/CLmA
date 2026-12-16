import * as React from "react";

import { useNavigate, useParams } from "react-router";

import {
  ConversationQuickJump,
  getConversationMessageAnchorId,
} from "~/components/conversation-quick-jump";
import { ConversationSidebar } from "~/components/conversation-sidebar";
import {
  Conversation,
  ConversationContent,
  ConversationEmptyState,
  ConversationScrollButton,
} from "~/components/extended/conversation";
import { ChatInput } from "~/components/input/chat-input";
import { ChatMessage } from "~/components/message/chat-message";
import { Drawer, DrawerContent } from "~/components/ui/drawer";
import { ResizableHandle, ResizablePanel, ResizablePanelGroup } from "~/components/ui/resizable";
import { TypingIndicator } from "~/components/ui/typing-indicator";
import { SidebarInset, SidebarProvider, SidebarTrigger } from "~/components/ui/sidebar";
import { useIsMobile } from "~/hooks/use-mobile";
import { toConversationSummaryUpdate, useConversationList } from "~/hooks/use-conversation-list";
import { useCurrentAssistant } from "~/hooks/use-current-assistant";
import { useFolders } from "~/hooks/use-folders";
import { useCurrentModel } from "~/hooks/use-current-model";
import { getAssistantDisplayName, getModelDisplayName } from "~/lib/display";
import { convertConversationToMarkdown, downloadMarkdown } from "~/lib/export-markdown";
import { cn } from "~/lib/utils";
import api, { sse } from "~/services/api";
import { useChatInputStore, useAppStore } from "~/stores";
import { WorkbenchHost } from "~/components/workbench/workbench-host";
import {
  useWorkbench,
  useWorkbenchController,
  WorkbenchProvider,
} from "~/components/workbench/workbench-context";
import {
  type ConversationDto,
  type MessageNodeDto,
  type MessageDto,
  type ConversationNodeUpdateEventDto,
  type ConversationErrorEventDto,
  type ConversationSnapshotEventDto,
  type ProviderModel,
  type Settings,
  type UIMessagePart,
} from "~/types";
import { MessageSquare } from "lucide-react";
import Logo from "~/components/logo";
import type { PanelImperativeHandle } from "react-resizable-panels";
import { useTranslation } from "react-i18next";
import { toast } from "sonner";
import { toWebInputParts, type WebInputPart } from "~/lib/message-input";
import { v4 as uuidv4 } from "uuid";
import i18n from "~/i18n";

type IndexState = ReturnType<typeof useConversationList>;
type StreamPayload =
  | ConversationNodeUpdateEventDto
  | ConversationSnapshotEventDto
  | ConversationErrorEventDto;
type Status = { status: string };
const blank = {
  record: null as ConversationDto | null,
  loading: false,
  error: null as string | null,
};

function mergeNode(record: ConversationDto, patch: ConversationNodeUpdateEventDto) {
  if (patch.conversationId !== record.id) return record;
  const found = record.messages.findIndex(({ id }) => id === patch.nodeId);
  const position = found === -1 ? patch.nodeIndex : found;
  if (!(position >= 0 && position <= record.messages.length)) return record;
  const messages = record.messages.slice();
  messages[position] = patch.node;
  return { ...record, messages, updateAt: patch.updateAt, isGenerating: patch.isGenerating };
}

function useThread({ activeId, updateConversationSummary: publish }: IndexState) {
  const { t } = useTranslation("page");
  const [state, write] = React.useState(blank);
  const reset = React.useCallback(() => write(blank), []);
  React.useEffect(() => {
    if (!activeId) return reset();
    const controller = new AbortController();
    const { signal } = controller;
    const path = "conversations/" + activeId;
    const summarize = (record: ConversationDto) => publish(toConversationSummaryUpdate(record));
    write((old) => ({ ...old, loading: true, error: null }));
    async function load() {
      try {
        const record = await api.get<ConversationDto>(path);
        if (signal.aborted) return;
        write((old) => ({ ...old, record }));
        summarize(record);
      } catch (reason) {
        if (!signal.aborted)
          write({
            ...blank,
            error: (reason as Error).message || t("conversations.errors.load_detail_failed"),
          });
      } finally {
        if (!signal.aborted) write((old) => ({ ...old, loading: false }));
      }
    }
    void load();
    void sse<StreamPayload>(
      path + "/stream",
      {
        onError(reason) {
          if (!signal.aborted) console.error("Conversation detail SSE error:", reason);
        },
        onMessage({ data, event }) {
          if (signal.aborted || data.type !== event) return;
          switch (data.type) {
            case "error":
              toast.error(data.message);
              break;
            case "snapshot":
              useAppStore.getState().setClockOffset(data.serverTime);
              write({ ...blank, record: data.conversation });
              summarize(data.conversation);
              break;
            case "node_update":
              useAppStore.getState().setClockOffset(data.serverTime);
              write(({ record }) => {
                if (!record) return blank;
                const next = mergeNode(record, data);
                if (next.isGenerating !== record.isGenerating) summarize(next);
                return { ...blank, record: next };
              });
          }
        },
      },
      { signal },
    );
    return () => controller.abort();
  }, [activeId, publish, reset, t]);
  return { ...state, reset };
}

const sourceFlag = "__from_message_attachment";
const sourcePosition = "__from_message_source_index";
const isUpload = (part: UIMessagePart) =>
  ["audio", "document", "image", "video"].includes(part.type);
const canDiscard = (part: UIMessagePart) => part.metadata?.[sourceFlag] !== true;
interface EditingSession {
  id: string;
  original: UIMessagePart[];
  cursor: number | null;
}

function prepareEdit({ id, parts: original }: MessageDto) {
  let text = "";
  let cursor: number | null = null;
  const files: UIMessagePart[] = [];
  for (const [index, part] of original.entries()) {
    if (part.type === "text") {
      cursor = index;
      text = part.text;
    } else if (isUpload(part)) {
      files.push({
        ...part,
        metadata: { ...part.metadata, [sourceFlag]: true, [sourcePosition]: index },
      });
    }
  }
  return files.length || text.trim() ? { text, files, session: { id, original, cursor } } : null;
}

function buildEditedParts(session: EditingSession, draftParts: UIMessagePart[]): WebInputPart[] {
  const textPart = draftParts.find((p) => p.type === "text");
  const editedText = textPart?.text ?? "";
  const appendedAttachments: WebInputPart[] = [];
  const retained = new Set<number>();
  for (const part of draftParts.filter(isUpload)) {
    if (canDiscard(part)) {
      appendedAttachments.push(...toWebInputParts([part]));
    } else {
      const position = part.metadata?.[sourcePosition];
      if (typeof position === "number") retained.add(position);
    }
  }
  const preservedParts: WebInputPart[] = [];
  for (const [index, part] of session.original.entries()) {
    if (index === session.cursor) {
      preservedParts.push({ type: "text", text: editedText });
      continue;
    }
    if (isUpload(part)) {
      if (retained.has(index)) {
        preservedParts.push({ type: "retained_attachment", index });
      }
      continue;
    }
    if (part.type === "text") preservedParts.push({ type: "text", text: part.text });
  }
  if (session.cursor === null && textPart?.text.trim()) {
    return [{ type: "text", text: textPart.text }, ...preservedParts, ...appendedAttachments];
  }
  return preservedParts.concat(appendedAttachments);
}

const newKey = () => "home-" + uuidv4();
const noFiles: UIMessagePart[] = [];
const noHints: string[] = [];

function useComposer({ activeId, refreshList }: IndexState, home: boolean, inject: boolean) {
  const navigate = useNavigate();
  const [key, rekey] = React.useState(newKey);
  const [edit, start] = React.useState<EditingSession | null>(null);
  React.useEffect(() => start(null), [activeId]);
  const draftKey = activeId ?? (home ? key : null);
  const draft = useChatInputStore((s) => (draftKey ? s.drafts[draftKey] : undefined));
  const actions = React.useMemo(() => {
    const store = useChatInputStore.getState;
    function onValueChange(value: string) {
      if (draftKey) store().setText(draftKey, value);
    }
    function cancel() {
      start(null);
      if (draftKey) store().clearDraft(draftKey);
    }
    return {
      onEdit(message: MessageDto) {
        if (!activeId || !["USER", "ASSISTANT"].includes(message.role)) return;
        const prepared = prepareEdit(message);
        if (!prepared || !draftKey) return;
        start(prepared.session);
        store().clearDraft(draftKey);
        onValueChange(prepared.text);
        store().addParts(draftKey, prepared.files);
      },
      resetHome: () => rekey(newKey()),
      input: {
        onValueChange,
        onAddParts(files: UIMessagePart[]) {
          if (draftKey && files.length) store().addParts(draftKey, files);
        },
        onRemovePart(index: number) {
          if (draftKey) store().removePartAt(draftKey, index);
        },
        onSuggestionClick(text: string) {
          if (edit) start(null);
          onValueChange(text);
        },
        onCancelEdit: edit ? cancel : undefined,
        async onSend() {
          if (!draftKey || (edit && !activeId)) return;
          const parts = store().getSubmitParts(draftKey);
          if (!parts.length) return;
          if (edit) {
            const nextParts = buildEditedParts(edit, parts);
            await api.post<Status>(
              `conversations/${activeId}/messages/${edit.id}/edit`,
              { parts: nextParts },
            );
            cancel();
            return;
          }
          if (activeId) {
            await api.post<{ status: string }>(`conversations/${activeId}/messages`, { parts: toWebInputParts(parts) });
            store().clearDraft(draftKey);
            return;
          }
          const id = uuidv4();
          rekey(newKey());
          const { modeInjectionIds, lorebookIds } = store().getPromptInjectionIds(draftKey);
          await api.post<Status>("conversations/" + id + "/messages", {
            parts: toWebInputParts(parts),
            ...(inject ? { modeInjectionIds, lorebookIds } : {}),
          });
          store().clearDraft(draftKey);
          navigate("/c/" + id);
          refreshList();
        },
      },
    };
  }, [activeId, draftKey, edit, inject, navigate, refreshList]);
  return {
    ...actions,
    input: {
      ...actions.input,
      value: draft?.text ?? "",
      attachments: draft?.parts ?? noFiles,
      draftKey,
      ready: draftKey !== null,
      isEditing: !!edit,
      shouldDeleteFileOnRemove: canDiscard,
    },
  };
}

function preview(
  parts: UIMessagePart[],
  t: (key: string, options?: Record<string, unknown>) => string,
) {
  const clip = (value: string, limit = 48) =>
    value.length > limit ? value.substring(0, limit) + "..." : value;
  const compact = (value: string) => clip(value.trim().replace(/\s+/g, " "));
  for (const part of parts) {
    if (part.type === "text" && part.text.trim()) return compact(part.text);
  }
  const first = parts.find(Boolean);
  switch (first?.type) {
    case "image":
      return t("conversations.preview.image");
    case "audio":
      return t("conversations.preview.audio");
    case "video":
      return t("conversations.preview.video");
    case "reasoning":
      return compact(first.reasoning) || t("conversations.preview.thinking");
    case "document": {
      const name = clip(first.fileName.trim(), 32);
      return name
        ? t("conversations.preview.document_with_name", { name })
        : t("conversations.preview.document");
    }
    case "tool": {
      const name = clip(first.toolName.trim(), 32);
      return name
        ? t("conversations.preview.tool_with_name", { name })
        : t("conversations.preview.tool_call");
    }
    default:
      return t("conversations.preview.empty_message");
  }
}
function useMessageCommands({ activeId, setActiveId, refreshList }: IndexState) {
  const navigate = useNavigate();
  return React.useMemo(() => {
    const base = "conversations/" + activeId + "/";
    return {
      async stop() {
        if (activeId) await api.post<Status>(base + "stop");
      },
      events: {
        async onDelete(messageId: string) {
          if (activeId) await api.delete<Status>(base + "messages/" + messageId);
        },
        async onRegenerate(messageId: string) {
          if (activeId) await api.post<Status>(base + "regenerate", { messageId });
        },
        async onSelectBranch(nodeId: string, selectIndex: number) {
          if (activeId)
            await api.post<Status>(base + "nodes/" + nodeId + "/select", { selectIndex });
        },
        async onFork(messageId: string) {
          if (!activeId) return;
          const { conversationId } = await api.post<{ conversationId: string }>(base + "fork", {
            messageId,
          });
          setActiveId(conversationId);
          navigate("/c/" + conversationId);
          refreshList();
        },
      },
    };
  }, [activeId, setActiveId, refreshList, navigate]);
}

type FeedProps = typeof blank & {
  activeId: string | null;
  settings: Settings | null;
  events: ReturnType<typeof useMessageCommands>["events"];
  onEdit: (message: MessageDto) => void;
};

const Feed = React.memo(function Feed({
  record,
  activeId,
  loading,
  error,
  settings,
  events,
  onEdit,
}: FeedProps) {
  const { t } = useTranslation("page");
  const models = React.useMemo(() => {
    const result = new Map<string, ProviderModel>();
    for (const { models } of settings?.providers ?? []) {
      for (const entry of models) if (!result.has(entry.id)) result.set(entry.id, entry);
    }
    return result;
  }, [settings]);
  const author = record?.assistantId
    ? (settings?.assistants.find((a) => a.id === record.assistantId) ?? null)
    : null;
  const ready = !!activeId && !loading && !error;
  const rows = ready
    ? (record?.messages.map((node: MessageNodeDto) => ({
        node,
        message: node.messages[node.selectIndex] ?? node.messages[0],
      })) ?? [])
    : [];
  const icon = <MessageSquare className="size-10" />;
  function content() {
    if (!activeId)
      return (
        <ConversationEmptyState
          icon={icon}
          title={t("conversations.empty_state.select_title")}
          description={t("conversations.empty_state.select_description")}
        />
      );
    if (!ready)
      return (
        <>
          {loading && (
            <ConversationEmptyState
              title={t("conversations.empty_state.loading_title")}
              description={t("conversations.empty_state.loading_description")}
            />
          )}
          {error && (
            <ConversationEmptyState
              title={t("conversations.empty_state.error_title")}
              description={error}
            />
          )}
        </>
      );
    return (
      <>
        {!rows.length && (
          <ConversationEmptyState
            icon={icon}
            title={t("conversations.empty_state.no_message_title")}
            description={t("conversations.empty_state.no_message_description")}
          />
        )}
        {rows.map(({ node, message }, position) => {
          const last = position + 1 === rows.length;
          const model = message.modelId ? (models.get(message.modelId) ?? null) : null;
          return (
            <div
              key={message.id}
              id={getConversationMessageAnchorId(message.id)}
              className="scroll-mt-24"
            >
              <ChatMessage
                node={node}
                message={message}
                loading={!!record?.isGenerating && last}
                isLastMessage={last}
                assistant={author}
                model={model}
                onEdit={onEdit}
                {...events}
              />
            </div>
          );
        })}
        {record?.isGenerating && (
          <div className="flex items-start py-2">
            <TypingIndicator className="px-1 py-2" />
          </div>
        )}
      </>
    );
  }
  return (
    <Conversation className="flex-1 min-h-0">
      <ConversationContent className={cn("mx-auto w-full max-w-3xl gap-4 px-4 py-6")}>
        {content()}
      </ConversationContent>
      {rows.length > 1 && (
        <ConversationQuickJump
          items={rows.map(({ message: { id, role, parts } }) => ({
            id,
            role,
            preview: preview(parts, t),
          }))}
        />
      )}
      <ConversationScrollButton />
    </Conversation>
  );
});

function useNavigationActions(
  { activeId, setActiveId, refreshList }: IndexState,
  route: string | undefined,
  {
    createFolder,
    renameFolder,
    deleteFolder,
    moveConversationToFolder,
    setSelectedFolderId,
  }: ReturnType<typeof useFolders>,
  reset: () => void,
  resetHome: () => void,
) {
  const navigate = useNavigate();
  const { closePanel } = useWorkbench();
  return React.useMemo(() => {
    function leave(fresh: boolean) {
      setActiveId(null);
      reset();
      if (fresh) resetHome();
    }
    function removed(id: string) {
      if (id === activeId) {
        leave(true);
        if (route === id) navigate("/", { replace: true });
      }
      refreshList();
    }
    function path(id: string) {
      return "conversations/" + id;
    }
    async function update(id: string, action: string, body?: unknown) {
      await api.post<Status>(path(id) + "/" + action, body);
      refreshList();
    }
    return {
      onSelect(id: string) {
        setActiveId(id);
        if (id !== route) navigate("/c/" + id);
      },
      onCreateConversation() {
        closePanel();
        leave(true);
        if (route) navigate("/");
      },
      async onAssistantChange(assistantId: string) {
        await api.post<Status>("settings/assistant", { assistantId });
        leave(false);
        if (route) navigate("/", { replace: true });
        refreshList();
      },
      onPin: (id: string) => update(id, "pin"),
      onRegenerateTitle: (id: string) => update(id, "regenerate-title"),
      onUpdateTitle: (id: string, title: string) => update(id, "title", { title }),
      async onMoveToAssistant(id: string, assistantId: string) {
        await api.post<Status>(path(id) + "/move", { assistantId });
        removed(id);
      },
      async onDelete(id: string) {
        await api.delete<Record<string, never>>(path(id), {
          parseJson: (raw) => (raw ? JSON.parse(raw) : {}),
        });
        removed(id);
      },
      onSelectFolder: setSelectedFolderId,
      async onCreateFolder(name: string) {
        await createFolder(name);
      },
      onRenameFolder: renameFolder,
      async onDeleteFolder(id: string) {
        await deleteFolder(id);
        refreshList();
      },
      async onMoveToFolder(id: string, folderId: string | null) {
        await moveConversationToFolder(id, folderId);
        refreshList();
      },
    };
  }, [
    activeId,
    route,
    setActiveId,
    refreshList,
    reset,
    resetHome,
    navigate,
    closePanel,
    createFolder,
    renameFolder,
    deleteFolder,
    moveConversationToFolder,
    setSelectedFolderId,
  ]);
}

function Workspace({ children }: React.PropsWithChildren) {
  const mobile = useIsMobile();
  const { panel, closePanel } = useWorkbench();
  const visible = !!panel;
  const side = React.useRef<PanelImperativeHandle | null>(null);
  React.useEffect(() => {
    if (!mobile) side.current?.[visible ? "expand" : "collapse"]();
  }, [mobile, visible]);
  const host = panel ? (
    <WorkbenchHost panel={panel} onClose={closePanel} className="border-l-0" />
  ) : null;
  if (mobile)
    return (
      <>
        {children}
        {panel && (
          <Drawer
            open={visible}
            onOpenChange={(open) => {
              if (!open) closePanel();
            }}
            direction="bottom"
          >
            <DrawerContent className="h-[85vh] max-h-[85vh]">{host}</DrawerContent>
          </Drawer>
        )}
      </>
    );
  return (
    <ResizablePanelGroup orientation="horizontal" className="min-h-0 flex-1">
      <ResizablePanel
        defaultSize={visible ? 64 : 100}
        minSize={40}
        className="flex min-h-0 flex-col"
      >
        {children}
      </ResizablePanel>
      <ResizableHandle withHandle className={cn(!visible && "pointer-events-none opacity-0")} />
      <ResizablePanel
        defaultSize={visible ? 36 : 0}
        minSize={24}
        collapsible
        collapsedSize={0}
        panelRef={side}
        className="flex min-h-0 flex-col"
      >
        {host}
      </ResizablePanel>
    </ResizablePanelGroup>
  );
}

function ChatRoom() {
  const { t } = useTranslation("page");
  const { id: routeId } = useParams();
  const { settings, assistants, currentAssistantId, currentAssistant } = useCurrentAssistant();
  const { currentModel, currentProvider } = useCurrentModel();
  const directory = useFolders(currentAssistantId);
  const index = useConversationList({
    currentAssistantId,
    routeId,
    autoSelectFirst: !!routeId,
    folderId: directory.selectedFolderId,
  });
  const { activeId, conversations, loading, error, hasMore, loadMore } = index;
  const thread = useThread(index);
  const composer = useComposer(
    index,
    !routeId,
    currentAssistant?.allowConversationPromptInjection === true,
  );
  const navigation = useNavigationActions(
    index,
    routeId,
    directory,
    thread.reset,
    composer.resetHome,
  );
  const commands = useMessageCommands(index);
  const selected = conversations.find((c) => c.id === activeId);
  const title = selected?.title;
  React.useEffect(() => {
    const base = t("conversations.meta.title");
    document.title = title ? title + " - " + base : base;
    return () => {
      document.title = base;
    };
  }, [title, t]);
  const welcome = !activeId && !routeId;
  const { record } = thread;
  const disabled = thread.loading || !!thread.error;
  const hints = record?.chatSuggestions;
  const display = settings?.displaySetting;
  function save(includeReasoning: boolean) {
    if (record)
      downloadMarkdown(
        convertConversationToMarkdown(record, includeReasoning),
        (record.title || "conversation") + ".md",
      );
  }
  return (
    <SidebarProvider defaultOpen className="h-svh overflow-hidden">
      <ConversationSidebar
        {...navigation}
        {...{
          activeId,
          conversations,
          loading,
          error,
          hasMore,
          loadMore,
          assistants,
          currentAssistantId,
        }}
        userName={display?.userNickname?.trim() || t("conversations.user.default_name")}
        userAvatar={display?.userAvatar}
        assistantTags={settings?.assistantTags ?? []}
        webAuthEnabled={settings != null}
        folders={directory.folders}
        selectedFolderId={directory.selectedFolderId}
      />
      <SidebarInset className="flex min-h-svh flex-col overflow-hidden">
        <div className="flex items-center gap-2 border-b px-4 py-3">
          <SidebarTrigger />
          <div className="min-w-0 flex-1">
            <div className="truncate text-sm text-muted-foreground">
              {selected ? selected.title : t("conversations.header.select_conversation")}
            </div>
            {currentModel && currentProvider ? (
              <div className="truncate text-xs text-muted-foreground/80">
                {getAssistantDisplayName(currentAssistant?.name) +
                  " / " +
                  getModelDisplayName(currentModel.displayName, currentModel.modelId) +
                  " (" +
                  currentProvider.name +
                  ")"}
              </div>
            ) : null}
          </div>
        </div>
        <Workspace>
          <div
            className={cn(
              "flex flex-1 flex-col min-h-0 overflow-hidden",
              welcome && "justify-center",
            )}
          >
            {!welcome && (
              <div className="relative flex min-h-0 flex-1">
                <Feed
                  record={record}
                  loading={thread.loading}
                  error={thread.error}
                  activeId={activeId}
                  settings={settings}
                  events={commands.events}
                  onEdit={composer.onEdit}
                />
              </div>
            )}
            <div>
              {welcome && (
                <div className="mb-4 text-center">
                  <div className="mb-3 flex justify-center">
                    <div className="[&>svg]:size-16">
                      <Logo className="size-16 text-primary" />
                    </div>
                  </div>
                  <p className="text-lg text-muted-foreground">
                    {t("conversations.welcome_prompt")}
                  </p>
                </div>
              )}
              <ChatInput
                {...composer.input}
                conversation={record}
                isGenerating={record?.isGenerating ?? false}
                disabled={disabled}
                suggestions={activeId && !disabled && hints?.length ? hints : noHints}
                onStop={activeId ? commands.stop : undefined}
                onExportConversation={record?.messages.length ? save : undefined}
              />
            </div>
          </div>
        </Workspace>
      </SidebarInset>
    </SidebarProvider>
  );
}

export function meta() {
  const title = i18n.t("page:conversations.meta.title");
  const content = i18n.t("page:conversations.meta.description");
  return [{ title }, { name: "description", content }];
}
export default function ConversationsPage() {
  const controller = useWorkbenchController();
  return (
    <WorkbenchProvider value={controller}>
      <ChatRoom />
    </WorkbenchProvider>
  );
}
