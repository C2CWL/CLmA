import type { ComponentProps } from "react";
import { ScrollArea as Parts } from "radix-ui";
import { cn } from "~/lib/utils";

export function ScrollArea(options: ComponentProps<typeof Parts.Root>) {
  const { className, children, ...rest } = options;
  const appearance = cn("relative", className);
  return (
    <Parts.Root data-slot="scroll-area" className={appearance} {...rest}>
      <Parts.Viewport
        data-slot="scroll-area-viewport"
        className="focus-visible:ring-ring/50 size-full rounded-[inherit] transition-[color,box-shadow] outline-none focus-visible:ring-[3px] focus-visible:outline-1"
      >
        {children}
      </Parts.Viewport>
      <ScrollBar />
      <Parts.Corner />
    </Parts.Root>
  );
}
const track = {
  vertical: "h-full w-2.5 border-l border-l-transparent",
  horizontal: "h-2.5 flex-col border-t border-t-transparent",
};
export function ScrollBar(options: ComponentProps<typeof Parts.ScrollAreaScrollbar>) {
  const { orientation = "vertical", className, ...rest } = options;
  const appearance = cn("flex touch-none p-px transition-colors select-none", track[orientation], className);
  return (
    <Parts.ScrollAreaScrollbar
      data-slot="scroll-area-scrollbar"
      orientation={orientation}
      className={appearance}
      {...rest}
    >
      <Parts.ScrollAreaThumb
        data-slot="scroll-area-thumb"
        className="bg-border relative flex-1 rounded-full"
      />
    </Parts.ScrollAreaScrollbar>
  );
}
