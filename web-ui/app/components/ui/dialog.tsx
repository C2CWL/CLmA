import type { ComponentProps } from "react";
import { Dialog as Parts } from "radix-ui";
import { XIcon } from "lucide-react";
import { Button } from "~/components/ui/button";
import { cn } from "~/lib/utils";

export function Dialog(options: ComponentProps<typeof Parts.Root>) {
  return <Parts.Root data-slot="dialog" {...options} />;
}

export function DialogTrigger(options: ComponentProps<typeof Parts.Trigger>) {
  return <Parts.Trigger data-slot="dialog-trigger" {...options} />;
}

export function DialogClose(options: ComponentProps<typeof Parts.Close>) {
  return <Parts.Close data-slot="dialog-close" {...options} />;
}

export function DialogPortal(options: ComponentProps<typeof Parts.Portal>) {
  return <Parts.Portal data-slot="dialog-portal" {...options} />;
}

export function DialogOverlay(options: ComponentProps<typeof Parts.Overlay>) {
  const { className, ...rest } = options;
  const appearance = cn(
    "data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 fixed inset-0 z-50 bg-black/50",
    className,
  );
  return <Parts.Overlay data-slot="dialog-overlay" className={appearance} {...rest} />;
}
function Dismiss() {
  return (
    <Parts.Close
      data-slot="dialog-close"
      className="ring-offset-background focus:ring-ring data-[state=open]:bg-accent data-[state=open]:text-muted-foreground absolute top-4 right-4 rounded-xs opacity-70 transition-opacity hover:opacity-100 focus:ring-2 focus:ring-offset-2 focus:outline-hidden disabled:pointer-events-none [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4"
    >
      <XIcon />
      <span className="sr-only">Close</span>
    </Parts.Close>
  );
}
export function DialogContent(options: ComponentProps<typeof Parts.Content> & { showCloseButton?: boolean }) {
  const { showCloseButton = true, className, children, ...rest } = options;
  const appearance = cn(
    "bg-background data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 data-[state=closed]:zoom-out-95 data-[state=open]:zoom-in-95 fixed top-[50%] left-[50%] z-50 grid w-full max-w-[calc(100%-2rem)] translate-x-[-50%] translate-y-[-50%] gap-4 rounded-lg border p-6 shadow-lg duration-200 outline-none sm:max-w-lg",
    className,
  );
  return (
    <DialogPortal data-slot="dialog-portal">
      <DialogOverlay />
      <Parts.Content data-slot="dialog-content" className={appearance} {...rest}>
        {children}
        {showCloseButton && <Dismiss />}
      </Parts.Content>
    </DialogPortal>
  );
}

export function DialogHeader(options: ComponentProps<"div">) {
  const { className, ...rest } = options;
  const appearance = cn("flex flex-col gap-2 text-center sm:text-left", className);
  return <div data-slot="dialog-header" className={appearance} {...rest} />;
}

export function DialogFooter(options: ComponentProps<"div"> & { showCloseButton?: boolean }) {
  const { showCloseButton = false, className, children, ...rest } = options;
  const appearance = cn("flex flex-col-reverse gap-2 sm:flex-row sm:justify-end", className);
  return (
    <div data-slot="dialog-footer" className={appearance} {...rest}>
      {children}
      {showCloseButton && (
        <Parts.Close asChild>
          <Button variant="outline">Close</Button>
        </Parts.Close>
      )}
    </div>
  );
}

export function DialogTitle(options: ComponentProps<typeof Parts.Title>) {
  const { className, ...rest } = options;
  const appearance = cn("text-lg leading-none font-semibold", className);
  return <Parts.Title data-slot="dialog-title" className={appearance} {...rest} />;
}

export function DialogDescription(options: ComponentProps<typeof Parts.Description>) {
  const { className, ...rest } = options;
  const appearance = cn("text-muted-foreground text-sm", className);
  return <Parts.Description data-slot="dialog-description" className={appearance} {...rest} />;
}
