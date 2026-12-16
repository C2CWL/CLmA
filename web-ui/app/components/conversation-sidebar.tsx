import * as React from "react";

import dayjs from "dayjs";
import type { TFunction } from "i18next";
import { toast } from "sonner";
import {
  Check,
  Folder,
  FolderInput,
  FolderPlus,
  Laptop,
  Languages,
  Moon,
  MoreHorizontal,
  MoveRight,
  Palette,
  ArrowUp,
  Pencil,
  Pin,
  PinOff,
  Plus,
  RefreshCw,
  LogOut,
  Sun,
  Trash2,
} from "lucide-react";
import { useTranslation } from "react-i18next";

import { InfiniteScrollArea } from "~/components/extended/infinite-scroll-area";
import { Badge } from "~/components/ui/badge";
import { Button } from "~/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "~/components/ui/dialog";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuSub,
  DropdownMenuSubContent,
  DropdownMenuSubTrigger,
  DropdownMenuTrigger,
} from "~/components/ui/dropdown-menu";
import { ScrollArea } from "~/components/ui/scroll-area";
import {
  Sidebar,
  SidebarContent,
  SidebarFooter,
  SidebarGroup,
  SidebarGroupLabel,
  SidebarHeader,
  SidebarMenu,
  SidebarMenuAction,
  SidebarMenuButton,
  SidebarMenuItem,
} from "~/components/ui/sidebar";
import { UIAvatar } from "~/components/ui/ui-avatar";
import { useTheme, type ColorTheme, type Theme } from "~/components/theme-provider";
import { ConversationSearchButton } from "~/components/conversation-search-button";
import { CustomThemeDialog } from "~/components/custom-theme-dialog";
import { getAssistantDisplayName } from "~/lib/display";
import { cn } from "~/lib/utils";
import { clearWebAuthToken } from "~/services/api";
import type {
  AssistantAvatar,
  AssistantProfile,
  AssistantTag,
  ConversationListDto,
  FolderDto,
} from "~/types";

export interface ConversationSidebarProps {
  conversations: ConversationListDto[];
  activeId: string | null;
  loading: boolean;
  error: string | null;
  hasMore: boolean;
  loadMore: () => void;
  userName: string;
  userAvatar?: AssistantAvatar | null;
  assistants: AssistantProfile[];
  assistantTags: AssistantTag[];
  currentAssistantId: string | null;
  onSelect: (id: string) => void;
  onAssistantChange: (assistantId: string) => Promise<void>;
  onPin?: (id: string) => Promise<void>;
  onRegenerateTitle?: (id: string) => Promise<void>;
  onMoveToAssistant?: (id: string, assistantId: string) => Promise<void>;
  onUpdateTitle?: (id: string, title: string) => Promise<void>;
  onDelete?: (id: string) => Promise<void>;
  onCreateConversation?: () => void;
  webAuthEnabled?: boolean;
  folders?: FolderDto[];
  selectedFolderId?: string | null;
  onSelectFolder?: (folderId: string | null) => void;
  onCreateFolder?: (name: string) => Promise<void>;
  onRenameFolder?: (id: string, name: string) => Promise<void>;
  onDeleteFolder?: (id: string) => Promise<void>;
  onMoveToFolder?: (conversationId: string, folderId: string | null) => Promise<void>;
}

type SidebarData = ConversationSidebarProps;
type Commands = Pick<
  SidebarData,
  | "onPin"
  | "onRegenerateTitle"
  | "onUpdateTitle"
  | "onMoveToAssistant"
  | "onMoveToFolder"
  | "onDelete"
>;
type EntryProps = Commands &
  Pick<SidebarData, "onSelect" | "assistants" | "folders"> & {
    chat: ConversationListDto;
    active: boolean;
  };

