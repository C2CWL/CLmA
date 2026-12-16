import * as React from "react";

import { Check, ChevronDown, Heart, LoaderCircle, Search } from "lucide-react";
import { useTranslation } from "react-i18next";

import { useCurrentAssistant } from "~/hooks/use-current-assistant";
import { getModelDisplayName } from "~/lib/display";
import { cn } from "~/lib/utils";
import api from "~/services/api";
import type { ProviderModel } from "~/types";
import { AIIcon } from "~/components/ui/ai-icon";
import { Button } from "~/components/ui/button";
import {
  Popover,
  PopoverContent,
  PopoverTitle,
  PopoverTrigger,
} from "~/components/ui/popover";
import { Input } from "~/components/ui/input";
import { ScrollArea } from "~/components/ui/scroll-area";

export interface ModelListProps {
  disabled?: boolean;
  className?: string;
  onChanged?: (model: ProviderModel) => void;
}

const pins = "__favorites__";

function labelFor({ displayName, modelId }: ProviderModel) {
  return getModelDisplayName(displayName, modelId);
}

type Group = { id: string; name: string; entries: ProviderModel[] };

function searchCatalog(groups: Group[], query: string, saved: string[]) {
  const term = query.trim().toLowerCase();
  const matches = new Map<string, ProviderModel>();
  const providers: Group[] = [];
  for (const group of groups) {
    const entries = group.entries.filter((entry) =>
      !term || [entry.modelId, labelFor(entry)].some((value) => value.toLowerCase().includes(term)),
    );
    if (!entries.length) continue;
    providers.push({ ...group, entries });
    for (const entry of entries) {
      if (!matches.has(entry.id)) matches.set(entry.id, entry);
    }
  }
  return { providers, favorites: saved.flatMap((id) => matches.get(id) ?? []) };
}

