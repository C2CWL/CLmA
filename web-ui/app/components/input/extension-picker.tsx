import * as React from "react";

import { useMutation } from "@tanstack/react-query";
import { LoaderCircle, PackageIcon } from "lucide-react";
import { useTranslation } from "react-i18next";

import { useCurrentAssistant } from "~/hooks/use-current-assistant";
import { usePickerPopover } from "~/hooks/use-picker-popover";
import { getDisplayName } from "~/lib/display";
import { extractErrorMessage } from "~/lib/error";
import { safeStringArray } from "~/lib/type-guards";
import { cn } from "~/lib/utils";
import api from "~/services/api";
import { useChatInputStore } from "~/stores";
import type { ConversationDto, LorebookProfile, ModeInjectionProfile, QuickMessage } from "~/types";
import { Button } from "~/components/ui/button";
import { Checkbox } from "~/components/ui/checkbox";
import {
  Popover,
  PopoverContent,
  PopoverTitle,
  PopoverTrigger,
} from "~/components/ui/popover";

import { PickerErrorAlert } from "./picker-error-alert";

export interface ExtensionPickerButtonProps {
  disabled?: boolean;
  className?: string;
  conversation?: ConversationDto | null;
  draftKey?: string | null;
}

type Prompts = { modeInjectionIds: string[]; lorebookIds: string[] };
type Preferences = Prompts & { assistantId: string; quickMessageIds: string[] };
type Change<T> = { key: string; body: T };

function profiles<T extends { id: string }>(value: unknown): T[] {
  return Array.isArray(value)
    ? value.filter((row) => row !== null && typeof row === "object" && typeof row.id === "string")
    : [];
}

function selection(options: { id: string }[], source: unknown) {
  const ids = safeStringArray(source);
  const available = new Set(options.map(({ id }) => id));
  const valid = ids.filter((id) => available.has(id));
  return {
    ids,
    valid,
    toggle(id: string, checked: boolean) {
      const result = new Set(valid);
      if (checked) result.add(id);
      else result.delete(id);
      return [...result];
    },
  };
}

const categories = ["quickmessage", "mode", "lorebook"] as const;
type Category = (typeof categories)[number];