const HistoryEntry = React.memo(function HistoryEntry({
  chat,
  active,
  onSelect,
  assistants,
  folders = [],
  ...commands
}: EntryProps) {
  const { t } = useTranslation();
  const [open, display] = React.useState(false);
  const [busy, lock] = React.useState(false);
  const enabled = Object.values(commands).some(Boolean);
  const { onPin, onRegenerateTitle, onUpdateTitle, onMoveToAssistant, onMoveToFolder, onDelete } =
    commands;
  const { id, title, isPinned } = chat;
  const destinations = assistants.filter((a) => a.id !== chat.assistantId);

  function task(perform: () => Promise<void>, success: string, failure: string) {
    return async (event?: Event) => {
      event?.preventDefault();
      lock(true);
      try {
        await perform();
        display(false);
        if (success) toast.success(success);
      } catch (reason) {
        console.error("Conversation action failed", reason);
        toast.error(failure ?? t("conversation_sidebar.action_failed_retry"));
      } finally {
        lock(false);
      }
    };
  }
  function changeTitle(event: Event) {
    event.preventDefault();
    const value = window.prompt(t("conversation_sidebar.edit_title_prompt"), title)?.trim();
    if (value === undefined || !onUpdateTitle) return;
    if (!value) {
      toast.error(t("conversation_sidebar.title_empty"));
      return;
    }
    if (value !== title)
      void task(
        () => onUpdateTitle(id, value),
        t("conversation_sidebar.title_updated"),
        t("conversation_sidebar.title_update_failed"),
      )();
  }
  const PinIcon = isPinned ? PinOff : Pin;
  const actionLabel = t("conversation_sidebar.conversation_actions");
  const generating = t("conversation_sidebar.generating");
  const moveFailure = t("conversation_sidebar.move_conversation_failed");
  return (
    <SidebarMenuItem>
      <DropdownMenu open={open} onOpenChange={display}>
        <SidebarMenuButton
          isActive={active}
          onClick={() => onSelect(id)}
          onContextMenu={(event) => {
            if (enabled) {
              event.preventDefault();
              display(true);
            }
          }}
        >
          <span className="flex w-full items-center gap-2">
            <span className="flex-1 truncate">
              {title || t("conversation_sidebar.unnamed_conversation")}
            </span>
            {isPinned && <Pin className="size-3 text-primary" aria-hidden />}
            {chat.isGenerating && (
              <span
                className="inline-block size-2 rounded-full bg-emerald-500"
                aria-label={generating}
                title={generating}
              />
            )}
          </span>
        </SidebarMenuButton>
        {enabled && (
          <>
            <DropdownMenuTrigger asChild>
              <SidebarMenuAction
                showOnHover
                aria-label={actionLabel}
                title={actionLabel}
                disabled={busy}
                onClick={(e) => e.stopPropagation()}
              >
                <MoreHorizontal className="size-4" />
              </SidebarMenuAction>
            </DropdownMenuTrigger>
            <DropdownMenuContent side="right" align="start" className="w-48">
              {onPin && (
                <DropdownMenuItem
                  disabled={busy}
                  onSelect={task(
                    () => onPin(id),
                    isPinned
                      ? t("conversation_sidebar.unpin_success")
                      : t("conversation_sidebar.pin_success"),
                    isPinned
                      ? t("conversation_sidebar.unpin_failed")
                      : t("conversation_sidebar.pin_failed"),
                  )}
                >
                  <PinIcon className="size-4" />
                  <span>
                    {isPinned ? t("conversation_sidebar.unpin") : t("conversation_sidebar.pin")}
                  </span>
                </DropdownMenuItem>
              )}
              {onRegenerateTitle && (
                <DropdownMenuItem
                  disabled={busy}
                  onSelect={task(
                    () => onRegenerateTitle(id),
                    t("conversation_sidebar.regenerate_title_success"),
                    t("conversation_sidebar.regenerate_title_failed"),
                  )}
                >
                  <RefreshCw className="size-4" />
                  <span>{t("conversation_sidebar.regenerate_title")}</span>
                </DropdownMenuItem>
              )}
              {onUpdateTitle && (
                <DropdownMenuItem disabled={busy} onSelect={changeTitle}>
                  <Pencil className="size-4" />
                  <span>{t("conversation_sidebar.edit_title")}</span>
                </DropdownMenuItem>
              )}
              {onMoveToAssistant && (
                <DropdownMenuSub>
                  <DropdownMenuSubTrigger disabled={busy || !destinations.length}>
                    <MoveRight className="size-4" />
                    <span>{t("conversation_sidebar.move_to_assistant")}</span>
                  </DropdownMenuSubTrigger>
                  <DropdownMenuSubContent>
                    {!destinations.length && (
                      <DropdownMenuItem disabled>
                        {t("conversation_sidebar.no_available_assistants")}
                      </DropdownMenuItem>
                    )}
                    {destinations.map((a) => {
                      const assistant = getAssistantDisplayName(a.name);
                      return (
                        <DropdownMenuItem
                          key={a.id}
                          disabled={busy}
                          onSelect={task(
                            () => onMoveToAssistant(id, a.id),
                            t("conversation_sidebar.moved_to_assistant", { assistant }),
                            moveFailure,
                          )}
                        >
                          {assistant}
                        </DropdownMenuItem>
                      );
                    })}
                  </DropdownMenuSubContent>
                </DropdownMenuSub>
              )}
              {onMoveToFolder && (
                <DropdownMenuSub>
                  <DropdownMenuSubTrigger disabled={busy}>
                    <FolderInput className="size-4" />
                    <span>{t("conversation_sidebar.move_to_folder")}</span>
                  </DropdownMenuSubTrigger>
                  <DropdownMenuSubContent>
                    <DropdownMenuItem
                      disabled={busy || !chat.folderId}
                      onSelect={task(
                        () => onMoveToFolder(id, null),
                        t("conversation_sidebar.moved_to_folder_none"),
                        moveFailure,
                      )}
                    >
                      <span>{t("conversation_sidebar.remove_from_folder")}</span>
                    </DropdownMenuItem>
                    {folders.length > 0 && <DropdownMenuSeparator />}
                    {folders.map((f) => {
                      const here = f.id === chat.folderId;
                      return (
                        <DropdownMenuItem
                          key={f.id}
                          disabled={busy || here}
                          onSelect={task(
                            () => onMoveToFolder(id, f.id),
                            t("conversation_sidebar.moved_to_folder", { folder: f.name }),
                            moveFailure,
                          )}
                        >
                          <Folder className="size-4" />
                          <span className="truncate">{f.name}</span>
                          {here && <Check className="ml-auto size-4" />}
                        </DropdownMenuItem>
                      );
                    })}
                  </DropdownMenuSubContent>
                </DropdownMenuSub>
              )}
              {onDelete && (
                <>
                  <DropdownMenuSeparator />
                  <DropdownMenuItem
                    variant="destructive"
                    disabled={busy}
                    onSelect={(e) => {
                      e.preventDefault();
                      if (window.confirm(t("conversation_sidebar.delete_confirm")))
                        void task(
                          () => onDelete(id),
                          t("conversation_sidebar.delete_success"),
                          t("conversation_sidebar.delete_failed"),
                        )();
                    }}
                  >
                    <Trash2 className="size-4" />
                    <span>{t("conversation_sidebar.delete_conversation")}</span>
                  </DropdownMenuItem>
                </>
              )}
            </DropdownMenuContent>
          </>
        )}
      </DropdownMenu>
    </SidebarMenuItem>
  );
});