export function ModelList({ disabled = false, className, onChanged }: ModelListProps) {
  const { t } = useTranslation("input");
  const { settings, currentAssistant } = useCurrentAssistant();
  const [visible, show] = React.useState(false);
  const [query, search] = React.useState("");
  const [tab, choose] = React.useState<string | null>(null);
  const [pending, mark] = React.useState<string | null>(null);
  const [failure, report] = React.useState<string | null>(null);

  const unavailable = disabled || !currentAssistant;
  const locked = disabled || pending !== null;
  const activeId = currentAssistant?.chatModelId ?? settings?.chatModelId ?? null;
  const saved = settings?.favoriteModels ?? [];
  const catalog = React.useMemo(() => {
    const groups: Group[] = [];
    for (const { enabled, models, id, name } of settings?.providers ?? []) {
      if (enabled) groups.push({ id, name, entries: models.filter(({ type }) => type === "CHAT") });
    }
    return groups;
  }, [settings]);
  const active = React.useMemo(() => {
    for (const group of catalog) {
      const match = group.entries.find(({ id }) => id === activeId);
      if (match) return match;
    }
  }, [activeId, catalog]);

  const { providers, favorites } = React.useMemo(
    () => searchCatalog(catalog, query, settings?.favoriteModels ?? []),
    [catalog, query, settings],
  );
  const group = providers.find(({ id }) => id === tab);
  const rows = tab === pins ? favorites : (group ?? providers[0])?.entries ?? [];

  React.useEffect(() => {
    if (disabled) show(false);
  }, [disabled]);

  React.useEffect(() => {
    if (!visible) {
      search("");
      report(null);
    }
  }, [visible]);

  React.useEffect(() => {
    if (!visible || (tab && group) || (tab === pins && favorites.length)) return;
    const owner = providers.find(({ entries }) => entries.some(({ id }) => id === activeId));
    choose(owner?.id ?? (favorites.length ? pins : providers[0]?.id ?? null));
  }, [visible, tab, group, providers, favorites, activeId]);

  async function change(entry: ProviderModel, action: "select" | "favorite") {
    const { id } = entry;
    if (disabled || (action === "select" ? !currentAssistant : !settings)) return;
    if (action === "select" && id === activeId) {
      show(false);
      return;
    }
    mark(id);
    report(null);
    try {
      if (action === "favorite") {
        const modelIds = saved.includes(id) ? saved.filter((value) => value !== id) : saved.concat(id);
        await api.post<{ status: string }>("settings/favorite-models", { modelIds });
      } else if (currentAssistant) {
        await api.post<{ status: string }>("settings/assistant/model", {
          assistantId: currentAssistant.id,
          modelId: id,
        });
        onChanged?.(entry);
        show(false);
      }
    } catch (cause) {
      report(cause instanceof Error ? cause.message : action === "favorite"
        ? t("model_list.update_favorites_failed")
        : t("model_list.switch_model_failed"));
    } finally {
      mark(null);
    }
  }

  function renderEntry(entry: ProviderModel) {
    const current = activeId === entry.id;
    const pinned = saved.includes(entry.id);
    const select = () => {
      if (!locked) void change(entry, "select");
    };
    let status: React.ReactNode;
    if (pending === entry.id) {
      status = <LoaderCircle className="text-muted-foreground size-3.5 animate-spin" />;
    } else if (current) {
      status = <Check className="text-primary size-3.5" />;
    } else {
      status = (
        <button
          type="button"
          className={pinned ? "text-primary" : "text-muted-foreground hover:text-primary"}
          onClick={(event) => {
            event.stopPropagation();
            void change(entry, "favorite");
          }}
        >
          <Heart className={cn("size-3.5", pinned && "fill-current")} />
        </button>
      );
    }
    return (
      <div
        key={entry.id}
        role="button"
        tabIndex={locked ? -1 : 0}
        aria-disabled={locked}
        onClick={select}
        onKeyDown={(event) => {
          if (locked || !["Enter", " "].includes(event.key)) return;
          event.preventDefault();
          select();
        }}
        className={cn(
          "hover:bg-muted flex w-full items-center gap-2 rounded-lg px-2 py-2 text-left transition",
          locked && "pointer-events-none opacity-60",
          current && "bg-primary/5",
        )}
      >
        <AIIcon name={entry.modelId} size={20} />
        <div className="min-w-0 flex-1">
          <div className="truncate text-sm font-medium leading-tight">{labelFor(entry)}</div>
          <div className="text-muted-foreground truncate text-[11px] leading-tight">{entry.modelId}</div>
        </div>
        {status}
      </div>
    );
  }

  function renderTab(id: string, name?: string) {
    const chosen = tab === id;
    return (
      <button
        key={id}
        type="button"
        onClick={() => choose(id)}
        className={cn(
          "bg-muted/60 hover:bg-muted inline-flex items-center gap-1 rounded-full border px-2.5 py-1 text-xs transition",
          chosen && "border-primary bg-primary/10 text-primary",
        )}
      >
        {name === undefined ? (
          <Heart className={cn("size-3", chosen && "fill-current")} />
        ) : (
          <AIIcon name={name} size={12} className="bg-transparent" imageClassName="h-full w-full" />
        )}
        <span className={name === undefined ? undefined : "truncate"}>
          {name ?? t("model_list.favorites")}
        </span>
      </button>
    );
  }

  const results = providers.length ? (
    <div className="flex min-h-0 flex-col gap-2">
      <ScrollArea className="max-h-20 w-full **:data-[slot=scroll-area-viewport]:max-h-20">
        <div className="flex flex-wrap items-center gap-1.5 pb-1">
          {favorites.length > 0 && renderTab(pins)}
          {providers.map(({ id, name }) => renderTab(id, name))}
        </div>
      </ScrollArea>
      <ScrollArea className="h-auto max-h-64 **:data-[slot=scroll-area-viewport]:max-h-64">
        <div className="space-y-0.5">{rows.map(renderEntry)}</div>
      </ScrollArea>
    </div>
  ) : (
    <div className="px-2 py-4 text-center text-sm text-muted-foreground">{t("model_list.empty")}</div>
  );

  return (
    <Popover open={visible} onOpenChange={(next) => show(next && !unavailable)}>
      <PopoverTrigger asChild>
        <Button
          disabled={unavailable}
          type="button"
          size="sm"
          variant="ghost"
          className={cn(
            "h-8 min-w-0 justify-start gap-1.5 rounded-full px-2 font-normal text-foreground",
            className,
          )}
        >
          <AIIcon name={active?.modelId ?? "auto"} size={16} className="bg-transparent" imageClassName="h-full w-full" />
          <span className="min-w-0 flex-1 truncate text-left">
            {active ? labelFor(active) : t("model_list.select_model")}
          </span>
          <ChevronDown className="size-3.5 shrink-0" />
        </Button>
      </PopoverTrigger>
      <PopoverContent
        side="top"
        align="end"
        sideOffset={8}
        className="w-[min(92vw,20rem)] max-h-[var(--radix-popover-content-available-height)] overflow-y-auto space-y-3 p-4"
      >
        <PopoverTitle className="text-sm">{t("model_list.title")}</PopoverTitle>
        <div className="space-y-3">
          <div className="relative">
            <Search className="text-muted-foreground pointer-events-none absolute top-1/2 left-2 size-3.5 -translate-y-1/2" />
            <Input
              className="h-8 pl-7 text-xs"
              placeholder={t("model_list.search_placeholder")}
              value={query}
              onChange={({ target }) => search(target.value)}
            />
          </div>
          {failure && (
            <div className="rounded-md border border-destructive/30 bg-destructive/10 px-2.5 py-1.5 text-[11px] text-destructive">
              {failure}
            </div>
          )}
          <div>{results}</div>
        </div>
      </PopoverContent>
    </Popover>
  );
}
