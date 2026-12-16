import * as React from "react";
import { useTranslation } from "react-i18next";

import { Tooltip, TooltipContent, TooltipTrigger } from "~/components/ui/tooltip";
import { cn } from "~/lib/utils";
import { useStickToBottomContext } from "use-stick-to-bottom";

export function getConversationMessageAnchorId(messageId: string): string {
  return `message-anchor-${messageId}`;
}

export interface ConversationQuickJumpItem {
  id: string;
  role: string;
  preview?: string;
}

interface ConversationQuickJumpProps {
  items: ConversationQuickJumpItem[];
}

function markerFor(role: string) {
  switch (role.toUpperCase()) {
    case "USER":
      return { line: "bg-primary/35 hover:bg-primary/60", dot: "bg-primary", key: "quick_jump.role_user" };
    case "ASSISTANT":
      return { line: "bg-foreground/25 hover:bg-foreground/50", dot: "bg-foreground", key: "quick_jump.role_assistant" };
    default:
      return { line: "bg-muted hover:bg-foreground/40", dot: "bg-foreground/80", key: "quick_jump.role_message" };
  }
}

function anchorFor(id: string) {
  return document.getElementById(getConversationMessageAnchorId(id));
}

function messageAtTop(items: ConversationQuickJumpItem[], container: HTMLElement | null) {
  if (!container) return items.at(-1)?.id ?? null;
  const threshold = container.getBoundingClientRect().top + 24;
  let current = items[0]?.id ?? null;
  items.some(({ id }) => {
    const node = anchorFor(id);
    if (!node) return false;
    if (!(node.getBoundingClientRect().top <= threshold)) return true;
    current = id;
    return false;
  });
  return current;
}

export function ConversationQuickJump({ items }: ConversationQuickJumpProps) {
  const { t } = useTranslation();
  const { scrollRef } = useStickToBottomContext();
  const [current, select] = React.useState<string | null>(null);
  const enabled = items.length >= 2 && items.length <= 128;

  React.useEffect(() => {
    const container = scrollRef.current;
    const sync = () => select(enabled ? messageAtTop(items, scrollRef.current) : null);
    sync();
    if (!enabled || !container) return;

    let pending: number | undefined;
    function schedule() {
      pending ??= window.requestAnimationFrame(() => {
        pending = undefined;
        sync();
      });
    }

    container.addEventListener("scroll", schedule, { passive: true });
    window.addEventListener("resize", schedule);
    return () => {
      container.removeEventListener("scroll", schedule);
      window.removeEventListener("resize", schedule);
      if (pending !== undefined) window.cancelAnimationFrame(pending);
    };
  }, [items, scrollRef, enabled]);

  if (!enabled) return null;
  const position = current ? items.findIndex(item => item.id === current) + 1 : 0;
  function jump(id: string) {
    const target = anchorFor(id);
    if (target) {
      select(id);
      target.scrollIntoView({ behavior: "smooth", block: "start" });
    }
  }

  return (
    <div className="pointer-events-none absolute inset-y-0 left-1/2 z-20 hidden w-full max-w-3xl -translate-x-1/2 lg:block">
      <div className="pointer-events-auto absolute top-1/2 -right-5 -translate-y-1/2">
        <div className="flex flex-col items-start gap-1">
          {items.map((item, index) => {
            const isActive = current === item.id;
            const marker = markerFor(item.role);
            const roleLabel = t(marker.key);

            return (
              <Tooltip key={`quick-jump-${item.id}`}>
                <TooltipTrigger asChild>
                  <button
                    type="button"
                    className="flex w-8 items-center justify-start gap-1 transition-colors"
                    aria-label={t("quick_jump.jump_to_message", {
                      index: index + 1,
                      role: roleLabel,
                    })}
                    title={t("quick_jump.message_title", { index: index + 1, role: roleLabel })}
                    onClick={() => {
                      jump(item.id);
                    }}
                  >
                    <span
                      className={cn(
                        "h-1.5 w-5 rounded-full transition-colors",
                        marker.line,
                        isActive && "bg-foreground/80",
                      )}
                    />
                    <span
                      className={cn(
                        "size-1.5 rounded-full transition-opacity duration-200",
                        marker.dot,
                        isActive ? "animate-pulse opacity-100" : "opacity-0",
                      )}
                    />
                  </button>
                </TooltipTrigger>
                <TooltipContent side="left" sideOffset={8} className="max-w-64 text-left">
                  <div className="space-y-0.5">
                    <div className="text-[11px] text-background/75">
                      {index + 1}/{items.length} · {roleLabel}
                    </div>
                    <div>{item.preview?.trim() || t("quick_jump.no_preview")}</div>
                  </div>
                </TooltipContent>
              </Tooltip>
            );
          })}
          <div className="mt-1 w-5 text-center text-[10px] text-muted-foreground/80 tabular-nums">
            {position}/{items.length}
          </div>
        </div>
      </div>
    </div>
  );
}