function FolderFilters({ data }: { data: SidebarData }) {
  const {
    folders = [],
    selectedFolderId: current = null,
    onSelectFolder: select,
    onCreateFolder: create,
    onRenameFolder: rename,
    onDeleteFolder: remove,
  } = data;
  const { t } = useTranslation();
  if (!select) return null;
  const style = (id: string | null) =>
    current === id
      ? "bg-primary text-primary-foreground"
      : "bg-muted text-muted-foreground hover:bg-muted/80";
  function report(operation: string, message: string) {
    return (reason: unknown) => {
      console.error(operation + " folder failed", reason);
      toast.error(message);
    };
  }
  const editable = Boolean(rename || remove);
  const addLabel = t("conversation_sidebar.folder_create");
  return (
    <div className="flex items-center gap-1.5 overflow-x-auto px-1 pb-1 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
      <button
        type="button"
        onClick={() => select(null)}
        className={cn(
          "inline-flex shrink-0 items-center gap-1 rounded-full px-3 py-1 text-xs font-medium transition",
          style(null),
        )}
      >
        {t("conversation_sidebar.folder_all")}
      </button>
      {folders.map(({ id, name }) => (
        <DropdownMenu key={id}>
          <div
            role="button"
            tabIndex={0}
            onClick={() => select(id)}
            onKeyDown={(e) => {
              if (!["Enter", " "].includes(e.key)) return;
              e.preventDefault();
              select(id);
            }}
            onContextMenu={(e) => {
              if (editable) e.preventDefault();
            }}
            className={cn(
              "inline-flex shrink-0 cursor-pointer items-center gap-1 rounded-full px-3 py-1 text-xs font-medium transition",
              style(id),
            )}
          >
            <Folder className="size-3" />
            <span className="max-w-[8rem] truncate">{name}</span>
            {editable && (
              <DropdownMenuTrigger asChild>
                <span
                  role="button"
                  tabIndex={-1}
                  aria-label={t("conversation_sidebar.folder_actions")}
                  onClick={(e) => e.stopPropagation()}
                  className="ml-0.5 inline-flex items-center opacity-70 hover:opacity-100"
                >
                  <MoreHorizontal className="size-3" />
                </span>
              </DropdownMenuTrigger>
            )}
          </div>
          <DropdownMenuContent side="bottom" align="start" className="w-40">
            {rename && (
              <DropdownMenuItem
                onSelect={() => {
                  const next = window
                    .prompt(t("conversation_sidebar.folder_rename_prompt"), name)
                    ?.trim();
                  if (next && next !== name)
                    void rename(id, next).catch(
                      report("Rename", t("conversation_sidebar.folder_rename_failed")),
                    );
                }}
              >
                <Pencil className="size-4" />
                <span>{t("conversation_sidebar.folder_rename")}</span>
              </DropdownMenuItem>
            )}
            {remove && (
              <DropdownMenuItem
                variant="destructive"
                onSelect={() => {
                  if (
                    window.confirm(
                      t("conversation_sidebar.folder_delete_confirm", { folder: name }),
                    )
                  )
                    void remove(id).catch(
                      report("Delete", t("conversation_sidebar.folder_delete_failed")),
                    );
                }}
              >
                <Trash2 className="size-4" />
                <span>{t("conversation_sidebar.folder_delete")}</span>
              </DropdownMenuItem>
            )}
          </DropdownMenuContent>
        </DropdownMenu>
      ))}
      {create && (
        <button
          type="button"
          onClick={() => {
            const name = window.prompt(t("conversation_sidebar.folder_name_prompt"))?.trim();
            if (name)
              void create(name).catch(
                report("Create", t("conversation_sidebar.folder_create_failed")),
              );
          }}
          aria-label={addLabel}
          title={addLabel}
          className="inline-flex shrink-0 items-center gap-1 rounded-full bg-muted px-2.5 py-1 text-xs font-medium text-muted-foreground transition hover:bg-muted/80"
        >
          <FolderPlus className="size-3.5" />
        </button>
      )}
    </div>
  );
}
function historyRows(chats: ConversationListDto[], t: TFunction) {
  const pinned: ConversationListDto[] = [];
  const dated: Array<{ day: string; caption: string; entries: ConversationListDto[] }> = [];
  const now = dayjs().startOf("day");
  function caption(date: dayjs.Dayjs) {
    if (now.isSame(date, "day")) return t("conversation_sidebar.today");
    if (now.subtract(1, "day").isSame(date, "day")) return t("conversation_sidebar.yesterday");
    return new Intl.DateTimeFormat(undefined, {
      day: "numeric",
      month: "short",
      year: date.year() === now.year() ? undefined : "numeric",
    }).format(date.toDate());
  }
  for (const chat of chats) {
    if (chat.isPinned) {
      pinned.push(chat);
      continue;
    }
    const date = dayjs(chat.updateAt).startOf("day");
    const day = date.format("YYYY-MM-DD");
    const last = dated.at(-1);
    if (last?.day === day) last.entries.push(chat);
    else dated.push({ day, caption: caption(date), entries: [chat] });
  }
  return { pinned, dated };
}

