import * as React from "react";

import { useMutation } from "@tanstack/react-query";
import { LoaderCircle, Terminal } from "lucide-react";
import { useTranslation } from "react-i18next";

import { useCurrentAssistant } from "~/hooks/use-current-assistant";
import { usePickerPopover } from "~/hooks/use-picker-popover";
import { getDisplayName } from "~/lib/display";
import { extractErrorMessage } from "~/lib/error";
import { safeStringArray } from "~/lib/type-guards";
import { cn } from "~/lib/utils";
import api from "~/services/api";
import type { McpToolOption } from "~/types";
import { Button } from "~/components/ui/button";
import {
  Popover,
  PopoverContent,
  PopoverTitle,
  PopoverTrigger,
} from "~/components/ui/popover";
import { Switch } from "~/components/ui/switch";

import { PickerErrorAlert } from "./picker-error-alert";

export interface McpPickerButtonProps {
  disabled?: boolean;
  className?: string;
}

function toolSummary(options: McpToolOption[] | undefined) {
  const list = options ?? [];
  return {
    enabled: list.reduce((count, option) => option.enable ? count + 1 : count, 0),
    total: list.length,
  };
}

export function McpPickerButton({ disabled = false, className }: McpPickerButtonProps) {
  const { t } = useTranslation("input");
  const { settings, currentAssistant } = useCurrentAssistant();

  const canUse = Boolean(settings && currentAssistant && !disabled);
  const { error, setError, popoverProps } = usePickerPopover(canUse);

  const { visible, known, active } = React.useMemo(() => {
    const servers = settings?.mcpServers ?? [];
    const known = new Set<string>();
    const active = new Set<string>();
    const visible = servers.filter(server => {
      known.add(server.id);
      if (!server.commonOptions?.enable) return false;
      active.add(server.id);
      return true;
    });
    return { visible, known, active };
  }, [settings?.mcpServers]);

  const ids = safeStringArray(currentAssistant?.mcpServers);
  const membership = new Set(ids);
  const count = ids.reduce((n, id) => active.has(id) ? n + 1 : n, 0);

  React.useEffect(() => {
    if (!canUse) popoverProps.onOpenChange(false);
  }, [canUse]);

  const update = useMutation({
    mutationFn: ({ assistantId, mcpServerIds }: {
      assistantId: string;
      mcpServerIds: string[];
      serverId: string;
    }) => api.post<{ status: string }>("settings/assistant/mcp", { assistantId, mcpServerIds }),
    onSuccess: () => setError(null),
    onError: cause => setError(extractErrorMessage(cause, t("mcp.update_failed"))),
  });

  function toggle(serverId: string, checked: boolean) {
    if (!currentAssistant || !canUse) return;
    const retained = new Set<string>();
    for (const id of membership) {
      if (known.has(id) && (checked || id !== serverId)) retained.add(id);
    }
    if (checked) retained.add(serverId);
    update.mutate({ assistantId: currentAssistant.id, serverId, mcpServerIds: [...retained] });
  }

  return (
    <Popover {...popoverProps}>
      <PopoverTrigger asChild>
        <Button
          type="button"
          aria-label={t("mcp.title")}
          title={t("mcp.title")}
          variant="ghost"
          size="sm"
          disabled={!canUse || update.isPending}
          className={cn(
            "h-8 rounded-full px-2 text-muted-foreground hover:text-foreground",
            count > 0 && "text-primary hover:bg-primary/10",
            className,
          )}
        >
          {update.isPending ? (
            <LoaderCircle className="size-3.5 animate-spin" />
          ) : (
            <Terminal className="size-3.5" />
          )}
          {count > 0 ? (
            <span className="rounded-full bg-primary/10 px-1 py-0.5 text-[9px] text-primary">
              {count}
            </span>
          ) : null}
        </Button>
      </PopoverTrigger>

      <PopoverContent side="top" align="end" sideOffset={8} className="w-[min(92vw,20rem)] max-h-[var(--radix-popover-content-available-height)] overflow-y-auto space-y-3 p-4">
        <PopoverTitle className="text-sm">{t("mcp.title")}</PopoverTitle>

        <div className="space-y-3">
          <PickerErrorAlert error={error} />

          <div className="max-h-64 overflow-y-auto">
            {visible.length > 0 ? (
              <div className="space-y-1">
                {visible.map((server) => {
                  const selected = membership.has(server.id);
                  const switching =
                    update.isPending &&
                    update.variables?.serverId === server.id;
                  const tools = toolSummary(server.commonOptions?.tools);

                  return (
                    <div
                      key={server.id}
                      className={cn(
                        "flex items-center gap-2 rounded-lg px-2 py-2 transition hover:bg-muted",
                        selected && "bg-primary/5",
                      )}
                    >
                      <div className="flex size-6 shrink-0 items-center justify-center rounded-full bg-muted">
                        {switching ? (
                          <LoaderCircle className="size-3 animate-spin" />
                        ) : (
                          <Terminal className="size-3" />
                        )}
                      </div>

                      <div className="min-w-0 flex-1">
                        <div className="truncate text-sm font-medium leading-tight">
                          {getDisplayName(server.commonOptions?.name, t("mcp.unnamed_server"))}
                        </div>
                        <div className="text-muted-foreground text-xs leading-tight">
                          {t("mcp.tools_enabled", tools)}
                        </div>
                      </div>

                      <Switch
                        size="sm"
                        checked={selected}
                        disabled={disabled || update.isPending}
                        onCheckedChange={(nextChecked) => {
                          toggle(server.id, nextChecked);
                        }}
                      />
                    </div>
                  );
                })}
              </div>
            ) : (
              <div className="px-2 py-4 text-center text-sm text-muted-foreground">
                {t("mcp.empty")}
              </div>
            )}
          </div>
        </div>
      </PopoverContent>
    </Popover>
  );
}
