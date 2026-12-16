import { useEffect, useRef, type ComponentProps, type ReactNode } from "react";
import InfiniteScroll from "react-infinite-scroll-component";
import { useTranslation } from "react-i18next";

import { cn } from "~/lib/utils";

export interface InfiniteScrollAreaProps extends Omit<ComponentProps<"div">, "id"> {
  /** Total count of currently loaded items (used by InfiniteScroll internally) */
  dataLength: number;
  /** Callback to load the next page */
  next: () => void;
  /** Whether more items are available */
  hasMore: boolean;
  /** Element shown while loading more items */
  loader?: ReactNode;
  /** Stable unique id for the scrollable container */
  scrollTargetId?: string;
}

/** Scroll container that asks for the next page when the user scrolls near the bottom. */
function InfiniteScrollArea({
  className,
  children,
  dataLength,
  next,
  hasMore,
  loader,
  scrollTargetId = "infinite-scroll-target",
  ...props
}: InfiniteScrollAreaProps) {
  const { t } = useTranslation();
  const containerRef = useRef<HTMLDivElement>(null);

  // If the loaded items do not fill the container there is nothing to scroll,
  // so keep loading until the container becomes scrollable or no more data exists.
  useEffect(() => {
    const container = containerRef.current;
    if (!container || !hasMore) return;
    const frame = requestAnimationFrame(() => {
      if (container.scrollHeight <= container.clientHeight) next();
    });
    return () => cancelAnimationFrame(frame);
  }, [dataLength, hasMore, next]);

  const loadingIndicator = loader ?? (
    <div className="px-2 py-2 text-center text-xs text-muted-foreground">{t("infinite_scroll.load_more")}</div>
  );

  return (
    <div
      ref={containerRef}
      data-slot="infinite-scroll-area"
      id={scrollTargetId}
      className={cn("styled-scrollbar min-h-0 flex-1 overflow-y-auto", className)}
      {...props}
    >
      <InfiniteScroll
        dataLength={dataLength}
        next={next}
        hasMore={hasMore}
        loader={loadingIndicator}
        scrollableTarget={scrollTargetId}
      >
        {children}
      </InfiniteScroll>
    </div>
  );
}

export { InfiniteScrollArea };
