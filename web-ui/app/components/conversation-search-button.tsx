import * as React from "react";

import dayjs from "dayjs";
import { Search } from "lucide-react";
import { useTranslation } from "react-i18next";

import { Button } from "~/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogTitle,
  DialogTrigger,
} from "~/components/ui/dialog";
import { ScrollArea } from "~/components/ui/scroll-area";
import api from "~/services/api";
import type { MessageSearchResultDto } from "~/types";

export interface ConversationSearchButtonProps {
  onSelect: (id: string) => void;
}

function highlighted(text: string) {
  const fragments: React.ReactNode[] = [];
  let cursor = 0;
  let ordinal = 0;
  for (const match of text.matchAll(/\[([^\]]*)\]/g)) {
    if (match.index > cursor) fragments.push(text.slice(cursor, match.index));
    fragments.push(
      <mark key={ordinal++} className="bg-transparent font-semibold text-foreground not-italic">
        {match[1]}
      </mark>,
    );
    cursor = match.index + match[0].length;
  }
  if (cursor < text.length) fragments.push(text.slice(cursor));
  return fragments;
}

function dateLabel(time: number, translate: (key: string) => string) {
  const updated = dayjs(time);
  const midnight = dayjs().startOf("day");
  if (updated.isSame(midnight, "day")) return translate("conversation_sidebar.today");
  if (updated.isSame(midnight.subtract(1, "day"), "day")) return translate("conversation_sidebar.yesterday");

  const format: Intl.DateTimeFormatOptions = { month: "short", day: "numeric" };
  if (updated.year() !== midnight.year()) format.year = "numeric";
  return new Intl.DateTimeFormat(undefined, format).format(updated.toDate());
}

export function ConversationSearchButton({ onSelect }: ConversationSearchButtonProps) {
  const { t } = useTranslation();
  const [open, setOpen] = React.useState(false);
  const [query, setQuery] = React.useState("");
  const [matches, setMatches] = React.useState<MessageSearchResultDto[]>([]);
  const [status, report] = React.useState<{ busy: boolean; error?: string }>({ busy: false });
  const latest = React.useRef(0);

  React.useEffect(() => {
    const term = query.trim();
    if (!open || !term) {
      if (!open) setQuery("");
      setMatches([]);
      report({ busy: false });
      return;
    }

    const sequence = ++latest.current;
    async function search() {
      report({ busy: true });
      try {
        const rows = await api.get<MessageSearchResultDto[]>("conversations/search", {
          searchParams: { query: term },
        });
        if (sequence === latest.current) {
          setMatches(rows);
          report({ busy: false });
        }
      } catch (cause) {
        if (sequence !== latest.current) return;
        const error = cause instanceof Error ? cause.message : t("conversation_search.search_failed");
        report({ busy: false, error });
      }
    }

    const delay = window.setTimeout(search, 250);
    return () => window.clearTimeout(delay);
  }, [open, query, t]);

  function notice() {
    if (status.busy) return t("conversation_search.searching");
    if (status.error) return status.error;
    if (!query.trim()) return t("conversation_search.type_to_start");
    return matches.length ? null : t("conversation_search.no_results");
  }
  const message = notice();

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button variant="ghost" size="sm" className="w-full justify-start" type="button">
          <Search className="size-4" />
          {t("conversation_search.search_conversations")}
        </Button>
      </DialogTrigger>
      <DialogContent className="max-h-[80svh] max-w-xl overflow-hidden p-0">
        <DialogTitle className="sr-only">
          {t("conversation_search.search_conversations")}
        </DialogTitle>

        <div className="flex items-center gap-2 border-b px-4 py-3">
          <Search className="size-4 shrink-0 text-muted-foreground" />
          <input
            className="flex-1 bg-transparent text-sm outline-none placeholder:text-muted-foreground"
            value={query}
            onChange={(event) => {
              setQuery(event.target.value);
            }}
            placeholder={t("conversation_search.input_placeholder")}
            autoFocus
          />
        </div>

        <ScrollArea className="h-[420px]">
          <div className="p-2">
            {message !== null && (
              <div className={status.error
                ? "px-2 py-6 text-center text-sm text-destructive"
                : "px-2 py-6 text-center text-sm text-muted-foreground"}>
                {message}
              </div>
            )}
            {!status.busy && !status.error &&
              matches.map((item) => (
                <button
                  key={`${item.conversationId}-${item.messageId}`}
                  type="button"
                  className="flex w-full items-start gap-3 rounded-md px-2 py-2 text-left transition hover:bg-muted"
                  onClick={() => {
                    onSelect(item.conversationId);
                    setOpen(false);
                  }}
                >
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center justify-between gap-2">
                      <span className="truncate text-sm font-medium">
                        {item.title || t("conversation_search.unnamed_conversation")}
                      </span>
                      <span className="shrink-0 text-xs text-muted-foreground">
                        {dateLabel(item.updateAt, t)}
                      </span>
                    </div>
                    <p className="mt-0.5 line-clamp-2 text-xs text-muted-foreground">
                      {highlighted(item.snippet)}
                    </p>
                  </div>
                </button>
              ))}
          </div>
        </ScrollArea>
      </DialogContent>
    </Dialog>
  );
}
