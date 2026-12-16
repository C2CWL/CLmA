import * as React from "react";
import { Sparkles } from "lucide-react";
import { useTranslation } from "react-i18next";

import Markdown from "~/components/markdown/markdown";
import type { ReasoningPart as UIReasoningPart } from "~/types";
import Think from "~/assets/think.svg?react";
import { extractThinkingTitle, serverNow } from "~/lib/utils";

import { useSettingsStore } from "~/stores";

import { ControlledChainOfThoughtStep } from "../chain-of-thought";

interface ReasoningStepPartProps {
  reasoning: UIReasoningPart;
  collapsedAdaptiveWidth?: boolean;
  isFirst?: boolean;
  isLast?: boolean;
}

type View = "closed" | "tail" | "full";

function useElapsed({ createdAt, finishedAt }: UIReasoningPart) {
  const measure = React.useCallback(() => {
    if (!createdAt) return null;
    const start = Date.parse(createdAt);
    if (Number.isNaN(start)) return null;
    const stop = finishedAt ? Date.parse(finishedAt) : serverNow();
    const elapsed = (stop - start) / 1000;
    return elapsed > 0 ? Math.round(elapsed * 10) / 10 : null;
  }, [createdAt, finishedAt]);

  const [seconds, record] = React.useState(measure);
  React.useEffect(() => {
    const refresh = () => record(measure());
    refresh();
    if (finishedAt != null) return;
    const timer = setInterval(refresh, 100);
    return () => clearInterval(timer);
  }, [measure, finishedAt]);
  return seconds?.toFixed(1);
}

export function ReasoningStepPart({ reasoning, collapsedAdaptiveWidth = false, isFirst, isLast }: ReasoningStepPartProps) {
  const loading = reasoning.finishedAt == null;
  const { t } = useTranslation("message");
  const prefs = useSettingsStore(store => store.settings?.displaySetting);
  const { showThinkingContent, autoCloseThinking } = prefs ?? {};
  const [view, changeView] = React.useState<View>("closed");
  const viewport = React.useRef<HTMLDivElement>(null);
  const preview = view === "tail";
  const text = reasoning.reasoning;
  const heading = React.useMemo(() => loading ? extractThinkingTitle(text) : null, [loading, text]);

  React.useEffect(() => {
    changeView(previous => {
      if (!loading) {
        return previous === "closed" || (autoCloseThinking ?? true) ? "closed" : "full";
      }
      return showThinkingContent && previous === "closed" ? "tail" : previous;
    });
  }, [text, loading, showThinkingContent, autoCloseThinking]);

  React.useEffect(() => {
    const box = viewport.current;
    if (box && loading && view === "tail") box.scrollTop = box.scrollHeight;
  }, [view, loading, text]);

  const seconds = useElapsed(reasoning);
  const caption = heading ?? (seconds === undefined
    ? t("message_parts.deep_thinking")
    : t("message_parts.thinking_seconds", { seconds }));

  return (
    <div data-part="reasoning" data-reasoning-loading={loading || undefined}>
      <ControlledChainOfThoughtStep
        expanded={view === "full"}
        onExpandedChange={open => changeView(open ? "full" : loading ? "tail" : "closed")}
        collapsedAdaptiveWidth={collapsedAdaptiveWidth}
        isFirst={isFirst}
        isLast={isLast}
        icon={
          loading ? (
            <Sparkles className="h-4 w-4 animate-pulse text-primary" />
          ) : (
            <Think className="h-4 w-4 text-primary" />
          )
        }
        label={
          <span className="text-foreground text-xs font-medium">
            {caption}
          </span>
        }
        extra={
          heading != null && seconds !== undefined
            ? <span className="text-muted-foreground text-xs">{seconds}s</span>
            : undefined
        }
        contentVisible={view !== "closed"}
      >
        <div
          ref={viewport}
          className={preview ? "styled-scrollbar relative max-h-24 overflow-y-auto" : undefined}
        >
          <Markdown content={reasoning.reasoning} className="text-xs" isAnimating={loading} />
        </div>
      </ControlledChainOfThoughtStep>
    </div>
  );
}
