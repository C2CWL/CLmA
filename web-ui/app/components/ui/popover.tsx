import type { ComponentProps } from "react";
import { Popover as Parts } from "radix-ui";
import { cn } from "~/lib/utils";

export function Popover(options: ComponentProps<typeof Parts.Root>) {
  return <Parts.Root data-slot="popover" {...options} />;
}

export function PopoverAnchor(options: ComponentProps<typeof Parts.Anchor>) {
  return <Parts.Anchor data-slot="popover-anchor" {...options} />;
}

export function PopoverTrigger(options: ComponentProps<typeof Parts.Trigger>) {
  return <Parts.Trigger data-slot="popover-trigger" {...options} />;
}

export function PopoverContent(options: ComponentProps<typeof Parts.Content>) {
  const { align = "center", sideOffset = 4, className, ...rest } = options;
  const appearance = cn(
    "bg-popover text-popover-foreground data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 data-[state=closed]:zoom-out-95 data-[state=open]:zoom-in-95 data-[side=bottom]:slide-in-from-top-2 data-[side=left]:slide-in-from-right-2 data-[side=right]:slide-in-from-left-2 data-[side=top]:slide-in-from-bottom-2 z-50 w-72 origin-(--radix-popover-content-transform-origin) rounded-md border p-4 shadow-md outline-hidden",
    className,
  );
  return (
    <Parts.Portal>
      <Parts.Content
        data-slot="popover-content"
        align={align}
        sideOffset={sideOffset}
        className={appearance}
        {...rest}
      />
    </Parts.Portal>
  );
}

export function PopoverHeader(options: ComponentProps<"div">) {
  const { className, ...rest } = options;
  const appearance = cn("flex flex-col gap-1 text-sm", className);
  return <div data-slot="popover-header" className={appearance} {...rest} />;
}

export function PopoverTitle(options: ComponentProps<"h2">) {
  const { className, ...rest } = options;
  const appearance = cn("font-medium", className);
  return <div data-slot="popover-title" className={appearance} {...rest} />;
}

export function PopoverDescription(options: ComponentProps<"p">) {
  const { className, ...rest } = options;
  const appearance = cn("text-muted-foreground", className);
  return <p data-slot="popover-description" className={appearance} {...rest} />;
}
