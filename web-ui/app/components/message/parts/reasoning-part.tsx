import { useState } from "react";
import { ChevronDown, ChevronRight } from "lucide-react";
import Markdown from "~/components/markdown/markdown";
import Think from "~/assets/think.svg?react";

interface ReasoningPartProps {
  reasoning: string;
  isFinished?: boolean;
}

/** Collapsible box with the model's reasoning text. Collapsed by default. */
export function ReasoningPart({ reasoning, isFinished = true }: ReasoningPartProps) {
  const [expanded, setExpanded] = useState(false);

  if (!reasoning) return null;

  const Chevron = expanded ? ChevronDown : ChevronRight;
  return (
    <div className="rounded-md border border-muted bg-muted/30">
      <button
        type="button"
        className="flex w-full items-center gap-2 px-3 py-2 text-left text-sm text-muted-foreground hover:bg-muted/50"
        onClick={() => setExpanded((value) => !value)}
      >
        <Chevron className="h-4 w-4" />
        <Think className="h-4 w-4" />?<span>{isFinished ? "Thinking" : "Thinking..."}</span>
      </button>
      {expanded && (
        <div className="border-t border-muted px-3 py-2 text-sm text-muted-foreground">
          <Markdown content={reasoning} />
        </div>
      )}
    </div>
  );
}
