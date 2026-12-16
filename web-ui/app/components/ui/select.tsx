"use client";
import type { ComponentProps } from "react";
import { Select as Parts } from "radix-ui";
import { CheckIcon, ChevronDownIcon, ChevronUpIcon } from "lucide-react";
import { cn } from "~/lib/utils";

export function Select(options: ComponentProps<typeof Parts.Root>) {
  return <Parts.Root data-slot="select" {...options} />;
}

export function SelectGroup(options: ComponentProps<typeof Parts.Group>) {
  return <Parts.Group data-slot="select-group" {...options} />;
}

export function SelectValue(options: ComponentProps<typeof Parts.Value>) {
  return <Parts.Value data-slot="select-value" {...options} />;
}

export function SelectTrigger(options: ComponentProps<typeof Parts.Trigger> & { size?: "sm" | "default" }) {
  const { size = "default", className, children, ...rest } = options;
  const appearance = cn(
    "border-input data-[placeholder]:text-muted-foreground [&_svg:not([class*='text-'])]:text-muted-foreground focus-visible:border-ring focus-visible:ring-ring/50 aria-invalid:ring-destructive/20 dark:aria-invalid:ring-destructive/40 aria-invalid:border-destructive dark:bg-input/30 dark:hover:bg-input/50 flex w-fit items-center justify-between gap-2 rounded-md border bg-transparent px-3 py-2 text-sm whitespace-nowrap shadow-xs transition-[color,box-shadow] outline-none focus-visible:ring-[3px] disabled:cursor-not-allowed disabled:opacity-50 data-[size=default]:h-9 data-[size=sm]:h-8 *:data-[slot=select-value]:line-clamp-1 *:data-[slot=select-value]:flex *:data-[slot=select-value]:items-center *:data-[slot=select-value]:gap-2 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4",
    className,
  );
  return (
    <Parts.Trigger data-slot="select-trigger" data-size={size} className={appearance} {...rest}>
      {children}
      <Parts.Icon asChild>
        <ChevronDownIcon className="size-4 opacity-50" />
      </Parts.Icon>
    </Parts.Trigger>
  );
}

export function SelectContent(options: ComponentProps<typeof Parts.Content>) {
  const { align = "center", position = "item-aligned", className, children, ...rest } = options;
  const floating = position === "popper";
  const viewport = cn(
    "p-1",
    floating &&
      "h-[var(--radix-select-trigger-height)] w-full min-w-[var(--radix-select-trigger-width)] scroll-my-1",
  );
  const appearance = cn(
    "bg-popover text-popover-foreground data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 data-[state=closed]:zoom-out-95 data-[state=open]:zoom-in-95 data-[side=bottom]:slide-in-from-top-2 data-[side=left]:slide-in-from-right-2 data-[side=right]:slide-in-from-left-2 data-[side=top]:slide-in-from-bottom-2 relative z-50 max-h-(--radix-select-content-available-height) min-w-[8rem] origin-(--radix-select-content-transform-origin) overflow-x-hidden overflow-y-auto rounded-md border shadow-md",
    floating &&
      "data-[side=bottom]:translate-y-1 data-[side=left]:-translate-x-1 data-[side=right]:translate-x-1 data-[side=top]:-translate-y-1",
    className,
  );
  return (
    <Parts.Portal>
      <Parts.Content
        data-slot="select-content"
        position={position}
        align={align}
        className={appearance}
        {...rest}
      >
        <SelectScrollUpButton />
        <Parts.Viewport className={viewport}>{children}</Parts.Viewport>
        <SelectScrollDownButton />
      </Parts.Content>
    </Parts.Portal>
  );
}

export function SelectLabel(options: ComponentProps<typeof Parts.Label>) {
  const { className, ...rest } = options;
  const appearance = cn("text-muted-foreground px-2 py-1.5 text-xs", className);
  return <Parts.Label data-slot="select-label" className={appearance} {...rest} />;
}

export function SelectSeparator(options: ComponentProps<typeof Parts.Separator>) {
  const { className, ...rest } = options;
  const appearance = cn("bg-border pointer-events-none -mx-1 my-1 h-px", className);
  return <Parts.Separator data-slot="select-separator" className={appearance} {...rest} />;
}

export function SelectItem(options: ComponentProps<typeof Parts.Item>) {
  const { className, children, ...rest } = options;
  const appearance = cn(
    "focus:bg-accent focus:text-accent-foreground [&_svg:not([class*='text-'])]:text-muted-foreground relative flex w-full cursor-default items-center gap-2 rounded-sm py-1.5 pr-8 pl-2 text-sm outline-hidden select-none data-[disabled]:pointer-events-none data-[disabled]:opacity-50 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4 *:[span]:last:flex *:[span]:last:items-center *:[span]:last:gap-2",
    className,
  );
  return (
    <Parts.Item data-slot="select-item" className={appearance} {...rest}>
      <span
        data-slot="select-item-indicator"
        className="absolute right-2 flex size-3.5 items-center justify-center"
      >
        <Parts.ItemIndicator>
          <CheckIcon className="size-4" />
        </Parts.ItemIndicator>
      </span>
      <Parts.ItemText>{children}</Parts.ItemText>
    </Parts.Item>
  );
}

export function SelectScrollUpButton(options: ComponentProps<typeof Parts.ScrollUpButton>) {
  const { className, ...rest } = options;
  const appearance = cn("flex cursor-default items-center justify-center py-1", className);
  return (
    <Parts.ScrollUpButton data-slot="select-scroll-up-button" className={appearance} {...rest}>
      <ChevronUpIcon className="size-4" />
    </Parts.ScrollUpButton>
  );
}

export function SelectScrollDownButton(options: ComponentProps<typeof Parts.ScrollDownButton>) {
  const { className, ...rest } = options;
  const appearance = cn("flex cursor-default items-center justify-center py-1", className);
  return (
    <Parts.ScrollDownButton data-slot="select-scroll-down-button" className={appearance} {...rest}>
      <ChevronDownIcon className="size-4" />
    </Parts.ScrollDownButton>
  );
}
