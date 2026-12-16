import { useEffect, useMemo, useState } from "react";

import { cn } from "~/lib/utils";

export interface AIIconProps {
  name: string;
  size?: number;
  loading?: boolean;
  className?: string;
  imageClassName?: string;
}

const DEFAULT_NAME = "auto";

/** Round icon for a provider/model, loaded from /api/ai-icon; shows the first letter if the image fails. */
export function AIIcon({ name, size = 24, loading = false, className, imageClassName }: AIIconProps) {
  const displayName = name.trim() || DEFAULT_NAME;
  const letter = displayName.slice(0, 1).toUpperCase() || "A";
  const src = useMemo(() => "/api/ai-icon?name=" + encodeURIComponent(displayName), [displayName]);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    setFailed(false);
  }, [src]);

  return (
    <span
      className={cn(
        "inline-flex shrink-0 items-center justify-center overflow-hidden rounded-full bg-secondary",
        loading && "animate-pulse",
        className,
      )}
      style={{ width: size, height: size }}
      aria-label={displayName}
      title={displayName}
    >
      {failed ? (
        <span className="text-[10px] font-medium text-muted-foreground">{letter}</span>
      ) : (
        <img
          src={src}
          alt={displayName}
          className={cn("h-[72%] w-[72%] object-contain", imageClassName)}
          loading="lazy"
          decoding="async"
          onError={() => setFailed(true)}
        />
      )}
    </span>
  );
}