const scrollHost = () => document.getElementById("conversationScrollTarget");
function useHistory(data: SidebarData) {
  const { t, i18n } = useTranslation();
  const {
    conversations,
    loading,
    error,
    activeId,
    assistants,
    folders,
    onSelect,
    onPin,
    onRegenerateTitle,
    onUpdateTitle,
    onMoveToAssistant,
    onMoveToFolder,
    onDelete,
  } = data;
  const { pinned, dated } = React.useMemo(
    () => historyRows(conversations, t),
    [conversations, t, i18n.resolvedLanguage],
  );
  const [scrolled, showArrow] = React.useState(false);
  React.useEffect(() => {
    const host = scrollHost();
    if (!host) return;
    const measure = () => showArrow(host.scrollTop > 240);
    measure();
    host.addEventListener("scroll", measure, { passive: true });
    return () => host.removeEventListener("scroll", measure);
  }, [conversations.length]);
  const back = t("conversation_sidebar.back_to_top");
  const props = {
    assistants,
    folders,
    onSelect,
    onPin,
    onRegenerateTitle,
    onUpdateTitle,
    onMoveToAssistant,
    onMoveToFolder,
    onDelete,
  };
  const row = (chat: ConversationListDto) => (
    <HistoryEntry key={chat.id} chat={chat} active={chat.id === activeId} {...props} />
  );
  const rows: React.ReactNode[] = [];
  if (pinned.length) {
    rows.push(
      <SidebarMenuItem key="pinned_header">
        <div className="flex items-center gap-1.5 px-2 py-1.5 text-xs font-semibold text-primary">
          <Pin className="size-3" />
          {t("conversation_sidebar.pinned")}
        </div>
      </SidebarMenuItem>,
      ...pinned.map(row),
    );
  }
  for (const group of dated) {
    rows.push(
      <SidebarMenuItem key={"date_" + group.day}>
        <div className="px-2 py-1.5 text-xs font-semibold text-primary">{group.caption}</div>
      </SidebarMenuItem>,
      ...group.entries.map(row),
    );
  }
  const empty = !loading && !error && !conversations.length;
  return (
    <SidebarGroup className="flex min-h-0 flex-1 flex-col">
      <SidebarGroupLabel>{t("conversation_sidebar.conversations")}</SidebarGroupLabel>
      <FolderFilters data={data} />
      <InfiniteScrollArea
        dataLength={conversations.length}
        next={data.loadMore}
        hasMore={data.hasMore}
        scrollTargetId="conversationScrollTarget"
      >
        <SidebarMenu>
          {(loading || empty) && (
            <SidebarMenuItem>
              <div className="px-2 py-2 text-xs text-muted-foreground">
                {loading
                  ? t("conversation_sidebar.loading")
                  : t("conversation_sidebar.no_conversations")}
              </div>
            </SidebarMenuItem>
          )}
          {error && (
            <SidebarMenuItem>
              <div className="px-2 py-2 text-xs text-destructive">{error}</div>
            </SidebarMenuItem>
          )}
          {rows}
        </SidebarMenu>
      </InfiniteScrollArea>
      {scrolled && (
        <div className="pointer-events-none absolute right-0 bottom-4 left-0 flex justify-center">
          <Button
            type="button"
            variant="secondary"
            size="icon-sm"
            className="pointer-events-auto shadow-sm"
            aria-label={back}
            title={back}
            onClick={() => scrollHost()?.scrollTo({ top: 0, behavior: "smooth" })}
          >
            <ArrowUp className="size-4" />
          </Button>
        </div>
      )}
    </SidebarGroup>
  );
}

