"use client";
import type { ComponentProps } from "react";
import { Tooltip as Parts } from "radix-ui";
import { cn } from "~/lib/utils";

export function TooltipProvider(options: ComponentProps<typeof Parts.Provider>) {
  const { delayDuration = 0, ...rest } = options;
  return <Parts.Provider data-slot="tooltip-provider" delayDuration={delayDuration} {...rest} />;
}

export function Tooltip(options: ComponentProps<typeof Parts.Root>) {
  return <Parts.Root data-slot="tooltip" {...options} />;
}

export function TooltipTrigger(options: ComponentProps<typeof Parts.Trigger>) {
  return <Parts.Trigger data-slot="tooltip-trigger" {...options} />;
}

export function TooltipContent(options: ComponentProps<typeof Parts.Content>) {
  const { sideOffset = 0, className, children, ...rest } = options;
  const appearance = cn(
    "bg-foreground text-background animate-in fade-in-0 zoom-in-95 data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=closed]:zoom-out-95 data-[side=bottom]:slide-in-from-top-2 data-[side=left]:slide-in-from-right-2 data-[side=right]:slide-in-from-left-2 data-[side=top]:slide-in-from-bottom-2 z-50 w-fit origin-(--radix-tooltip-content-transform-origin) rounded-md px-3 py-1.5 text-xs text-balance",
    className,
  );
  return (
    <Parts.Portal>
      <Parts.Content data-slot="tooltip-content" sideOffset={sideOffset} className={appearance} {...rest}>
        {children}
        <Parts.Arrow className="bg-foreground fill-foreground z-50 size-2.5 translate-y-[calc(-50%_-_2px)] rotate-45 rounded-[2px]" />
      </Parts.Content>
    </Parts.Portal>
  );
}
