import * as React from "react";
import { useTranslation } from "react-i18next";

import type { ReasoningPart, ToolPart, UIMessagePart } from "~/types";

import { ChainOfThought } from "./chain-of-thought";
import { AudioPart } from "./parts/audio-part";
import { DocumentPart } from "./parts/document-part";
import { ImagePart } from "./parts/image-part";
import { ReasoningPart as ReasoningText } from "./parts/reasoning-part";
import { ReasoningStepPart } from "./parts/reasoning-step-part";
import { TextPart } from "./parts/text-part";
import { ToolPart as ToolStepPart } from "./parts/tool-part";
import { VideoPart } from "./parts/video-part";

type TraceEntry =
  | { type: "reasoning"; reasoning: ReasoningPart }
  | { type: "tool"; tool: ToolPart };

type Segment =
  | { type: "content"; part: UIMessagePart; index: number }
  | { type: "thinking"; steps: TraceEntry[] };

export function groupMessageParts(parts: UIMessagePart[]): Segment[] {
  return parts.reduce<Segment[]>((segments, part, index) => {
    if (part.type !== "reasoning" && part.type !== "tool") {
      segments.push({ type: "content", index, part });
    } else {
      const previous = segments.at(-1);
      const entry: TraceEntry = part.type === "tool"
        ? { type: "tool", tool: part }
        : { type: "reasoning", reasoning: part };
      if (previous?.type === "thinking") previous.steps.push(entry);
      else segments.push({ type: "thinking", steps: [entry] });
    }
    return segments;
  }, []);
}

interface MessagePartsProps {
  parts: UIMessagePart[];
  loading?: boolean;
  onToolApproval?: (toolCallId: string, approved: boolean, reason: string, answer?: string) => void | Promise<void>;
  onClickCitation?: (id: string) => void;
}

const media = { image: ImagePart, video: VideoPart, audio: AudioPart };

export const MessageParts = React.memo(({
  parts,
  loading = false,
  onToolApproval,
  onClickCitation,
}: MessagePartsProps) => {
  const { t } = useTranslation("message");
  const segments = React.useMemo(() => groupMessageParts(parts), [parts]);

  return (
    <>
      {segments.map((block, blockIndex) => {
        if (block.type === "content") {
          const { part, index } = block;
          let body: React.ReactNode;
          if (part.type === "text") {
            body = <TextPart text={part.text} isAnimating={loading} onClickCitation={onClickCitation} />;
          } else if (part.type === "tool") {
            body = <div className="text-xs text-muted-foreground">{t("message_parts.tool_step_hint")}</div>;
          } else if (part.type === "reasoning") {
            body = <ReasoningText reasoning={part.reasoning} isFinished={part.finishedAt != null} />;
          } else if (part.type === "document") {
            body = <DocumentPart url={part.url} fileName={part.fileName} mime={part.mime} />;
          } else if (part.type === "image" || part.type === "video" || part.type === "audio") {
            const Player = media[part.type];
            body = <Player url={part.url} />;
          }
          return <React.Fragment key={`content-${index}`}>{body}</React.Fragment>;
        }

        const compact = block.steps.every(
          entry => entry.type === "reasoning" && entry.reasoning.finishedAt != null,
        );
        return (
          <ChainOfThought
            key={`thinking-${blockIndex}`}
            className="my-1"
            collapsedAdaptiveWidth={compact}
            collapseLabel={t("message_parts.collapse_thinking")}
            showMoreLabel={(hiddenCount) =>
              t("message_parts.expand_thinking_steps", { count: hiddenCount })
            }
            steps={block.steps}
            renderStep={(entry, position, edges) => {
              const fallback = `${blockIndex}-${position}`;
              if (entry.type === "tool") {
                const { tool } = entry;
                return (
                  <ToolStepPart
                    key={tool.toolCallId || fallback}
                    {...edges}
                    tool={tool}
                    loading={loading && tool.output.length === 0}
                    onToolApproval={onToolApproval}
                  />
                );
              }
              return (
                <ReasoningStepPart
                  key={entry.reasoning.createdAt ?? fallback}
                  {...edges}
                  reasoning={entry.reasoning}
                  collapsedAdaptiveWidth={compact}
                />
              );
            }}
          />
        );
      })}
    </>
  );
});

type MessagePartProps = Omit<MessagePartsProps, "parts"> & { part: UIMessagePart };

export function MessagePart({ part, loading, onToolApproval, onClickCitation }: MessagePartProps) {
  const options = { loading, onToolApproval, onClickCitation };
  return <MessageParts parts={[part]} {...options} />;
}
