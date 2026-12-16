import type { ComponentProps } from "react";
import { cn } from "~/lib/utils";
const dots = [
  "size-1.5 animate-bounce rounded-full bg-muted-foreground/60 [animation-delay:0ms]",
  "size-1.5 animate-bounce rounded-full bg-muted-foreground/60 [animation-delay:150ms]",
  "size-1.5 animate-bounce rounded-full bg-muted-foreground/60 [animation-delay:300ms]",
];
export function TypingIndicator(options: ComponentProps<"div">) {
  const { className, ...status } = options;
  return (
    <div role="status" aria-label="Typing" className={cn("flex items-center gap-1", className)} {...status}>
      {dots.map((animation) => (
        <span key={animation} className={animation} />
      ))}
    </div>
  );
}
