import * as React from "react";

import { useMutation } from "@tanstack/react-query";
import { Check, Earth, LoaderCircle, Search } from "lucide-react";
import { useTranslation } from "react-i18next";

import { useCurrentAssistant } from "~/hooks/use-current-assistant";
import { useCurrentModel } from "~/hooks/use-current-model";
import { usePickerPopover } from "~/hooks/use-picker-popover";
import { extractErrorMessage } from "~/lib/error";
import { cn } from "~/lib/utils";
import api from "~/services/api";
import type { SearchServiceOption } from "~/types";
import { AIIcon } from "~/components/ui/ai-icon";
import { Button } from "~/components/ui/button";
import {
  Popover,
  PopoverContent,
  PopoverTitle,
  PopoverTrigger,
} from "~/components/ui/popover";
import { Switch } from "~/components/ui/switch";

import { PickerErrorAlert } from "./picker-error-alert";

const names: Record<string, string> = {
  bing_local: "Bing",
  rikkahub: "RikkaHub",
  zhipu: "智谱",
  tavily: "Tavily",
  exa: "Exa",
  searxng: "SearXNG",
  linkup: "LinkUp",
  brave: "Brave",
  metaso: "秘塔",
  ollama: "Ollama",
  perplexity: "Perplexity",
  firecrawl: "Firecrawl",
  jina: "Jina",
  bocha: "博查",
};

export interface SearchPickerButtonProps {
  disabled?: boolean;
  className?: string;
}

function identifier(value: unknown) {
  return typeof value === "string" ? value.trim().toLowerCase() : "";
}

function searchOption(icon: React.ReactNode, title: string, detail: string, control: React.ReactNode) {
  return (
    <div className="flex items-center gap-3 py-1">
      <div className="flex size-8 shrink-0 items-center justify-center rounded-full bg-muted">
        {icon}
      </div>
      <div className="min-w-0 flex-1">
        <div className="text-sm font-medium">{title}</div>
        <div className="text-muted-foreground text-xs">{detail}</div>
      </div>
      {control}
    </div>
  );
}

