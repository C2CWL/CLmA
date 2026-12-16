import { useMemo } from "react";
import { ExternalLink } from "lucide-react";

import { cn } from "~/lib/utils";
import type { UIMessageAnnotation } from "~/types";

/** Title if present, otherwise the host name without "www.", otherwise the raw URL. */
function citationLabel(annotation: UIMessageAnnotation): string {
  if (annotation.title.trim() !== "") return annotation.title;
  try {
    const host = new URL(annotation.url).hostname.replace(/^www\./, "");
    return host !== "" ? host : annotation.url;
  } catch {
    return annotation.url;
  }
}

/** Row of source links (URL citations) under a message. */
export function ChatMessageAnnotationsRow({
  annotations,
  alignRight,
}: {
  annotations?: UIMessageAnnotation[];
  alignRight: boolean;
}) {
  const citations = useMemo(
    () => (annotations ?? []).filter((annotation) => annotation.type === "url_citation"),
    [annotations],
  );

  if (citations.length === 0) return null;

  return (
    <div className={cn("flex w-full flex-wrap items-center gap-2", alignRight ? "justify-end" : "justify-start")}>
      {citations.map((annotation, index) => {
        const label = citationLabel(annotation);
        return (
          <a
            key={annotation.url + "-" + index}
            href={annotation.url}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex max-w-full items-center gap-1 rounded-full border border-border bg-background px-2 py-1 text-xs text-muted-foreground transition-colors hover:border-primary/40 hover:text-foreground"
            title={annotation.url || label}
          >
            <span className="max-w-[220px] truncate">{label}</span>
            <ExternalLink className="size-3" />
          </a>
        );
      })}
    </div>
  );
}
