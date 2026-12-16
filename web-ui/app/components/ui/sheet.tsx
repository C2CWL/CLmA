"use client";
import type { ComponentProps } from "react";
import { Dialog as Parts } from "radix-ui";
import { XIcon } from "lucide-react";
import { cn } from "~/lib/utils";

export function Sheet(options: ComponentProps<typeof Parts.Root>) {
  return <Parts.Root data-slot="sheet" {...options} />;
}

export function SheetTrigger(options: ComponentProps<typeof Parts.Trigger>) {
  return <Parts.Trigger data-slot="sheet-trigger" {...options} />;
}

export function SheetClose(options: ComponentProps<typeof Parts.Close>) {
  return <Parts.Close data-slot="sheet-close" {...options} />;
}

function SheetPortal(options: ComponentProps<typeof Parts.Portal>) {
  return <Parts.Portal data-slot="sheet-portal" {...options} />;
}

function SheetOverlay(options: ComponentProps<typeof Parts.Overlay>) {
  const { className, ...rest } = options;
  const appearance = cn(
    "data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 fixed inset-0 z-50 bg-black/50",
    className,
  );
  return <Parts.Overlay data-slot="sheet-overlay" className={appearance} {...rest} />;
}
const slide = {
  right:
    "data-[state=closed]:slide-out-to-right data-[state=open]:slide-in-from-right inset-y-0 right-0 h-full w-3/4 border-l sm:max-w-sm",
  left: "data-[state=closed]:slide-out-to-left data-[state=open]:slide-in-from-left inset-y-0 left-0 h-full w-3/4 border-r sm:max-w-sm",
  top: "data-[state=closed]:slide-out-to-top data-[state=open]:slide-in-from-top inset-x-0 top-0 h-auto border-b",
  bottom:
    "data-[state=closed]:slide-out-to-bottom data-[state=open]:slide-in-from-bottom inset-x-0 bottom-0 h-auto border-t",
};
function Dismiss() {
  return (
    <Parts.Close className="ring-offset-background focus:ring-ring data-[state=open]:bg-secondary absolute top-4 right-4 rounded-xs opacity-70 transition-opacity hover:opacity-100 focus:ring-2 focus:ring-offset-2 focus:outline-hidden disabled:pointer-events-none">
      <XIcon className="size-4" />
      <span className="sr-only">Close</span>
    </Parts.Close>
  );
}
export function SheetContent(
  options: ComponentProps<typeof Parts.Content> & { showCloseButton?: boolean } & {
    side?: keyof typeof slide;
  },
) {
  const { showCloseButton = true, side = "right", className, children, ...rest } = options;
  const appearance = cn(
    "bg-background data-[state=open]:animate-in data-[state=closed]:animate-out fixed z-50 flex flex-col gap-4 shadow-lg transition ease-in-out data-[state=closed]:duration-300 data-[state=open]:duration-500",
    slide[side],
    className,
  );
  return (
    <SheetPortal>
      <SheetOverlay />
      <Parts.Content data-slot="sheet-content" className={appearance} {...rest}>
        {children}
        {showCloseButton && <Dismiss />}
      </Parts.Content>
    </SheetPortal>
  );
}

export function SheetHeader(options: ComponentProps<"div">) {
  const { className, ...rest } = options;
  const appearance = cn("flex flex-col gap-1.5 p-4", className);
  return <div data-slot="sheet-header" className={appearance} {...rest} />;
}

export function SheetFooter(options: ComponentProps<"div">) {
  const { className, ...rest } = options;
  const appearance = cn("mt-auto flex flex-col gap-2 p-4", className);
  return <div data-slot="sheet-footer" className={appearance} {...rest} />;
}

export function SheetTitle(options: ComponentProps<typeof Parts.Title>) {
  const { className, ...rest } = options;
  const appearance = cn("text-foreground font-semibold", className);
  return <Parts.Title data-slot="sheet-title" className={appearance} {...rest} />;
}

export function SheetDescription(options: ComponentProps<typeof Parts.Description>) {
  const { className, ...rest } = options;
  const appearance = cn("text-muted-foreground text-sm", className);
  return <Parts.Description data-slot="sheet-description" className={appearance} {...rest} />;
}