export function SearchPickerButton({ disabled = false, className }: SearchPickerButtonProps) {
  const { t } = useTranslation("input");
  const { settings, currentAssistant } = useCurrentAssistant();
  const { currentModel } = useCurrentModel();

  const canUse = Boolean(settings && currentAssistant && !disabled);
  const { error, setError, popoverProps } = usePickerPopover(canUse);

  const native = currentModel?.tools?.some(tool =>
    identifier(typeof tool === "string" ? tool : tool?.type) === "search",
  ) ?? false;
  const web = currentAssistant?.enableWebSearch ?? false;
  const provider = settings?.searchServices?.[settings.searchServiceSelected];

  function providerName(service: SearchServiceOption) {
    const key = identifier(service.type);
    return key ? names[key] ?? key : t("search.default_service_label");
  }

  React.useEffect(() => {
    if (!canUse) popoverProps.onOpenChange(false);
  }, [canUse]);

  function feedback(key: string) {
    return {
      onSuccess: () => setError(null),
      onError: (cause: Error) => setError(extractErrorMessage(cause, t(key))),
    };
  }

  const assistantSearch = useMutation({
    ...feedback("search.update_search_failed"),
    mutationFn: (enabled: boolean) => api.post<{ status: string }>("settings/search/enabled", {
      assistantId: currentAssistant?.id, enabled,
    }),
  });
  const serviceChoice = useMutation({
    ...feedback("search.switch_service_failed"),
    mutationFn: (index: number) => api.post<{ status: string }>("settings/search/service", { index }),
  });
  const modelSearch = useMutation({
    ...feedback("search.update_builtin_failed"),
    mutationFn: ({ modelId, enabled }: { modelId: string; enabled: boolean }) =>
      api.post<{ status: string }>("settings/model/built-in-tool", { modelId, tool: "search", enabled }),
  });
  const toggling = assistantSearch.isPending || modelSearch.isPending;
  const loading = toggling || serviceChoice.isPending;

  return (
    <Popover {...popoverProps}>
      <PopoverTrigger asChild>
        <Button
          type="button"
          aria-label={t("search.title")}
          title={t("search.title")}
          variant="ghost"
          size="sm"
          disabled={!canUse || loading}
          className={cn(
            "h-8 rounded-full px-2 text-muted-foreground hover:text-foreground",
            (web || native) && "text-primary hover:bg-primary/10",
            className,
          )}
        >
          {toggling ? (
            <LoaderCircle className="size-4 animate-spin" />
          ) : web && provider ? (
            <AIIcon
              name={providerName(provider)}
              size={16}
              className="bg-transparent"
              imageClassName="h-full w-full"
            />
          ) : native ? (
            <Search className="size-4" />
          ) : (
            <Earth className="size-4" />
          )}
        </Button>
      </PopoverTrigger>

      <PopoverContent side="top" align="end" sideOffset={8} className="w-[min(92vw,20rem)] max-h-[var(--radix-popover-content-available-height)] overflow-y-auto space-y-3 p-4">
        <PopoverTitle className="text-sm">{t("search.title")}</PopoverTitle>

        <div className="space-y-3">
          <PickerErrorAlert error={error} />

          {currentModel?.modelId.toLowerCase().includes("gemini") && searchOption(
            <Search className="size-4" />,
            t("search.builtin_title"),
            t("search.builtin_desc"),
            <Switch
              checked={native}
              disabled={disabled || loading}
              onCheckedChange={enabled => {
                if (canUse && currentModel) modelSearch.mutate({ modelId: currentModel.id, enabled });
              }}
            />,
          )}

          {!native ? (
            <>
              {searchOption(
                <Earth className="size-4" />,
                t("search.web_title"),
                web ? t("search.status_enabled") : t("search.status_disabled"),
                <Switch
                  checked={web}
                  disabled={disabled || loading}
                  onCheckedChange={enabled => {
                    if (canUse) assistantSearch.mutate(enabled);
                  }}
                />,
              )}

              <div className="max-h-64 overflow-y-auto">
                {settings?.searchServices?.length ? (
                  <div className="space-y-1">
                    {settings.searchServices.map((service, index) => {
                      const selected = index === settings.searchServiceSelected;
                      const switching =
                        serviceChoice.isPending &&
                        serviceChoice.variables === index;

                      return (
                        <button
                          key={service.id}
                          type="button"
                          className={cn(
                            "hover:bg-muted flex w-full items-center gap-2 rounded-lg px-2 py-2 text-left transition",
                            selected && "bg-primary/5",
                          )}
                          disabled={disabled || loading}
                          onClick={() => {
                            if (!canUse || !settings || index === settings.searchServiceSelected)
                              return;
                            serviceChoice.mutate(index);
                          }}
                        >
                          <AIIcon
                            name={providerName(service)}
                            size={20}
                            className="bg-transparent"
                            imageClassName="h-full w-full"
                          />
                          <div className="min-w-0 flex-1">
                            <div className="truncate text-sm font-medium">
                              {providerName(service)}
                            </div>
                            <div className="text-muted-foreground truncate text-xs">
                              {identifier(service.type) || t("search.unknown")}
                            </div>
                          </div>
                          {switching ? <LoaderCircle className="size-3.5 animate-spin" /> : selected ? <Check className="size-3.5 text-primary" /> : null}
                        </button>
                      );
                    })}
                  </div>
                ) : (
                  <div className="px-2 py-4 text-center text-sm text-muted-foreground">
                    {t("search.empty")}
                  </div>
                )}
              </div>
            </>
          ) : (
            <div className="rounded-md border border-primary/20 bg-primary/5 px-3 py-2 text-xs text-primary">
              {t("search.builtin_notice")}
            </div>
          )}
        </div>
      </PopoverContent>
    </Popover>
  );
}