function useAssistantDialog(data: SidebarData) {
  const { assistants, assistantTags, currentAssistantId: chosen, onAssistantChange } = data;
  const { t } = useTranslation();
  const [visible, show] = React.useState(false);
  const [tags, filter] = React.useState(new Set<string>());
  const [waiting, pending] = React.useState<string | null>(null);
  const [failure, report] = React.useState<string | null>(null);
  const profile = assistants.find((a) => a.id === chosen) ?? assistants[0];
  const heading = t("conversation_sidebar.select_assistant");
  const matches = assistants.filter((a) => !tags.size || a.tags.some((id) => tags.has(id)));
  async function choose(id: string) {
    if (id !== chosen) {
      pending(id);
      report(null);
      try {
        await onAssistantChange(id);
      } catch (reason) {
        report(
          reason instanceof Error
            ? reason.message
            : t("conversation_sidebar.switch_assistant_failed"),
        );
        return;
      } finally {
        pending(null);
      }
    }
    show(false);
  }
  return (
    <Dialog
      open={visible}
      onOpenChange={(next) => {
        show(next);
        if (!next) report(null);
      }}
    >
      <DialogTrigger asChild>
        <Button
          variant="outline"
          className="w-full justify-start gap-2 text-foreground"
          type="button"
        >
          {profile && (
            <UIAvatar
              key={profile.id}
              size="sm"
              name={getAssistantDisplayName(profile.name)}
              avatar={profile.avatar}
            />
          )}
          <span className="truncate">
            {profile ? getAssistantDisplayName(profile.name) : heading}
          </span>
        </Button>
      </DialogTrigger>
      <DialogContent className="max-h-[80svh] max-w-xl overflow-hidden p-0">
        <DialogHeader className="border-b px-6 py-4">
          <DialogTitle>{heading}</DialogTitle>
        </DialogHeader>
        <div className="space-y-4 px-6 py-4">
          {assistantTags.length > 0 && (
            <div className="flex flex-wrap gap-2">
              {assistantTags.map(({ id, name }) => (
                <Button
                  key={id}
                  type="button"
                  size="sm"
                  variant={tags.has(id) ? "default" : "outline"}
                  onClick={() =>
                    filter((previous) => {
                      const next = new Set(previous);
                      if (!next.delete(id)) next.add(id);
                      return next;
                    })
                  }
                >
                  {name}
                </Button>
              ))}
            </div>
          )}
          {failure && (
            <div className="rounded-md border border-destructive/30 bg-destructive/10 px-3 py-2 text-xs text-destructive">
              {failure}
            </div>
          )}
          <ScrollArea className="h-[380px]">
            <div className="space-y-2">
              {matches.map(({ id, name, avatar }) => {
                const label = getAssistantDisplayName(name);
                return (
                  <button
                    key={id}
                    type="button"
                    className="flex w-full items-center gap-3 rounded-lg border px-3 py-2 text-left transition hover:bg-muted"
                    onClick={() => void choose(id)}
                    disabled={waiting !== null}
                  >
                    <UIAvatar size="sm" name={label} avatar={avatar} />
                    <span className="min-w-0 flex-1 truncate text-sm">{label}</span>
                    {waiting === id ? (
                      <Badge variant="secondary" className="text-xs">
                        {t("conversation_sidebar.switching")}
                      </Badge>
                    ) : (
                      id === chosen && (
                        <Badge variant="secondary" className="gap-1">
                          <Check className="size-3" />
                          {t("conversation_sidebar.current")}
                        </Badge>
                      )
                    )}
                  </button>
                );
              })}
              {!matches.length && (
                <div className="rounded-md border border-dashed px-3 py-8 text-center text-sm text-muted-foreground">
                  {t("conversation_sidebar.no_assistants_by_tag")}
                </div>
              )}
            </div>
          </ScrollArea>
        </div>
      </DialogContent>
    </Dialog>
  );
}
type Choice<K extends string> = { id: K; text: string; icon?: typeof Sun };
function Preference<K extends string>({
  width = "w-44",
  icon: Icon,
  title,
  label,
  options,
  value,
  choose,
  children,
}: React.PropsWithChildren<{
  width?: "w-40" | "w-44";
  icon: typeof Sun;
  title: string;
  label: string;
  options: Choice<K>[];
  value: K;
  choose: (id: K) => void;
}>) {
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button
          variant="outline"
          size="icon-sm"
          className="text-foreground"
          type="button"
          aria-label={label}
          title={label}
        >
          <Icon className="size-4" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent className={width} side="top" align="end">
        <DropdownMenuLabel>{title}</DropdownMenuLabel>
        {options.map(({ id, text, icon: Mark }) => (
          <DropdownMenuItem key={id} onClick={() => choose(id)}>
            {Mark && <Mark className="size-4" />}
            <span className="flex-1">{text}</span>
            <Check className={value === id ? "size-4" : "size-4 opacity-0"} />
          </DropdownMenuItem>
        ))}
        {children}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

function usePreferences(logout?: boolean) {
  const { t, i18n } = useTranslation();
  const [editor, edit] = React.useState(false);
  const { theme, colorTheme, setTheme, setColorTheme, customThemeCss, setCustomThemeCss } =
    useTheme();
  const languages = [
    { id: "zh-CN", text: "简体中文" },
    { id: "en-US", text: "English" },
  ];
  const language = languages[(i18n.resolvedLanguage ?? i18n.language).startsWith("zh") ? 0 : 1];
  const modes: Choice<Theme>[] = [
    { id: "light", text: t("conversation_sidebar.theme_light"), icon: Sun },
    { id: "dark", text: t("conversation_sidebar.theme_dark"), icon: Moon },
    { id: "system", text: t("conversation_sidebar.theme_system"), icon: Laptop },
  ];
  const colors: Choice<ColorTheme>[] = [
    { id: "default", text: t("conversation_sidebar.color_default") },
    { id: "claude", text: t("conversation_sidebar.color_claude") },
    { id: "t3-chat", text: t("conversation_sidebar.color_t3_chat") },
    { id: "mono", text: t("conversation_sidebar.color_mono") },
    { id: "bubblegum", text: t("conversation_sidebar.color_bubblegum") },
    { id: "custom", text: t("conversation_sidebar.color_custom") },
  ];
  const mode = modes.find((m) => m.id === theme) ?? modes[2];
  const color = colors.find((c) => c.id === colorTheme) ?? colors[0];
  return (
    <>
      <CustomThemeDialog
        open={editor}
        onOpenChange={edit}
        initialCss={customThemeCss}
        onSave={(css) => {
          setCustomThemeCss(css);
          setColorTheme("custom");
          toast.success(t("conversation_sidebar.custom_theme_saved"));
        }}
      />
      <div className="flex items-center gap-2">
        {logout && (
          <Button
            variant="outline"
            size="icon-sm"
            className="text-foreground"
            type="button"
            onClick={() => {
              clearWebAuthToken();
              toast.success("Web session cleared");
              window.location.reload();
            }}
            aria-label="Clear web session"
            title="Clear web session"
          >
            <LogOut className="size-4" />
          </Button>
        )}
        <Preference
          width="w-40"
          icon={Languages}
          title="Language"
          label={"Language: " + language.text}
          options={languages}
          value={language.id}
          choose={(id) => void i18n.changeLanguage(id)}
        />
        <Preference
          icon={mode.icon ?? Laptop}
          title={t("conversation_sidebar.theme_mode")}
          label={t("conversation_sidebar.theme_mode_label", { label: mode.text })}
          options={modes}
          value={theme}
          choose={setTheme}
        />
        <Preference
          icon={Palette}
          title={t("conversation_sidebar.theme_color")}
          label={t("conversation_sidebar.theme_color_label", { label: color.text })}
          options={colors}
          value={colorTheme}
          choose={setColorTheme}
        >
          <DropdownMenuSeparator />
          <DropdownMenuItem onClick={() => edit(true)}>
            <span className="flex-1">{t("conversation_sidebar.edit_custom_css")}</span>
          </DropdownMenuItem>
        </Preference>
        <a
          href="https://rikka-ai.com"
          target="_blank"
          rel="noopener noreferrer"
          className="ml-auto text-xs font-normal text-foreground/80 hover:text-foreground transition-colors"
        >
          RikkaHub
        </a>
      </div>
    </>
  );
}

export const ConversationSidebar = React.memo(function ConversationSidebar(
  data: ConversationSidebarProps,
) {
  const { t } = useTranslation();
  const history = useHistory(data);
  const assistantDialog = useAssistantDialog(data);
  const preferences = usePreferences(data.webAuthEnabled);
  return (
    <Sidebar collapsible="offcanvas" variant="sidebar">
      <SidebarHeader>
        <div className="flex items-center gap-3 rounded-lg px-2.5 py-2.5">
          <UIAvatar
            size="default"
            name={data.userName}
            avatar={data.userAvatar}
            className="ring-1 ring-sidebar-border/70"
          />
          <div className="min-w-0 flex-1">
            <div className="truncate text-sm font-medium leading-none">{data.userName}</div>
            <div className="mt-1 truncate text-xs text-muted-foreground">
              {t("conversation_sidebar.welcome_back")}
            </div>
          </div>
        </div>
      </SidebarHeader>
      <SidebarContent className="min-h-0">
        <SidebarGroup>
          <div className="space-y-1">
            <Button
              variant="ghost"
              size="sm"
              className="w-full justify-start"
              onClick={data.onCreateConversation}
            >
              <Plus className="size-4" />
              {t("conversation_sidebar.new_conversation")}
            </Button>
            <ConversationSearchButton onSelect={data.onSelect} />
          </div>
        </SidebarGroup>
        {history}
      </SidebarContent>
      <SidebarFooter>
        {assistantDialog}
        {preferences}
      </SidebarFooter>
    </Sidebar>
  );
});