export function ExtensionPickerButton({
  disabled = false,
  className,
  conversation = null,
  draftKey = null,
}: ExtensionPickerButtonProps) {
  const { t } = useTranslation("input");
  const { currentAssistant: assistant, settings } = useCurrentAssistant();
  const draftModes = useChatInputStore(({ drafts }) => draftKey ? drafts[draftKey]?.modeInjectionIds : undefined);
  const draftBooks = useChatInputStore(({ drafts }) => draftKey ? drafts[draftKey]?.lorebookIds : undefined);
  const saveDraft = useChatInputStore((store) => store.setPromptInjectionIds);
  const enabled = Boolean(!disabled && settings && assistant);
  const picker = usePickerPopover(enabled);
  const { popoverProps, error, setError, setOpen } = picker;
  const [page, navigate] = React.useState<Category>("quickmessage");

  const messages = React.useMemo(
    () => profiles<QuickMessage>(settings?.quickMessages).filter(
      ({ content }) => typeof content === "string" && content.trim() !== "",
    ),
    [settings?.quickMessages],
  );
  const modes = React.useMemo(() => profiles<ModeInjectionProfile>(settings?.modeInjections), [settings?.modeInjections]);
  const books = React.useMemo(() => profiles<LorebookProfile>(settings?.lorebooks), [settings?.lorebooks]);
  const populated = Boolean(messages.length || modes.length || books.length);
  const first = messages.length ? "quickmessage" : modes.length ? "mode" : books.length ? "lorebook" : null;

  React.useEffect(() => {
    if (first) navigate(first);
  }, [first, messages.length, modes.length, books.length]);

  React.useEffect(() => {
    if (!enabled || !populated) setOpen(false);
  }, [enabled, populated, setOpen]);

  const feedback = {
    onSuccess: () => setError(null),
    onError: (cause: unknown) => setError(extractErrorMessage(cause, t("injection.update_failed"))),
  };
  const personal = useMutation({
    ...feedback,
    mutationFn: ({ body }: Change<Preferences>) =>
      api.post<{ status: string }>("settings/assistant/injections", body),
  });
  const thread = useMutation({
    ...feedback,
    mutationFn: ({ body, conversationId }: Change<Prompts> & { conversationId: string }) =>
      api.post<ConversationDto>(`conversations/${conversationId}/injections`, body),
  });

  if (!populated) return null;

  const scoped = assistant?.allowConversationPromptInjection === true;
  const defaults = {
    mode: selection(modes, assistant?.modeInjectionIds),
    lorebook: selection(books, assistant?.lorebookIds),
    quickmessage: selection(messages, assistant?.quickMessageIds),
  };
  const choices = scoped ? {
    quickmessage: defaults.quickmessage,
    mode: selection(modes, conversation?.modeInjectionIds ?? draftModes),
    lorebook: selection(books, conversation?.lorebookIds ?? draftBooks),
  } : defaults;
  const count = categories.reduce((sum, kind) => sum + choices[kind].ids.length, 0);
  const busy = personal.isPending || thread.isPending;
  const localPrompt = scoped && page !== "quickmessage";
  const request = localPrompt && conversation ? thread : personal;

  function update(id: string, checked: boolean) {
    if (!enabled || !assistant) return;
    const key = `${page}:${id}`;
    const changed = choices[page].toggle(id, checked);
    const source = localPrompt ? choices : defaults;
    const body = {
      modeInjectionIds: page === "mode" ? changed : source.mode.valid,
      lorebookIds: page === "lorebook" ? changed : source.lorebook.valid,
    };
    if (!localPrompt) {
      personal.mutate({
        key,
        body: {
          assistantId: assistant.id,
          ...body,
          quickMessageIds: page === "quickmessage" ? changed : defaults.quickmessage.valid,
        },
      });
    } else if (conversation) {
      thread.mutate({ key, body, conversationId: conversation.id });
    } else if (draftKey) {
      saveDraft(draftKey, body);
      setError(null);
    }
  }

  function row(id: string, title: string, detail?: string, inactive = false) {
    const selected = choices[page].ids.includes(id);
    const waiting = request.isPending && request.variables?.key === `${page}:${id}`;
    return (
      <label
        key={id}
        className={cn(
          "flex cursor-pointer items-center gap-2 rounded-lg px-2 py-2 transition hover:bg-muted",
          selected && "bg-primary/5",
        )}
      >
        {waiting ? (
          <LoaderCircle className="size-4 animate-spin" />
        ) : (
          <Checkbox
            disabled={disabled || busy}
            checked={selected}
            onCheckedChange={(value) => update(id, Boolean(value))}
          />
        )}
        <div className="min-w-0">
          <div className="truncate text-sm font-medium">{title}</div>
          {typeof detail === "string" && detail.trim() && (
            <div className="text-muted-foreground mt-0.5 line-clamp-1 text-xs">{detail}</div>
          )}
          {inactive && (
            <div className="text-muted-foreground mt-0.5 text-xs">{t("injection.disabled")}</div>
          )}
        </div>
      </label>
    );
  }

  const panels = {
    quickmessage: {
      label: t("injection.tab_quickmessages"),
      empty: t("injection.empty_quickmessages"),
      length: messages.length,
      rows: () => messages.map(({ id, title, content }) =>
        row(id, getDisplayName(title, t("injection.unnamed_quickmessage")), content)),
    },
    mode: {
      label: t("injection.tab_mode"),
      empty: t("injection.empty_mode"),
      length: modes.length,
      rows: () => modes.map(({ id, name, enabled }) =>
        row(id, getDisplayName(name, t("injection.unnamed_mode")), undefined, enabled === false)),
    },
    lorebook: {
      label: t("injection.tab_lorebook"),
      empty: t("injection.empty_lorebook"),
      length: books.length,
      rows: () => books.map(({ id, name, description, enabled }) =>
        row(id, getDisplayName(name, t("injection.unnamed_lorebook")), description, enabled === false)),
    },
  };
  const panel = panels[page];
  const heading = t("injection.title");
  const tabs = categories.map((kind) => {
    const { label, length } = panels[kind];
    if (!length && kind === "quickmessage") return null;
    return (
      <button
        key={kind}
        type="button"
        disabled={!length}
        onClick={() => navigate(kind)}
        className={cn(
          "rounded-full px-3 py-1 text-xs transition",
          page === kind ? "bg-background text-foreground shadow-sm" : "text-muted-foreground",
        )}
      >
        {label}
      </button>
    );
  });

  return (
    <Popover {...popoverProps}>
      <PopoverTrigger asChild>
        <Button
          title={heading}
          aria-label={heading}
          disabled={!enabled || busy}
          type="button"
          size="sm"
          variant="ghost"
          className={cn(
            "h-8 rounded-full px-2 text-muted-foreground hover:text-foreground",
            count > 0 && "text-primary hover:bg-primary/10",
            className,
          )}
        >
          {busy ? <LoaderCircle className="size-4 animate-spin" /> : <PackageIcon className="size-4" />}
          {count > 0 && (
            <span className="rounded-full bg-primary/10 px-1.5 py-0.5 text-[10px] text-primary">{count}</span>
          )}
        </Button>
      </PopoverTrigger>
      <PopoverContent
        side="top"
        align="end"
        sideOffset={8}
        className="w-[min(92vw,20rem)] max-h-[var(--radix-popover-content-available-height)] overflow-y-auto space-y-3 p-4"
      >
        <PopoverTitle className="text-sm">{heading}</PopoverTitle>
        <div className="space-y-3">
          <PickerErrorAlert error={error} />
          <div className="bg-muted flex flex-wrap rounded-xl p-1">{tabs}</div>
          <div className="max-h-64 overflow-y-auto">
            {panel.length ? (
              <div className="space-y-2">{panel.rows()}</div>
            ) : (
              <div className="px-2 py-4 text-center text-sm text-muted-foreground">{panel.empty}</div>
            )}
          </div>
        </div>
      </PopoverContent>
    </Popover>
  );
}
